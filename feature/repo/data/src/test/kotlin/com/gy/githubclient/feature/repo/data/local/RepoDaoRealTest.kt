/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * RepoDao 全方法真实执行：Robolectric 内存库跑 Room 生成实现，
 * 验证 bucket 缓存语义（replaceBucket 清残留、ETag 元数据、分页排序、收藏位更新）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepoDaoRealTest {
    private lateinit var db: RepoDatabase
    private lateinit var dao: RepoDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room
                .inMemoryDatabaseBuilder(context, RepoDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = db.repoDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(
        id: Long,
        fullName: String = "octo/repo$id",
        bucket: String = "all",
        page: Int = 1,
        starred: Boolean = false,
    ) = RepoEntity(
        id = id,
        name = "repo$id",
        fullName = fullName,
        ownerLogin = "octo",
        ownerAvatarUrl = null,
        ownerHtmlUrl = "https://github.com/octo",
        description = null,
        htmlUrl = "https://github.com/$fullName",
        isPrivate = false,
        isFork = false,
        isArchived = false,
        defaultBranch = "main",
        language = "Kotlin",
        stargazersCount = 10,
        forksCount = 2,
        openIssuesCount = 1,
        updatedAt = "2026-01-01T00:00:00Z",
        topicsCsv = "kotlin",
        visibility = "public",
        licenseKey = null,
        licenseName = null,
        permAdmin = false,
        permMaintain = false,
        permPush = false,
        permTriage = false,
        permPull = true,
        isStarred = starred,
        bucket = bucket,
        page = page,
    )

    @Test
    fun replaceBucketClearsStaleRowsAndStoresEtag() =
        runTest {
            dao.upsertAll(listOf(entity(1), entity(2)))
            dao.replaceBucket("all", listOf(entity(3)), "\"etag-a\"")
            assertEquals(listOf("octo/repo3"), dao.observeByBucket("all").first().map { it.fullName })
            assertEquals("\"etag-a\"", dao.getEtag("all"))
        }

    @Test
    fun replaceBucketWithNullEtagLeavesMetaEmpty() =
        runTest {
            dao.replaceBucket("all", listOf(entity(1)), null)
            assertNull(dao.getEtag("all"))
        }

    @Test
    fun observeByBucketIsolatedAndSortedByPageThenUpdatedAt() =
        runTest {
            dao.replaceBucket(
                "b1",
                listOf(entity(10, bucket = "b1", page = 2), entity(11, bucket = "b1", page = 1)),
                "\"e1\"",
            )
            dao.replaceBucket("b2", listOf(entity(20, bucket = "b2")), "\"e2\"")
            assertEquals(listOf(11L, 10L), dao.observeByBucket("b1").first().map { it.id })
            assertEquals(listOf(20L), dao.observeByBucket("b2").first().map { it.id })
        }

    @Test
    fun getByIdAndFindByFullName() =
        runTest {
            dao.upsertAll(listOf(entity(7)))
            assertEquals(7L, dao.getById(7L)?.id)
            assertNull(dao.getById(99L))
            assertEquals(7L, dao.findByFullName("octo/repo7")?.id)
            assertNull(dao.findByFullName("nope/nope"))
        }

    @Test
    fun appendAllAddsNextPageWithoutTouchingEtag() =
        runTest {
            dao.replaceBucket("all", listOf(entity(1)), "\"etag-keep\"")
            dao.appendAll(listOf(entity(2, page = 2)))
            assertEquals(2, dao.observeByBucket("all").first().size)
            assertEquals("\"etag-keep\"", dao.getEtag("all"))
        }

    @Test
    fun updateStarredFlipsOnlyTargetRow() =
        runTest {
            dao.upsertAll(listOf(entity(1), entity(2)))
            dao.updateStarred(1, true)
            assertEquals(true, dao.getById(1)?.isStarred)
            assertEquals(false, dao.getById(2)?.isStarred)
        }

    @Test
    fun clearBucketAndClearAll() =
        runTest {
            dao.upsertAll(listOf(entity(1, bucket = "a"), entity(2, bucket = "b")))
            dao.clearBucket("a")
            assertEquals(emptyList<RepoEntity>(), dao.observeByBucket("a").first())
            assertEquals(1, dao.observeByBucket("b").first().size)
            dao.setEtag(RepoListMetaEntity("a", "\"e\""))
            dao.clearAll()
            dao.clearAllMeta()
            assertNull(dao.getEtag("a"))
        }
}
