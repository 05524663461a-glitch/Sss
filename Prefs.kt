package app.seslibildirim

import android.content.Context
import android.content.SharedPreferences

/** Basit ayarlar. Hepsi telefonun içinde saklanır. */
object Prefs {
    fun sp(c: Context): SharedPreferences =
        c.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)

    /** Okuma tamamen açık mı? */
    fun enabled(c: Context): Boolean = sp(c).getBoolean("enabled", true)

    /** Sadece arama ve mesajları oku (diğer uygulamaları okuma). */
    fun onlyCallsAndMessages(c: Context): Boolean = sp(c).getBoolean("only_cm", false)

    /** Cevapsız çağrıyı 3 dakikada bir, en çok 3 kez hatırlat. */
    fun repeatMissed(c: Context): Boolean = sp(c).getBoolean("repeat_missed", true)

    /** Konuşma hızı: 0.5 - 2.0 */
    fun rate(c: Context): Float = sp(c).getFloat("rate", 1.0f)
}
