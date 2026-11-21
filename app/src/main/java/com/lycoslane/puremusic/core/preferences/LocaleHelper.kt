package com.lycoslane.puremusic.core.preferences

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object LocaleHelper {
    const val LANG_ENGLISH = "en"
    const val LANG_GERMAN = "de"

    fun applyLocale(context: Context, languageCode: String = LANG_ENGLISH): Context {
        val locale = Locale(languageCode)
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }
}
