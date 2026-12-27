package com.zeaolv.astop.data

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/** 应用内可选语言；[tag] 为空表示跟随系统。 */
enum class AppLanguage(val tag: String) {
    System(""),
    SimplifiedChinese("zh-CN"),
    English("en"),
    TraditionalChinese("zh-TW"),
    Japanese("ja"),
    Korean("ko"),
}

/**
 * 语言切换，不使用 `AppCompatDelegate`：
 * - Android 13+：用系统 [LocaleManager]，系统负责重建界面；
 * - Android 12：选择存在设备加密区的 SharedPreferences（直接启动时也可读），在 `attachBaseContext` 中用 [wrap] 覆盖
 *   `Configuration`，切换后重建 Activity。
 */
class LanguageController(private val context: Context) {

    fun current(): AppLanguage =
        if (Build.VERSION.SDK_INT >= 33) {
            val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            fromTag(if (locales == null || locales.isEmpty) "" else locales[0].toLanguageTag())
        } else {
            fromTag(prefs(context).getString(KEY, "") ?: "")
        }

    /** 应用选择。Android 13+ 系统会自动重建；Android 12 返回 `true` 表示调用方需要 `recreate()`。 */
    fun apply(language: AppLanguage): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            val lm = context.getSystemService(LocaleManager::class.java)
            lm.applicationLocales =
                if (language == AppLanguage.System) LocaleList.getEmptyLocaleList()
                else LocaleList.forLanguageTags(language.tag)
            false
        } else {
            prefs(context).edit().putString(KEY, language.tag).apply()
            true
        }
    }

    companion object {
        private const val PREFS = "language"
        private const val KEY = "tag"

        private fun prefs(context: Context) =
            context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, 0)

        /** 把 tag 对应到枚举；无法识别的 tag 视为跟随系统。 */
        fun fromTag(tag: String): AppLanguage {
            val lower = tag.lowercase()
            return when {
                lower.startsWith("zh") ->
                    if ("tw" in lower || "hk" in lower || "hant" in lower) {
                        AppLanguage.TraditionalChinese
                    } else {
                        AppLanguage.SimplifiedChinese
                    }
                lower.startsWith("en") -> AppLanguage.English
                lower.startsWith("ja") -> AppLanguage.Japanese
                lower.startsWith("ko") -> AppLanguage.Korean
                else -> AppLanguage.System
            }
        }

        /**
         * Android 12 上在 `attachBaseContext` 中包装 Context，使其资源按应用内选择的语言解析。 Android 13+ 或跟随系统时原样返回。
         */
        fun wrap(base: Context): Context {
            if (Build.VERSION.SDK_INT >= 33) return base
            val tag =
                try {
                    prefs(base).getString(KEY, "") ?: ""
                } catch (_: Exception) {
                    ""
                }
            if (tag.isEmpty()) return base
            val config = Configuration(base.resources.configuration)
            val locale = Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            config.setLocales(LocaleList(locale))
            return base.createConfigurationContext(config)
        }
    }
}
