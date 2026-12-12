/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.domain.usecase

import com.gy.githubclient.feature.download.domain.model.DownloadRequest
import com.gy.githubclient.feature.download.domain.model.DownloadStats
import com.gy.githubclient.feature.download.domain.model.DownloadTask
import com.gy.githubclient.feature.download.domain.repository.DownloadManager
import kotlinx.coroutines.flow.Flow

/** 观察下载任务列表。 */
class ObserveDownloadsUseCase(
    private val manager: DownloadManager,
) {
    operator fun invoke(): Flow<List<DownloadTask>> = manager.observeTasks()
}

/** 观察下载统计。 */
class ObserveDownloadStatsUseCase(
    private val manager: DownloadManager,
) {
    operator fun invoke(): Flow<DownloadStats> = manager.observeStats()
}

/** 提交下载请求；同时实现 core:domain 的入队端口，供跨 feature 注入（4.3 清账）。 */
class EnqueueDownloadUseCase(
    private val manager: DownloadManager,
) : com.gy.githubclient.core.domain.download.DownloadEnqueuer {
    suspend operator fun invoke(request: DownloadRequest): String = manager.enqueue(request)

    override suspend fun enqueue(request: com.gy.githubclient.core.domain.download.DownloadRequest): String =
        invoke(request)
}

/** 取消下载。 */
class CancelDownloadUseCase(
    private val manager: DownloadManager,
) {
    suspend operator fun invoke(id: String) = manager.cancel(id)
}

/** 重试失败任务。 */
class RetryDownloadUseCase(
    private val manager: DownloadManager,
) {
    suspend operator fun invoke(id: String) = manager.retry(id)
}

/** 删除任务记录。 */
class RemoveDownloadUseCase(
    private val manager: DownloadManager,
) {
    suspend operator fun invoke(id: String) = manager.remove(id)
}

/** 清空已完成记录。 */
class ClearCompletedDownloadsUseCase(
    private val manager: DownloadManager,
) {
    suspend operator fun invoke() = manager.clearCompleted()
}

/**
 * 进下载页时对账一次：回收被系统打断的任务、清掉孤儿通知。
 *
 * 这是 v0.21.23 的修复点——用户遇到的现象是「通知栏挂着两条 15% 的下载，
 * 下载管理里却是 0 个任务」，因为进程被回收后通知没人取消，库里也找不到对应记录。
 */
class ReconcileDownloadsUseCase(
    private val manager: DownloadManager,
) {
    suspend operator fun invoke() = manager.reconcile()
}
