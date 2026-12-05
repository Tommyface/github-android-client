/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.translate

/**
 * ML Kit 的最小包装接口：
 * 把 com.google.mlkit:translate / language-id 的 Task API 隔离在此实现内，
 * [MlKitTranslateEngine] 及其测试只依赖本接口（测试用 Fake，不依赖真实模型）。
 */
interface MlKitDelegate {
    /** 识别文本主语言；ML Kit 返回 "und" 时映射为 null。 */
    suspend fun detectLanguage(text: String): String?

    /** 目标语言离线模型是否已下载。 */
    suspend fun isModelDownloaded(languageCode: String): Boolean

    /** 下载目标语言离线模型（完成后模型在本机，后续翻译完全离线）。 */
    suspend fun downloadModel(languageCode: String)

    /** 该语言码是否是 ML Kit 支持的翻译语言。 */
    fun supportsLanguage(languageCode: String): Boolean

    /** on-device 翻译。[sourceCode] 必须非空（ML Kit 要求显式源语言）。 */
    suspend fun translate(text: String, sourceCode: String, targetCode: String): String
}
