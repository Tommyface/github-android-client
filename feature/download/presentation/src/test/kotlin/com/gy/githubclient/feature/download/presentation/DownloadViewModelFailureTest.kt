/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.presentation

import com.gy.githubclient.feature.download.domain.model.DownloadRequest
import com.gy.githubclient.feature.download.domain.model.DownloadStats
import com.gy.githubclient.feature.download.domain.model.DownloadTask
import com.gy.githubclient.feature.download.domain.model.ReconcileReport
import com.gy.githubclient.feature.download.domain.repository.DownloadManager
import com.gy.githubclient.feature.download.domain.usecase.CancelDownloadUseCase
import com.gy.githubclient.feature.download.domain.usecase.ClearCompletedDownloadsUseCase
import com.gy.githubclient.feature.download.domain.usecase.ObserveDownloadStatsUseCase
import com.gy.githubclient.feature.download.domain.usecase.ObserveDownloadsUseCase
import com.gy.githubclient.feature.download.domain.usecase.ReconcileDownloadsUseCase
import com.gy.githubclient.feature.download.domain.usecase.RemoveDownloadUseCase
import com.gy.githubclient.feature.download.domain.usecase.RetryDownloadUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * 数据层抛异常时，下载管理页必须退回空态，而不是把异常冒到主线程闪退。
 *
 * v0.21.11 的回归防线：修复前 `stateIn` 上游是裸的，Room 抛一次异常整页就崩。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadViewModelFailureTest {
    // Unconfined：订阅即立刻跑上游，不需要手动推进调度器。
    // 注意必须在测试方法外 setMain——在 runTest 内部设置时 TestMainDispatcher 已定，
    // 仍会报 "Module with the Main dispatcher had failed to initialize"。
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `订阅抛异常时退回默认值而不是崩溃`() =
        runTest {
            val manager = ThrowingManager()
            val viewModel =
                DownloadViewModel(
                    observeDownloads = ObserveDownloadsUseCase(manager),
                    observeStats = ObserveDownloadStatsUseCase(manager),
                    cancel = CancelDownloadUseCase(manager),
                    retry = RetryDownloadUseCase(manager),
                    remove = RemoveDownloadUseCase(manager),
                    clearCompleted = ClearCompletedDownloadsUseCase(manager),
                    reconcile = ReconcileDownloadsUseCase(manager),
                )

            val tasksJob = launch { viewModel.tasks.collect {} }
            val statsJob = launch { viewModel.stats.collect {} }

            assertEquals(emptyList<DownloadTask>(), viewModel.tasks.value)
            // 上游先发一条真实数据再抛，catch 之后必须收敛到默认值。
            assertEquals(DownloadStats(0, 0, 0, 0L), viewModel.stats.value)

            tasksJob.cancel()
            statsJob.cancel()
        }

    /** 任务流直接抛；统计流先发一条再抛——两种失败形态都要被兜住。 */
    private class ThrowingManager : DownloadManager {
        override fun observeTasks(): Flow<List<DownloadTask>> =
            flow {
                error("download.db 打不开")
            }

        override fun observeStats(): Flow<DownloadStats> =
            flow {
                emit(DownloadStats(3, 1, 1, 1024L))
                error("download.db 打不开")
            }

        override suspend fun getTask(id: String): DownloadTask? = null

        override suspend fun reconcile() = ReconcileReport()

        override suspend fun enqueue(request: DownloadRequest): String = "task-id"

        override suspend fun cancel(id: String) = Unit

        override suspend fun retry(id: String) = Unit

        override suspend fun remove(id: String) = Unit

        override suspend fun clearCompleted() = Unit
    }
}
