/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.ops

import org.junit.Assert.assertEquals
import org.junit.Test

/** 配额比例计算（M22）：除零保护与边界。 */
class RateLimitInfoTest {
    @Test
    fun `常规配额按已用比例计算`() {
        val info = RateLimitInfo(limit = 5000, remaining = 1250, resetEpochSeconds = 0)
        assertEquals(0.75f, info.usedRatio, 0.0001f)
        assertEquals(0.25f, info.remainingRatio, 0.0001f)
    }

    @Test
    fun `额度用尽时已用比例为 1`() {
        val info = RateLimitInfo(limit = 60, remaining = 0, resetEpochSeconds = 0)
        assertEquals(1f, info.usedRatio, 0.0001f)
        assertEquals(0f, info.remainingRatio, 0.0001f)
    }

    @Test
    fun `limit 为 0 不除零且按用尽处理`() {
        val info = RateLimitInfo(limit = 0, remaining = 0, resetEpochSeconds = 0)
        assertEquals(1f, info.usedRatio, 0.0001f)
    }

    @Test
    fun `remaining 大于 limit 时比例被夹到 0 到 1`() {
        val info = RateLimitInfo(limit = 100, remaining = 150, resetEpochSeconds = 0)
        assertEquals(0f, info.usedRatio, 0.0001f)
        assertEquals(1f, info.remainingRatio, 0.0001f)
    }
}
