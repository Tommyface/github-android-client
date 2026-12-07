/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain

import com.gy.githubclient.feature.discover.domain.model.StarDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** C3：star 增量只能从自采快照算，算不出来时必须返回 null 而不是 0。 */
class StarDeltaTest {
    @Test
    fun computesDeltaAgainstSevenDayBaseline() {
        val history =
            listOf(
                "2026-11-25" to 1000,
                "2026-11-30" to 1100,
                "2026-12-06" to 1300,
            )
        // 基准取 11-29(=12-06 减 7 天)之前最近的一条，即 11-25 的 1000。
        assertEquals(300, StarDelta.compute(history, "2026-12-06", 7))
    }

    @Test
    fun returnsNullWhenHistoryTooShort() {
        val history = listOf("2026-12-03" to 1000, "2026-12-06" to 1100)
        assertNull("只有 3 天数据不能冒充 7 日增量", StarDelta.compute(history, "2026-12-06", 7))
    }

    @Test
    fun returnsNullForEmptyHistoryOrInvalidDate() {
        assertNull(StarDelta.compute(emptyList(), "2026-12-06", 7))
        assertNull(StarDelta.compute(listOf("bad-date" to 1, "2026-12-06" to 2), "2026-12-06", 7))
    }

    @Test
    fun baselinePrefersEntryClosestToWindowStart() {
        val history =
            listOf(
                "2026-11-01" to 100,
                "2026-11-28" to 900,
                "2026-12-06" to 1000,
            )
        // 用 11-28 做基准（+100），而不是 11-01（+900）——后者是 35 天的涨幅。
        assertEquals(100, StarDelta.compute(history, "2026-12-06", 7))
    }
}
