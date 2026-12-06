/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.domain

import com.gy.githubclient.feature.library.domain.model.RecentRelease
import com.gy.githubclient.feature.library.domain.model.mergeRecentReleases
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** C2：跨仓库发布流的合并规则。 */
class RecentFeedTest {
    private fun release(
        repo: String,
        tag: String,
        publishedAt: String?,
        prerelease: Boolean = false,
    ) = RecentRelease(
        owner = repo.substringBefore("/"),
        name = repo.substringAfter("/"),
        tagName = tag,
        publishedAt = publishedAt,
        isPrerelease = prerelease,
        htmlUrl = "https://github.com/$repo/releases/$tag",
    )

    @Test
    fun mergesByPublishTimeDescending() {
        val feed =
            mergeRecentReleases(
                listOf(
                    listOf(release("o/a", "v1.0", "2026-01-01T00:00:00Z"), release("o/a", "v0.9", "2025-12-01T00:00:00Z")),
                    listOf(release("o/b", "v2.0", "2026-02-01T00:00:00Z")),
                ),
                limit = 10,
            )

        assertEquals(listOf("v2.0", "v1.0", "v0.9"), feed.map { it.tagName })
    }

    @Test
    fun deduplicatesSameRepoTAndTag() {
        val duplicated = release("o/a", "v1.0", "2026-01-01T00:00:00Z")
        val feed = mergeRecentReleases(listOf(listOf(duplicated), listOf(duplicated)), limit = 10)

        assertEquals(1, feed.size)
    }

    @Test
    fun unknownPublishTimeSortsLast() {
        val feed =
            mergeRecentReleases(
                listOf(
                    listOf(release("o/a", "v-unknown", null), release("o/a", "v1.0", "2026-01-01T00:00:00Z")),
                ),
                limit = 10,
            )

        // 空时间不能被当成"最早"挤掉真实数据，而要沉到最后。
        assertEquals("v1.0", feed.first().tagName)
        assertEquals("v-unknown", feed.last().tagName)
    }

    @Test
    fun limitIsRespectedAndZeroYieldsEmpty() {
        val releases = (1..5).map { release("o/a", "v$it.0", "2026-01-0${it}T00:00:00Z") }

        assertEquals(2, mergeRecentReleases(listOf(releases), limit = 2).size)
        assertTrue(mergeRecentReleases(listOf(releases), limit = 0).isEmpty())
    }
}
