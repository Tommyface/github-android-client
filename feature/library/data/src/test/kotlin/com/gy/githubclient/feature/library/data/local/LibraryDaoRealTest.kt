/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.data.local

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

/** LibraryDao 真实执行：REPLACE upsert、按 addedAt+displayName 排序、按 fullName 删除。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryDaoRealTest {
    private lateinit var db: LibraryDatabase
    private lateinit var dao: LibraryDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room
                .inMemoryDatabaseBuilder(context, LibraryDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = db.libraryDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(
        fullName: String,
        addedAt: String = "2026-01-01",
        displayName: String = fullName,
    ) = TrackedAppEntity(
        fullName = fullName,
        owner = fullName.substringBefore('/'),
        name = fullName.substringAfter('/'),
        displayName = displayName,
        installedVersion = "v1.0",
        abi = "arm64-v8a",
        addedAt = addedAt,
    )

    @Test
    fun upsertAndObserveSortedByAddedAtThenDisplayName() =
        runTest {
            dao.upsert(entity("o/late", addedAt = "2026-02-01"))
            dao.upsert(entity("o/beta", addedAt = "2026-01-01", displayName = "B"))
            dao.upsert(entity("o/alpha", addedAt = "2026-01-01", displayName = "A"))
            val rows = dao.observeAll().first()
            assertEquals(listOf("o/alpha", "o/beta", "o/late"), rows.map { it.fullName })
        }

    @Test
    fun upsertReplacesSameFullName() =
        runTest {
            dao.upsert(entity("o/app"))
            dao.upsert(entity("o/app", displayName = "Renamed"))
            val rows = dao.observeAll().first()
            assertEquals(1, rows.size)
            assertEquals("Renamed", rows.single().displayName)
        }

    @Test
    fun removeDeletesOnlyMatch() =
        runTest {
            dao.upsert(entity("o/a"))
            dao.upsert(entity("o/b"))
            dao.remove("o/a")
            assertEquals(listOf("o/b"), dao.observeAll().first().map { it.fullName })
            dao.remove("o/missing")
            assertEquals(1, dao.observeAll().first().size)
        }
}
