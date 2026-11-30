/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DownloadDao 全方法真实执行：Robolectric 内存库跑 Room 生成实现（DAO + Database Impl），
 * 逐条验证 SQL 语义（排序、REPLACE 冲突、状态清理、进度覆盖）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadDaoRealTest {
    private lateinit var db: DownloadDatabase
    private lateinit var dao: DownloadDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room
                .inMemoryDatabaseBuilder(context, DownloadDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = db.downloadDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun task(
        id: String,
        status: String = "PENDING",
        bytes: Long = 0L,
        fileName: String = "app.apk",
    ) = DownloadTaskEntity(
        id = id,
        url = "https://example.com/$fileName",
        fileName = fileName,
        suggestedFileName = fileName,
        repoOwner = "octocat",
        repoName = "repo",
        releaseTag = "v1.0",
        assetId = 42L,
        totalBytes = 1000L,
        useMirror = false,
        status = status,
        bytesDownloaded = bytes,
        totalBytesActual = null,
        percent = null,
        filePath = null,
        error = null,
        createdAt = "2026-01-0${id.last()}T00:00:00Z",
        updatedAt = "2026-01-0${id.last()}T00:00:00Z",
        mirrorName = null,
    )

    @Test
    fun upsertGetByIdAndObserveAllSortedByCreatedAtDesc() =
        runTest {
            dao.upsert(task("1"))
            dao.upsert(task("3"))
            dao.upsert(task("2"))
            val all = dao.observeAll().first()
            assertEquals(listOf("3", "2", "1"), all.map { it.id })
            val found = dao.getById("2")
            assertNotNull(found)
            assertEquals("app.apk", found?.fileName)
            assertNull(dao.getById("missing"))
        }

    @Test
    fun upsertReplaceUpdatesExistingRow() =
        runTest {
            dao.upsert(task("1"))
            dao.upsert(task("1", status = "RUNNING", bytes = 500L))
            val rows = dao.observeAll().first()
            assertEquals(1, rows.size)
            assertEquals("RUNNING", rows.single().status)
            assertEquals(500L, rows.single().bytesDownloaded)
        }

    @Test
    fun updateStatusSetsStatusAndError() =
        runTest {
            dao.upsert(task("1"))
            dao.updateStatus("1", "FAILED", "boom", "2026-02-01T00:00:00Z")
            val row = dao.getById("1")!!
            assertEquals("FAILED", row.status)
            assertEquals("boom", row.error)
            assertEquals("2026-02-01T00:00:00Z", row.updatedAt)
        }

    @Test
    fun updateProgressOverwritesBytesAndPercent() =
        runTest {
            dao.upsert(task("1"))
            dao.updateProgress("1", 640L, 1000L, 64, "RUNNING", "2026-02-01T00:00:00Z")
            val row = dao.getById("1")!!
            assertEquals(640L, row.bytesDownloaded)
            assertEquals(1000L, row.totalBytesActual)
            assertEquals(64, row.percent)
            assertEquals("RUNNING", row.status)
        }

    @Test
    fun updateCompleteSetsPath() =
        runTest {
            dao.upsert(task("1"))
            dao.updateComplete("1", "/tmp/app.apk", "DONE", "2026-02-01T00:00:00Z")
            val row = dao.getById("1")!!
            assertEquals("/tmp/app.apk", row.filePath)
            assertEquals("DONE", row.status)
        }

    @Test
    fun deleteRemovesSingleRow() =
        runTest {
            dao.upsert(task("1"))
            dao.upsert(task("2"))
            dao.delete("1")
            assertEquals(listOf("2"), dao.observeAll().first().map { it.id })
        }

    @Test
    fun clearCompletedOnlyRemovesTerminalStates() =
        runTest {
            dao.upsert(task("1", status = "DONE"))
            dao.upsert(task("2", status = "FAILED"))
            dao.upsert(task("3", status = "CANCELLED"))
            dao.upsert(task("4", status = "RUNNING"))
            dao.upsert(task("5", status = "PENDING"))
            dao.clearCompleted()
            assertEquals(
                setOf("4", "5"),
                dao
                    .observeAll()
                    .first()
                    .map { it.id }
                    .toSet(),
            )
        }

    @Test
    fun allFileNamesReturnsEveryRow() =
        runTest {
            dao.upsert(task("1", fileName = "a.apk"))
            dao.upsert(task("2", fileName = "b.apk"))
            assertTrue(dao.allFileNames().containsAll(listOf("a.apk", "b.apk")))
            assertEquals(2, dao.allFileNames().size)
        }
}
