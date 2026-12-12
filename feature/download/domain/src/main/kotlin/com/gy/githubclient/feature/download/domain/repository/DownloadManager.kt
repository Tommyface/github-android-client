/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.domain.repository

import com.gy.githubclient.feature.download.domain.model.DownloadRequest
import com.gy.githubclient.feature.download.domain.model.DownloadStats
import com.gy.githubclient.feature.download.domain.model.DownloadTask
import com.gy.githubclient.feature.download.domain.model.ReconcileReport
import kotlinx.coroutines.flow.Flow

/**
 * 下载任务管理契约。
 * 负责把下载请求持久化、入队到 WorkManager、并对外暴露可观察的任务列表。
 * 真正的网络传输由 core 的 Downloader 实现，本契约是任务生命周期的门面。
 */
interface DownloadManager {
    fun observeTasks(): Flow<List<DownloadTask>>

    fun observeStats(): Flow<DownloadStats>

    suspend fun getTask(id: String): DownloadTask?

    /**
     * 与 WorkManager、通知栏对账：
     * - 库里的「进行中」任务若在 WorkManager 中已不存在（进程被系统回收），标记为失败；
     * - 通知栏里还挂着、但库里已无对应进行中任务的孤儿通知，直接取消。
     *
     * 没有这一步时，进程被杀留下的任务会永远停在「进行中」，通知也永远停在某个百分比。
     */
    suspend fun reconcile(): ReconcileReport

    /** 提交下载请求：落库 + 入队后台任务，返回任务 id。 */
    suspend fun enqueue(request: DownloadRequest): String

    suspend fun cancel(id: String)

    suspend fun retry(id: String)

    suspend fun remove(id: String)

    suspend fun clearCompleted()
}
