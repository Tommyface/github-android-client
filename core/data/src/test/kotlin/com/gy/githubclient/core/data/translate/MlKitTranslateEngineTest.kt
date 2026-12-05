/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.translate

import com.gy.githubclient.core.domain.translate.TranslationException
import com.gy.githubclient.core.domain.translate.TranslationFailure
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [MlKitTranslateEngine] 的降级与异常映射测试：
 * ML Kit 通过 [MlKitDelegate] 接口包装，测试用 Fake，不依赖真实模型。
 */
class MlKitTranslateEngineTest {
    /** 可编程 Fake：按用例抛出不同异常或返回固定值。 */
    private class FakeDelegate(
        private val detect: suspend (String) -> String? = { "en" },
        private val hasModel: suspend (String) -> Boolean = { true },
        private val download: suspend (String) -> Unit = {},
        private val supported: (String) -> Boolean = { it == "en" || it == "zh" },
        private val translateFn: suspend (String, String, String) -> String = { text, _, _ -> "T:$text" },
    ) : MlKitDelegate {
        var downloadCalls = 0
        var lastSource: String? = null

        override suspend fun detectLanguage(text: String): String? = detect(text)

        override suspend fun isModelDownloaded(languageCode: String): Boolean = hasModel(languageCode)

        override suspend fun downloadModel(languageCode: String) {
            downloadCalls++
            download(languageCode)
        }

        override fun supportsLanguage(languageCode: String): Boolean = supported(languageCode)

        override suspend fun translate(
            text: String,
            sourceCode: String,
            targetCode: String,
        ): String {
            lastSource = sourceCode
            return translateFn(text, sourceCode, targetCode)
        }
    }

    /** 挂起块异常捕获助手：runTest 内 try/catch，避免嵌套 runTest。 */
    private suspend fun failureOf(block: suspend () -> Unit): TranslationFailure =
        try {
            block()
            throw AssertionError("expected TranslationException but nothing thrown")
        } catch (expected: TranslationException) {
            expected.failure
        }

    @Test
    fun `translate passes text through delegate`() =
        runTest {
            val engine = MlKitTranslateEngine(FakeDelegate())
            assertEquals("T:hello", engine.translate("hello", targetLanguageCode = "zh", sourceLanguageCode = "en"))
        }

    @Test
    fun `detected source language is forwarded to ml kit`() =
        runTest {
            // ML Kit 缺源语言会在 getClient 直接抛异常，所以"检测到 en"必须真的传到 delegate。
            val delegate = FakeDelegate()
            val engine = MlKitTranslateEngine(delegate)
            engine.translate("hello", targetLanguageCode = "zh", sourceLanguageCode = "ja")
            assertEquals("ja", delegate.lastSource)
        }

    @Test
    fun `unsupported source language falls back to english`() =
        runTest {
            val delegate = FakeDelegate(supported = { it == "en" })
            val engine = MlKitTranslateEngine(delegate)
            engine.translate("hello", targetLanguageCode = "zh", sourceLanguageCode = "tlh")
            assertEquals("en", delegate.lastSource)
        }

    @Test
    fun `missing source language falls back to english`() =
        runTest {
            val delegate = FakeDelegate()
            val engine = MlKitTranslateEngine(delegate)
            engine.translate("hello", targetLanguageCode = "zh")
            assertEquals("en", delegate.lastSource)
        }

    @Test
    fun `io exception in translate maps to NETWORK failure`() =
        runTest {
            val engine =
                MlKitTranslateEngine(
                    FakeDelegate(translateFn = { _, _, _ -> throw java.io.IOException("offline") }),
                )
            val failure = failureOf { engine.translate("hello", targetLanguageCode = "zh") }
            assertEquals(TranslationFailure.NETWORK, failure)
        }

    @Test
    fun `unexpected exception in translate maps to FAILED`() =
        runTest {
            val engine =
                MlKitTranslateEngine(
                    FakeDelegate(translateFn = { _, _, _ -> throw IllegalStateException("boom") }),
                )
            val failure = failureOf { engine.translate("hello", targetLanguageCode = "zh") }
            assertEquals(TranslationFailure.FAILED, failure)
        }

    @Test
    fun `download failure maps to MODEL_DOWNLOAD_FAILED`() =
        runTest {
            val engine =
                MlKitTranslateEngine(
                    FakeDelegate(download = { throw java.io.IOException("no network") }),
                )
            val failure = failureOf { engine.downloadModel("zh") }
            assertEquals(TranslationFailure.MODEL_DOWNLOAD_FAILED, failure)
        }

    @Test
    fun `model check delegates unchanged`() =
        runTest {
            val engine = MlKitTranslateEngine(FakeDelegate(hasModel = { it == "zh" }))
            assertEquals(true, engine.isModelDownloaded("zh"))
            assertEquals(false, engine.isModelDownloaded("en"))
        }

    @Test
    fun `und detection maps und tag to null`() =
        runTest {
            val engine = MlKitTranslateEngine(FakeDelegate(detect = { "und" }))
            assertEquals(null, engine.detectLanguage("???"))
        }
}
