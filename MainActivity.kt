package app.seslibildirim

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.speech.tts.TextToSpeech
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

/** Ayar ekranı. Asıl iş VoiceNotificationService içinde, ekran kapalıyken de çalışır. */
class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }

        status = TextView(this).apply {
            textSize = 22f
            setPadding(0, 0, 0, dp(12))
        }
        root.addView(status)

        // Ana düğme: büyük, en üstte.
        root.addView(button("BEKLEYEN BİLDİRİMLERİ OKU") {
            val s = VoiceNotificationService.instance
            if (s != null) s.readPending() else toast("Önce bildirim erişimini açın")
        })

        root.addView(heading("Kurulum (bir kere)"))
        root.addView(button("1. Bildirim erişimini aç") {
            open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(button("2. Pil kısıtlamasını kaldır") {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            if (pm.isIgnoringBatteryOptimizations(packageName)) {
                toast("Zaten kaldırılmış")
            } else {
                open(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                )
            }
        })
        root.addView(button("3. Türkçe sesi kontrol et / indir") {
            open(
                Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
                Intent("com.android.settings.TTS_SETTINGS")
            )
        })
        root.addView(button("4. Test: sesli dene") {
            val s = VoiceNotificationService.instance
            if (s != null) s.speakTest() else toast("Önce bildirim erişimini açın")
        })

        root.addView(heading("Ayarlar"))
        root.addView(toggle("Sesli okuma açık", "enabled", true))
        root.addView(toggle("Sadece arama ve mesajları oku", "only_cm", false))
        root.addView(toggle("Cevapsız çağrıyı 3 dakikada bir hatırlat (3 kez)", "repeat_missed", true))

        val rateLabel = TextView(this).apply {
            textSize = 18f
            setPadding(0, dp(12), 0, 0)
        }
        rateLabel.text = rateText(Prefs.rate(this))
        val bar = SeekBar(this).apply {
            max = 15
            progress = ((Prefs.rate(this@MainActivity) - 0.5f) / 0.1f).roundToInt().coerceIn(0, 15)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val r = 0.5f + p * 0.1f
                    rateLabel.text = rateText(r)
                    if (fromUser) Prefs.sp(this@MainActivity).edit().putFloat("rate", r).apply()
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(rateLabel)
        root.addView(bar)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        val on = isListenerEnabled()
        status.text = if (on) {
            "Durum: Bildirim erişimi AÇIK. Telefon bildirimleri sesli okuyacak."
        } else {
            "Durum: Bildirim erişimi KAPALI. Aşağıdaki 1. düğmeden açın."
        }
        if (on) {
            try {
                NotificationListenerService.requestRebind(
                    ComponentName(this, VoiceNotificationService::class.java)
                )
            } catch (e: Exception) {
                // zaten bağlıysa sorun değil
            }
        }
    }

    // ---------------------------------------------------------------- yardımcılar

    private fun isListenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?: return false
        return flat.contains(packageName)
    }

    private fun rateText(r: Float): String =
        String.format(Locale.getDefault(), "Konuşma hızı: %.1f", r)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun open(intent: Intent, fallback: Intent? = null) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            try {
                if (fallback != null) startActivity(fallback) else toast("Bu ekran açılamadı")
            } catch (e2: Exception) {
                toast("Bu ekran açılamadı")
            }
        }
    }

    private fun heading(t: String) = TextView(this).apply {
        text = t
        textSize = 20f
        setPadding(0, dp(20), 0, dp(4))
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 20f
        isAllCaps = false
        minimumHeight = dp(72)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(6), 0, dp(6)) }
        setOnClickListener { onClick() }
    }

    private fun toggle(label: String, key: String, default: Boolean) = Switch(this).apply {
        text = label
        textSize = 18f
        setPadding(0, dp(12), 0, dp(12))
        isChecked = Prefs.sp(this@MainActivity).getBoolean(key, default)
        setOnCheckedChangeListener { _, checked ->
            Prefs.sp(this@MainActivity).edit().putBoolean(key, checked).apply()
        }
    }
}
