package com.smartstore.app

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** إدارة لغة التطبيق: العربية (افتراضية) والفرنسية والإنجليزية */
object AppLanguage {
    private const val PREFS = "smartstore"
    private const val KEY = "app_language"
    val supported = listOf("ar", "fr", "en")

    fun get(context: Context): String {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "ar") ?: "ar"
        return if (saved in supported) saved else "ar"
    }

    fun set(context: Context, code: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, code).apply()
    }

    fun wrap(base: Context): Context {
        // Arabic UI with Latin (0-9) digits: "nu-latn" stops Android from printing Arabic-Indic digits.
        val tag = get(base).let { if (it == "ar") "ar-u-nu-latn" else it }
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        val localized = base.createConfigurationContext(config)
        AppStrings.init(localized)
        return localized
    }
}
