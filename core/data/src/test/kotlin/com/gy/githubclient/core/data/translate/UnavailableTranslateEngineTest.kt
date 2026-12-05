/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.translate

import com.gy.githubclient.core.domain.translate.TranslationException
import com.gy.githubclient.core.domain.translate.TranslationFailure
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

/**
 * `ghcDisableTranslate=true` 降级引擎：任何路径不触碰 ML Kit。
 *
 * 必须报 UNAVAILABLE 而不是"识别不出语言"——否则界面会说"识别不出这段文字的语言"，
 * 用户完全不知道真正原因是这个包没内置引擎（0.21.1 的真实投诉）。
 */
class UnavailableTranslateEngineTest {
    private val engine = UnavailableTranslateEngine()

    @Test
    fun detectLanguageReportsUnavailable() =
        runTest {
            try {
                engine.detectLanguage("hello world")
                fail("should throw")
            } catch (error: TranslationException) {
                assertEquals(TranslationFailure.UNAVAILABLE, error.failure)
            }
        }

    @Test
    fun isModelDownloadedAlwaysFalse() =
        runTest {
            assertFalse(engine.isModelDownloaded("zh"))
        }

    @Test
    fun downloadModelReportsUnavailable() =
        runTest {
            try {
                engine.downloadModel("zh")
                fail("should throw")
            } catch (error: TranslationException) {
                assertEquals(TranslationFailure.UNAVAILABLE, error.failure)
            }
        }

    @Test
    fun translateReportsUnavailable() =
        runTest {
            try {
                engine.translate("text", "zh", sourceLanguageCode = "en")
                fail("should throw")
            } catch (error: TranslationException) {
                assertEquals(TranslationFailure.UNAVAILABLE, error.failure)
            }
        }
}
