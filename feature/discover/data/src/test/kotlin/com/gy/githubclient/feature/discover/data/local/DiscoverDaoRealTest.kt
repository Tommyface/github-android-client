/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.data.local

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

/** DiscoverDao 真实执行：批量 upsert 的 REPLACE 语义、按 category+name 排序、clearAll。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiscoverDaoRealTest {
    private lateinit var db: DiscoverDatabase
    private lateinit var dao: DiscoverDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room
                .inMemoryDatabaseBuilder(context, DiscoverDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = db.discoverDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(
        key: String,
        category: String = "trending",
        name: String = key,
    ) = DiscoverItemEntity(
        key = key,
        category = category,
        owner = "octo",
        name = name,
        tagline = "tag",
        topicsCsv = "kotlin",
        latestReleaseJson = null,
        fetchedAt = null,
    )

    @Test
    fun upsertAllThenObserveSortedByCategoryAndName() =
        runTest {
            dao.upsertAll(listOf(entity("zeta", name = "z"), entity("alpha", name = "a"), entity("beta", category = "aaa")))
            val rows = dao.observeAll().first()
            assertEquals(listOf("beta", "alpha", "zeta"), rows.map { it.key })
        }

    @Test
    fun upsertAllReplacesSamePrimaryKey() =
        runTest {
            dao.upsertAll(listOf(entity("k")))
            dao.upsertAll(listOf(entity("k", name = "renamed")))
            val rows = dao.observeAll().first()
            assertEquals(1, rows.size)
            assertEquals("renamed", rows.single().name)
        }

    @Test
    fun clearAllEmptiesTable() =
        runTest {
            dao.upsertAll(listOf(entity("k1"), entity("k2")))
            dao.clearAll()
            assertEquals(emptyList<DiscoverItemEntity>(), dao.observeAll().first())
        }
}
