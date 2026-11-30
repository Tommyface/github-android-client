/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.starred.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** StarredDao 全方法真实执行：排序桶替换、按fullName删除、全清。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StarredDaoRealTest {
    private lateinit var db: StarredDatabase
    private lateinit var dao: StarredDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room
                .inMemoryDatabaseBuilder(context, StarredDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = db.starredDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(
        id: Long,
        bucket: String = "stars",
        page: Int = 1,
        fullName: String = "octo/r$id",
    ) = StarredEntity(
        id = id,
        name = "r$id",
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
        stargazersCount = 3,
        forksCount = 1,
        openIssuesCount = 0,
        updatedAt = "2026-01-01T00:00:00Z",
        topicsCsv = "",
        visibility = "public",
        sortBucket = bucket,
        page = page,
    )

    @Test
    fun replaceBucketClearsStaleAndSortsByPage() =
        runTest {
            dao.upsertAll(listOf(entity(1), entity(2)))
            dao.replaceBucket("stars", listOf(entity(30, page = 2), entity(31, page = 1)))
            assertEquals(listOf(31L, 30L), dao.observeAll().first().map { it.id })
        }

    @Test
    fun deleteByFullNameRemovesOnlyMatch() =
        runTest {
            dao.upsertAll(listOf(entity(1), entity(2)))
            dao.deleteByFullName("octo/r1")
            assertEquals(listOf(2L), dao.observeAll().first().map { it.id })
        }

    @Test
    fun clearBucketKeepsOtherBuckets() =
        runTest {
            dao.upsertAll(listOf(entity(1, bucket = "a"), entity(2, bucket = "b")))
            dao.clearBucket("a")
            assertEquals(listOf(2L), dao.observeAll().first().map { it.id })
            dao.clearAll()
            assertEquals(emptyList<StarredEntity>(), dao.observeAll().first())
        }
}
