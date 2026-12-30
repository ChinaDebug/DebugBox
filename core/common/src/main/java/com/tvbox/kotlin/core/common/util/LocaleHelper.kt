package com.tvbox.kotlin.core.common.util

import android.annotation.TargetApi
import android.content.Context
import android.os.Build
import com.tvbox.kotlin.core.common.AppConstants
import java.util.Locale

/** 应用语言切换与资源环境配置 */
object LocaleHelper {

    const val LANGUAGE_ZH = 0
    const val LANGUAGE_EN = 1
    const val LANGUAGE_TW = 2

    /** 设置项展示顺序：简体中文、繁体中文、英语 */
    val DISPLAY_ORDER = intArrayOf(LANGUAGE_ZH, LANGUAGE_TW, LANGUAGE_EN)

    /** 按偏好值解析语言标签，未知值回退简体中文 */
    fun languageTag(value: Int): String = when (value) {
        LANGUAGE_EN -> "en"
        LANGUAGE_TW -> "zh-TW"
        else -> "zh"
    }

    /** 偏好值转换为设置列表下标 */
    fun toOptionIndex(value: Int): Int =
        DISPLAY_ORDER.indexOf(value).let { if (it >= 0) it else 0 }

    /** 设置列表下标转换为偏好值 */
    fun fromOptionIndex(index: Int): Int =
        DISPLAY_ORDER[index.coerceIn(0, DISPLAY_ORDER.lastIndex)]

    /** 按持久化偏好配置 Activity 语言环境 */
    @JvmStatic
    fun onAttach(context: Context): Context {
        val value = runCatching {
            AppPreferences.getShared(context).getInt(AppConstants.HOME_LOCALE, LANGUAGE_ZH)
        }.getOrDefault(LANGUAGE_ZH)
        return setLocale(context, languageTag(value))
    }

    @JvmStatic
    fun setLocale(context: Context, language: String): Context =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            updateResources(context, language)
        } else {
            updateResourcesLegacy(context, language)
        }

    @TargetApi(Build.VERSION_CODES.N)
    private fun updateResources(context: Context, language: String): Context {
        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)
        val configuration = context.resources.configuration
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return context.createConfigurationContext(configuration)
    }

    @Suppress("DEPRECATION")
    private fun updateResourcesLegacy(context: Context, language: String): Context {
        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)
        val resources = context.resources
        val configuration = resources.configuration
        configuration.locale = locale
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            configuration.setLayoutDirection(locale)
        }
        resources.updateConfiguration(configuration, resources.displayMetrics)
        return context
    }
}
