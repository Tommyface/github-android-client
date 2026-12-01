/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.translate

import org.junit.Assert.assertEquals
import org.junit.Test

/** [TranslationDecider]：语言检测后的动作判定与目标语言解析（纯函数）。 */
class TranslationDeciderTest {
    // ── decide：检测到语言 ──────────────────────────────────────────

    @Test
    fun `detect null yields UNDETECTED`() {
        assertEquals(TranslateAction.UNDETECTED, TranslationDecider.decide(null, "en", modelAvailable = true))
    }

    @Test
    fun `detected equals target yields SAME_LANGUAGE`() {
        assertEquals(
            TranslateAction.SAME_LANGUAGE,
            TranslationDecider.decide("en", "en", modelAvailable = true),
        )
    }

    @Test
    fun `detected differs and model available yields TRANSLATE`() {
        assertEquals(
            TranslateAction.TRANSLATE,
            TranslationDecider.decide("en", "zh", modelAvailable = true),
        )
    }

    @Test
    fun `detected differs and model missing yields NEEDS_DOWNLOAD`() {
        assertEquals(
            TranslateAction.NEEDS_DOWNLOAD,
            TranslationDecider.decide("en", "zh", modelAvailable = false),
        )
    }

    @Test
    fun `undetected wins over missing model`() {
        assertEquals(
            TranslateAction.UNDETECTED,
            TranslationDecider.decide(null, "zh", modelAvailable = false),
        )
    }

    // ── resolveTargetCode：目标语言解析（设置优先，系统语言回退） ──────

    @Test
    fun `stored valid code wins`() {
        assertEquals("ja", TranslationDecider.resolveTargetCode("ja", systemLanguage = "zh"))
    }

    @Test
    fun `stored null falls back to supported system language`() {
        assertEquals("zh", TranslationDecider.resolveTargetCode(null, systemLanguage = "zh"))
    }

    @Test
    fun `unsupported system language falls back to en`() {
        assertEquals("en", TranslationDecider.resolveTargetCode(null, systemLanguage = "xx"))
    }

    @Test
    fun `stored unsupported code falls back to system language`() {
        assertEquals("en", TranslationDecider.resolveTargetCode("zz", systemLanguage = "en"))
    }

    @Test
    fun `stored unsupported and unsupported system falls back to en`() {
        assertEquals("en", TranslationDecider.resolveTargetCode("zz", systemLanguage = "xx"))
    }
}
