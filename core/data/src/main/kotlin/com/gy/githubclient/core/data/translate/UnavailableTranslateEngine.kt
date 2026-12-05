/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.translate

import com.gy.githubclient.core.domain.translate.TranslateEngine
import com.gy.githubclient.core.domain.translate.TranslationException
import com.gy.githubclient.core.domain.translate.TranslationFailure

/**
 * 翻译不可用时的降级实现（`ghcDisableTranslate=true` 构建使用）：
 * 任何入口都抛 UNAVAILABLE（而不是返回 null 让上层误判成"识别不出语言"），
 * 界面层据此说"这个包没有内置翻译"，原文不受影响。
 * 任何路径都不触碰 ML Kit，保证 16KB 页内核（如天玑 9400）上不加载不兼容的原生库。
 */
class UnavailableTranslateEngine : TranslateEngine {
    override suspend fun detectLanguage(text: String): String? = throw unavailable()

    override suspend fun isModelDownloaded(languageCode: String): Boolean = false

    override suspend fun downloadModel(languageCode: String): Unit = throw unavailable()

    override suspend fun translate(
        text: String,
        targetLanguageCode: String,
        sourceLanguageCode: String?,
    ): String = throw unavailable()

    private fun unavailable() = TranslationException(TranslationFailure.UNAVAILABLE)
}
