/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.settings

import com.gy.githubclient.core.domain.translate.TranslationPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * [TranslationPreferences] 的应用层实现：
 * 复用 [AppSettingsStore] 的 SharedPreferences 持久化，
 * 保存目标语言选择（null = 跟随系统语言）。
 */
class AppTranslationPreferences(
    private val store: AppSettingsStore,
) : TranslationPreferences {
    override val targetLanguageCode: Flow<String?> =
        store.settings.map { it.translationTargetLanguage }

    override suspend fun setTargetLanguageCode(code: String?) {
        store.setTranslationTargetLanguage(code)
    }
}
