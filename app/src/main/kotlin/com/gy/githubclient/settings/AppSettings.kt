/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.settings

import android.content.Context
import com.gy.githubclient.core.presentation.theme.ThemeMode
import com.gy.githubclient.navigation.Route
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 启动后落地到哪个页面（M22）。
 *
 * 只开放四个「顶层页」：Home / Discover / Notifications / Library。
 * 不提供"上次停留的页面"——那需要持久化整条返回栈，且冷启动时栈里的
 * owner/name 参数未必还能取到（仓库可能已改私有），失败路径比收益更麻烦。
 *
 * @param path 对应 AppNavigation 里 Route 的 path，避免两处各写一份字面量。
 */
enum class StartTab(
    val path: String,
) {
    Home(Route.Home.path),
    Discover(Route.Discover.path),
    Notifications(Route.Notifications.path),
    Library(Route.Library.path),
}

/** 应用外观设置（v0.16.0）。 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val codeFontSizeSp: Int = AppSettingsStore.DEFAULT_CODE_FONT_SIZE_SP,
    /** 离线翻译目标语言（语言码）；null = 跟随系统语言。 */
    val translationTargetLanguage: String? = null,
    /** 启动页（M22）。 */
    val startTab: StartTab = StartTab.Home,
)

/**
 * 外观设置持久化（SharedPreferences）：
 * - 主题与代码字号都是小配置，无需 DataStore 的异步复杂度；
 * - 内存用 StateFlow 暴露，Compose 收集后立即生效。
 */
class AppSettingsStore(
    context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun setCodeFontSize(sp: Int) {
        val normalized = sp.takeIf { it in CODE_FONT_SIZES } ?: DEFAULT_CODE_FONT_SIZE_SP
        prefs.edit().putInt(KEY_CODE_FONT, normalized).apply()
        _settings.value = _settings.value.copy(codeFontSizeSp = normalized)
    }

    fun setStartTab(tab: StartTab) {
        prefs.edit().putString(KEY_START_TAB, tab.name).apply()
        _settings.value = _settings.value.copy(startTab = tab)
    }

    /** 离线翻译目标语言（null = 跟随系统）；语言码合法性由 TranslationDecider 兜底。 */
    fun setTranslationTargetLanguage(code: String?) {
        prefs.edit().putString(KEY_TRANSLATE_TARGET, code).apply()
        _settings.value = _settings.value.copy(translationTargetLanguage = code)
    }

    private fun load(): AppSettings {
        val mode =
            prefs
                .getString(KEY_THEME, null)
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM
        val font =
            prefs
                .getInt(KEY_CODE_FONT, DEFAULT_CODE_FONT_SIZE_SP)
                .takeIf { it in CODE_FONT_SIZES }
                ?: DEFAULT_CODE_FONT_SIZE_SP
        return AppSettings(
            themeMode = mode,
            codeFontSizeSp = font,
            translationTargetLanguage = prefs.getString(KEY_TRANSLATE_TARGET, null),
            startTab =
                prefs
                    .getString(KEY_START_TAB, null)
                    ?.let { runCatching { StartTab.valueOf(it) }.getOrNull() }
                    ?: StartTab.Home,
        )
    }

    companion object {
        /** 可选代码字号（sp）：默认 13，与旧版正文等宽字号一致。 */
        val CODE_FONT_SIZES = listOf(12, 13, 15, 17)
        const val DEFAULT_CODE_FONT_SIZE_SP = 13

        private const val PREFS_NAME = "app_settings"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_CODE_FONT = "code_font_size"
        private const val KEY_TRANSLATE_TARGET = "translate_target_language"
        private const val KEY_START_TAB = "start_tab"
    }
}
