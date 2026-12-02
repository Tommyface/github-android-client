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
 * 语言检测恒返回 null（决策结果为 UNDETECTED），模型查询恒返回未下载（NEEDS_DOWNLOAD），
 * 下载 / 翻译抛语义化失败，界面层展示「翻译不可用」文案，原文不受影响。
 * 任何路径都不触碰 ML Kit，保证 16KB 页内核（如天玑 9400）上不加载不兼容的原生库。
 */
class UnavailableTranslateEngine : TranslateEngine {
    override suspend fun detectLanguage(text: String): String? = null

    override suspend fun isModelDownloaded(languageCode: String): Boolean = false

    override suspend fun downloadModel(languageCode: String): Unit = throw TranslationException(TranslationFailure.MODEL_DOWNLOAD_FAILED)

    override suspend fun translate(text: String, targetLanguageCode: String): String = throw TranslationException(TranslationFailure.FAILED)
}
