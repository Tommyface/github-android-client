/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.translate

import com.gy.githubclient.core.domain.translate.TranslateEngine
import com.gy.githubclient.core.domain.translate.TranslationException
import com.gy.githubclient.core.domain.translate.TranslationFailure
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * [TranslateEngine] 的 ML Kit 实现（默认离线）：
 * 把 [MlKitDelegate] 的异常映射为语义化 [TranslationFailure]，
 * 界面层据此给出友好文案；翻译失败不影响正文原文展示。
 */
class MlKitTranslateEngine(
    private val delegate: MlKitDelegate,
) : TranslateEngine {
    override suspend fun detectLanguage(text: String): String? =
        delegate.detectLanguage(text)?.takeIf { it != "und" }

    override suspend fun isModelDownloaded(languageCode: String): Boolean =
        delegate.isModelDownloaded(languageCode)

    override suspend fun downloadModel(languageCode: String) =
        runMapped(Mapping.MODEL_DOWNLOAD) { delegate.downloadModel(languageCode) }

    override suspend fun translate(
        text: String,
        targetLanguageCode: String,
        sourceLanguageCode: String?,
    ): String =
        runMapped(Mapping.TRANSLATE) {
            // ML Kit 要求源语言必填；语言识别给出不受支持的小语种时回落英文
            // （README 绝大多数是英文，比"直接报错"更有用）。
            val source = sourceLanguageCode?.takeIf { delegate.supportsLanguage(it) } ?: FALLBACK_SOURCE
            delegate.translate(text, sourceCode = source, targetCode = targetLanguageCode)
        }

    private companion object {
        const val FALLBACK_SOURCE = "en"
    }

    /** 异常映射策略：一处定义，两个入口共用（避免 when 复杂度膨胀）。 */
    private enum class Mapping {
        TRANSLATE,
        MODEL_DOWNLOAD,
    }

    private fun failureFor(
        mapping: Mapping,
        error: Throwable,
    ): TranslationFailure =
        when {
            error is TranslationException -> error.failure
            error is IOException && mapping == Mapping.TRANSLATE -> TranslationFailure.NETWORK
            error is IOException -> TranslationFailure.MODEL_DOWNLOAD_FAILED
            else -> TranslationFailure.FAILED
        }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> runMapped(
        mapping: Mapping,
        block: suspend () -> T,
    ): T =
        try {
            block()
        } catch (error: CancellationException) {
            // 取消必须原样上抛，不得折叠为翻译失败（网络层 0.19.3 教训）。
            throw error
        } catch (error: Exception) {
            // 需要把 ML Kit 的任意失败折叠成语义化类别（UNKNOWN_HOST / IO → 网络类，其余 → FAILED）。
            @Suppress("TooGenericExceptionCaught")
            throw TranslationException(failureFor(mapping, error), error)
        }
}
