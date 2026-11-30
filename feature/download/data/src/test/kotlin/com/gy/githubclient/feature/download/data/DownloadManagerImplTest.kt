/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.gy.githubclient.feature.download.data.local.DownloadDao
import com.gy.githubclient.feature.download.data.local.DownloadDatabase
import com.gy.githubclient.feature.download.domain.model.DownloadRequest
import com.gy.githubclient.feature.download.domain.model.DownloadStats
import com.gy.githubclient.feature.download.domain.model.DownloadStatus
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
 * DownloadManagerImpl 全方法真实执行：内存 Room + Robolectric 初始化的 WorkManager，
 * 验证入队落库、取消/重试状态翻转、remove 删除、统计聚合与终态过滤。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadManagerImplTest {
    private lateinit var context: Context
    private lateinit var db: DownloadDatabase
    private lateinit var dao: DownloadDao
    private lateinit var manager: DownloadManagerImpl

    private val request =
        DownloadRequest(
            url = "https://example.com/app.apk",
            fileName = "app.apk",
            suggestedFileName = "app.apk",
            repoOwner = "octo",
            repoName = "client",
            releaseTag = "v1.0",
            assetId = 1L,
            totalBytes = 1000L,
        )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db =
            Room
                .inMemoryDatabaseBuilder(context, DownloadDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = db.downloadDao()
        try {
            WorkManager.initialize(context, Configuration.Builder().build())
        } catch (_: IllegalStateException) {
            // 已被初始化（清单合并或同 JVM 复用）则直接使用。
        }
        manager = DownloadManagerImpl(context, dao)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun enqueuePersistsQueuedTaskAndReturnsId() =
        runTest {
            val id = manager.enqueue(request)
            val task = manager.getTask(id)
            assertNotNull(task)
            assertEquals(DownloadStatus.QUEUED, task?.status)
            assertEquals("app.apk", task?.request?.fileName)
            assertEquals(1000L, task?.totalBytes)
        }

    @Test
    fun getTaskUnknownIdReturnsNull() =
        runTest {
            assertNull(manager.getTask("no-such-id"))
        }

    @Test
    fun cancelFlipsStatusToCancelled() =
        runTest {
            val id = manager.enqueue(request)
            manager.cancel(id)
            assertEquals(DownloadStatus.CANCELLED, manager.getTask(id)?.status)
        }

    @Test
    fun cancelUnknownIdIsNoOp() =
        runTest {
            manager.cancel("no-such-id")
            assertTrue(manager.observeTasks().first().isEmpty())
        }

    @Test
    fun retryResetsStatusToQueued() =
        runTest {
            val id = manager.enqueue(request)
            manager.cancel(id)
            manager.retry(id)
            assertEquals(DownloadStatus.QUEUED, manager.getTask(id)?.status)
        }

    @Test
    fun retryUnknownIdIsNoOp() =
        runTest {
            manager.retry("no-such-id")
            assertTrue(manager.observeTasks().first().isEmpty())
        }

    @Test
    fun removeDeletesTask() =
        runTest {
            val id = manager.enqueue(request)
            manager.remove(id)
            assertNull(manager.getTask(id))
        }

    @Test
    fun clearCompletedRemovesTerminalRows() =
        runTest {
            val id = manager.enqueue(request)
            dao.updateStatus(id, DownloadStatus.DONE.name, null, "2026-01-02T00:00:00Z")
            val other = manager.enqueue(request)
            manager.clearCompleted()
            assertNull(manager.getTask(id))
            assertNotNull(manager.getTask(other))
        }

    @Test
    fun observeTasksMapsEntitiesToDomain() =
        runTest {
            val id = manager.enqueue(request)
            val tasks = manager.observeTasks().first()
            assertEquals(1, tasks.size)
            assertEquals(id, tasks.single().id)
        }

    @Test
    fun observeStatsAggregatesCountsAndBytes() =
        runTest {
            val id = manager.enqueue(request)
            dao.updateProgress(id, 300L, 1000L, 30, DownloadStatus.DOWNLOADING.name, "2026-01-02T00:00:00Z")
            val second = manager.enqueue(request)
            dao.updateStatus(second, DownloadStatus.FAILED.name, "boom", "2026-01-02T00:00:00Z")
            val stats = manager.observeStats().first()
            assertEquals(DownloadStats(active = 1, done = 0, failed = 1, totalBytesDownloaded = 300), stats)
        }
}
