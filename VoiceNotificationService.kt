package app.seslibildirim

import android.app.Notification
import android.content.ComponentName
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Telefona gelen bildirimleri (cevapsız çağrı, mesaj, diğer uygulamalar) otomatik sesli okur.
 * Tamamen telefonun içinde çalışır; internet izni yoktur.
 */
class VoiceNotificationService : NotificationListenerService(), TextToSpeech.OnInitListener {

    companion object {
        @Volatile
        var instance: VoiceNotificationService? = null

        private val DIALERS = setOf(
            "com.google.android.dialer",
            "com.android.dialer",
            "com.samsung.android.dialer",
            "com.samsung.android.incallui",
            "com.samsung.android.app.telephonyui",
            "com.android.server.telecom",
            "com.android.incallui",
            "com.android.phone",
            "com.android.contacts",
            "com.huawei.contacts"
        )

        private val MESSAGING = setOf(
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.thoughtcrime.securesms",
            "com.facebook.orca"
        )

        private const val REPEAT_MS = 3 * 60_000L
        private const val MAX_REPEATS = 3
    }

    private data class Info(
        val speech: String,
        val signature: String,
        val missed: Boolean,
        val important: Boolean // arama veya mesaj
    )

    private var tts: TextToSpeech? = null
    private var ready = false
    private var langCode = "tr"
    private val waiting = ArrayDeque<String>()
    private val handler = Handler(Looper.getMainLooper())
    private val lastText = HashMap<String, String>()
    private val repeaters = HashMap<String, Runnable>()
    private var outstanding = 0
    private var focusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var audio: AudioManager

    // ---------------------------------------------------------------- yaşam döngüsü

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AUDIO_SERVICE) as AudioManager
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "seslibildirim:okuma")
        tts = TextToSpeech(applicationContext, this)
    }

    override fun onInit(status: Int) {
        val t = tts ?: return
        if (status != TextToSpeech.SUCCESS) return

        val r = t.setLanguage(Locale("tr", "TR"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            langCode = Locale.getDefault().language
            t.setLanguage(Locale.getDefault())
        }

        t.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )

        // Mümkünse internet gerektirmeyen (telefona inmiş) sesi seç.
        try {
            val offline = t.voices?.firstOrNull {
                it.locale.language == langCode &&
                    !it.isNetworkConnectionRequired &&
                    !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
            if (offline != null) t.setVoice(offline)
        } catch (e: Exception) {
            // ses listesi alınamadıysa varsayılan ses kullanılır
        }

        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = finished()
            override fun onError(utteranceId: String?) = finished()
        })

        ready = true
        while (true) {
            val s = waiting.removeFirstOrNull() ?: break
            speak(s)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        instance = null
        try {
            requestRebind(ComponentName(this, VoiceNotificationService::class.java))
        } catch (e: Exception) {
            // sistem yeniden bağlamayı kendisi dener
        }
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        abandonFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    // ---------------------------------------------------------------- bildirimler

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (!Prefs.enabled(this)) return
        val info = classify(sbn) ?: return

        // Aynı bildirimin aynı metinle tekrar güncellenmesini tekrar okuma.
        if (lastText[sbn.key] == info.signature) return
        if (lastText.size > 200) lastText.clear()
        lastText[sbn.key] = info.signature

        if (Prefs.onlyCallsAndMessages(this) && !info.important) return

        speakWhenFree(info.speech)
        if (info.missed && Prefs.repeatMissed(this)) scheduleRepeats(sbn.key, info.speech)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        cancelRepeats(sbn.key)
        lastText.remove(sbn.key)
    }

    /** Bildirimi okunacak metne çevirir. Okunmaması gerekiyorsa null döner. */
    private fun classify(sbn: StatusBarNotification): Info? {
        val pkg = sbn.packageName
        if (pkg == packageName) return null
        val n = sbn.notification ?: return null

        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null
        // Müzik, navigasyon, indirme gibi sürekli bildirimleri okuma.
        if ((n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) != 0) return null

        val cat = n.category
        when (cat) {
            Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_TRANSPORT,
            Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_SYSTEM,
            Notification.CATEGORY_STATUS,
            Notification.CATEGORY_ALARM,
            "navigation" -> return null
        }

        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (title.isEmpty() && body.isEmpty()) return null

        val joined = "$title $body"
        val lower = joined.lowercase(Locale.ROOT) + " " + joined.lowercase(Locale("tr", "TR"))
        val keyword = lower.contains("cevapsız") || lower.contains("cevapsiz") ||
            lower.contains("missed call") || lower.contains("kaçırılan arama")

        val isMessage = cat == Notification.CATEGORY_MESSAGE || pkg in MESSAGING
        val missed = cat == "missed_call" || (keyword && !isMessage)

        // Gelen/süren arama bildirimleri zil sesiyle çakışmasın.
        if (cat == Notification.CATEGORY_CALL && !missed) return null

        val callish = pkg in DIALERS || cat == Notification.CATEGORY_CALL

        val parts = if (missed) listOf(title, body) else listOf(appLabel(pkg), title, body)
        val speech = parts.filter { it.isNotEmpty() }.joinToString(". ") { clean(it) }

        return Info(speech, "$title|$body", missed, missed || callish || isMessage)
    }

    private fun clean(s: String): String =
        s.replace(Regex("https?://\\S+"), "bağlantı")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(300)

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg.substringAfterLast('.')
    }

    // ---------------------------------------------------------------- cevapsız çağrı hatırlatma

    private fun scheduleRepeats(key: String, speech: String) {
        cancelRepeats(key)
        var count = 0
        val r = object : Runnable {
            override fun run() {
                count++
                if (!stillActive(key)) {
                    repeaters.remove(key)
                    return
                }
                speakWhenFree("Hatırlatma. $speech")
                if (count < MAX_REPEATS) handler.postDelayed(this, REPEAT_MS) else repeaters.remove(key)
            }
        }
        repeaters[key] = r
        handler.postDelayed(r, REPEAT_MS)
    }

    private fun cancelRepeats(key: String) {
        repeaters.remove(key)?.let { handler.removeCallbacks(it) }
    }

    private fun stillActive(key: String): Boolean = try {
        activeNotifications?.any { it.key == key } ?: false
    } catch (e: Exception) {
        false
    }

    // ---------------------------------------------------------------- uygulamadan çağrılanlar

    /** Ekrandaki "Bekleyen bildirimleri oku" düğmesi. */
    fun readPending() {
        val list = try {
            activeNotifications?.toList().orEmpty().sortedBy { it.postTime }
        } catch (e: Exception) {
            emptyList()
        }
        val onlyImportant = Prefs.onlyCallsAndMessages(this)
        val items = list.mapNotNull { classify(it) }.filter { !onlyImportant || it.important }
        if (items.isEmpty()) {
            speak("Bekleyen bildirim yok.")
            return
        }
        speak("${items.size} bildirim var.")
        items.forEach { speak(it.speech) }
    }

    fun speakTest() {
        speak("Sesli bildirim çalışıyor. Cevapsız çağrılar ve mesajlar otomatik okunacak.")
    }

    // ---------------------------------------------------------------- konuşma

    /** Telefon çalıyorken veya görüşme sırasında bekler, sonra okur. */
    private fun speakWhenFree(text: String, tries: Int = 0) {
        val m = audio.mode
        val busy = m == AudioManager.MODE_RINGTONE ||
            m == AudioManager.MODE_IN_CALL ||
            m == AudioManager.MODE_IN_COMMUNICATION
        if (busy && tries < 20) {
            handler.postDelayed({ speakWhenFree(text, tries + 1) }, 3000L)
        } else {
            speak(text)
        }
    }

    fun speak(text: String) {
        val t = tts
        if (t == null || !ready) {
            waiting.add(text)
            return
        }
        wakeLock?.acquire(60_000L)
        requestFocus()
        outstanding++
        t.setSpeechRate(Prefs.rate(this))
        val result = t.speak(text, TextToSpeech.QUEUE_ADD, null, "u" + System.nanoTime())
        if (result != TextToSpeech.SUCCESS) finished()
    }

    private fun finished() {
        handler.post {
            if (outstanding > 0) outstanding--
            if (outstanding == 0) abandonFocus()
        }
    }

    private fun requestFocus() {
        if (focusRequest != null) return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .build()
        audio.requestAudioFocus(req)
        focusRequest = req
    }

    private fun abandonFocus() {
        focusRequest?.let { audio.abandonAudioFocusRequest(it) }
        focusRequest = null
    }
}
