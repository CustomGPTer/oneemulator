package uk.jj.oneemulator.core

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.icu.util.ULocale
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The app's language: the phone's own, or one chosen in Settings. Android 13 and later keep the choice themselves (it's in the
 * phone's app settings too); before that it's kept here and put over each screen as it opens. A phone in a language the app isn't
 * written in gets English all through, its dates and numbers too, so nothing comes out half and half or back to front.
 */
object Lang {
    /** What the app is written in, each named in its own language. Keep res/xml/languages.xml in step. */
    val all = listOf("en" to "English", "zh-CN" to "简体中文", "de" to "Deutsch", "es" to "Español", "fr" to "Français", "hi" to "हिन्दी", "id" to "Bahasa Indonesia",
        "it" to "Italiano", "pt-BR" to "Português (Brasil)", "ru" to "Русский", "tr" to "Türkçe")
    private const val FILE = "language"; private const val KEY = "tag"
    private fun kept(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private fun full(l: Locale) = ULocale.addLikelySubtags(ULocale.forLocale(l))

    /** Which of ours a phone in [l] reads. Chinese in the traditional script isn't one. */
    fun ours(l: Locale): String? = full(l).let { f -> all.firstOrNull { (t, _) -> full(Locale.forLanguageTag(t)).let { it.language == f.language && it.script == f.script } }?.first }
    fun name(tag: String): String = all.first { it.first == tag }.second

    /** The language chosen, or null for the phone's own. */
    fun chosen(c: Context): String? {
        if (Build.VERSION.SDK_INT < 33) return kept(c).getString(KEY, null)?.let { ours(Locale.forLanguageTag(it)) }
        return c.getSystemService(LocaleManager::class.java).applicationLocales.takeIf { !it.isEmpty }?.let { ours(it[0]) }
    }

    fun choose(a: Activity, tag: String?) {
        if (tag == chosen(a)) return
        if (Build.VERSION.SDK_INT >= 33) { a.getSystemService(LocaleManager::class.java).applicationLocales = if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag); return }
        kept(a).edit().putString(KEY, tag).commit(); a.recreate()
    }

    /** What has to be put over [c] for it to speak the right language, or null when it already does. */
    private fun over(c: Context): Configuration? {
        val phone = c.resources.configuration.locales
        val own = if (Build.VERSION.SDK_INT < 33) chosen(c)?.let { Locale.forLanguageTag(it) } else null
        val want = own ?: if (ours(phone[0]) != null) null else (0 until phone.size()).map { phone[it] }.firstOrNull { ours(it) != null } ?: Locale.UK
        (want ?: phone[0]).let { if (Locale.getDefault() != it) Locale.setDefault(it) }
        // Only the language: everything left alone here still follows the phone as it's turned or its text is made larger.
        return want?.let { Configuration().apply { fontScale = 0f; setLocales(LocaleList(it)) } }
    }

    /** [c] in the app's language. */
    fun wrap(c: Context): Context = over(c)?.let { c.createConfigurationContext(it) } ?: c

    /** A screen is opening over [base]. */
    fun attach(a: Activity, base: Context) { over(base)?.let { a.applyOverrideConfiguration(it) }; base.applicationContext?.let { Txt.init(wrap(it)) } }

    /** Android puts the phone's own language back for dates and numbers whenever the phone is turned. */
    fun hold(a: Activity) { a.resources.configuration.locales[0].let { if (Locale.getDefault() != it) Locale.setDefault(it) } }
}
