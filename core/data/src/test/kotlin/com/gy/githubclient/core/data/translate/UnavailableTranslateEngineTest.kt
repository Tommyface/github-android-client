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
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

/** `ghcDisableTranslate=true` 降级引擎：任何路径不触碰 ML Kit，且语义化失败类别正确。 */
class UnavailableTranslateEngineTest {
    private val engine = UnavailableTranslateEngine()

    @Test
    fun detectLanguageAlwaysReturnsNull() =
        runTest {
            assertNull(engine.detectLanguage("hello world"))
        }

    @Test
    fun isModelDownloadedAlwaysFalse() =
        runTest {
            assertFalse(engine.isModelDownloaded("zh"))
        }

    @Test
    fun downloadModelFailsWithModelDownloadFailure() =
        runTest {
            try {
                engine.downloadModel("zh")
                fail("should throw")
            } catch (error: TranslationException) {
                assertEquals(TranslationFailure.MODEL_DOWNLOAD_FAILED, error.failure)
            }
        }

    @Test
    fun translateFailsWithGenericFailure() =
        runTest {
            try {
                engine.translate("text", "zh")
                fail("should throw")
            } catch (error: TranslationException) {
                assertEquals(TranslationFailure.FAILED, error.failure)
            }
        }
}
