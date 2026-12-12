/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.data

import android.app.NotificationManager
import android.content.Context
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.gy.githubclient.feature.download.data.local.DownloadDao
import com.gy.githubclient.feature.download.data.local.toDomain
import com.gy.githubclient.feature.download.data.local.toEntity
import com.gy.githubclient.feature.download.data.worker.DownloadNotifications
import com.gy.githubclient.feature.download.data.worker.DownloadWorker
import com.gy.githubclient.feature.download.domain.model.DownloadRequest
import com.gy.githubclient.feature.download.domain.model.DownloadStats
import com.gy.githubclient.feature.download.domain.model.DownloadStatus
import com.gy.githubclient.feature.download.domain.model.DownloadTask
import com.gy.githubclient.feature.download.domain.repository.DownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import java.util.UUID

/** 下载任务管理门面：Room 持久化 + WorkManager 入队。 */
class DownloadManagerImpl(
    private val context: Context,
    private val dao: DownloadDao,
) : DownloadManager {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    override fun observeTasks(): Flow<List<DownloadTask>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeStats(): Flow<DownloadStats> =
        dao.observeAll().map { list ->
            DownloadStats(
                active = list.count { !it.toDomain().status.isTerminal },
                done = list.count { it.status == DownloadStatus.DONE.name },
                failed = list.count { it.status == DownloadStatus.FAILED.name },
                totalBytesDownloaded = list.sumOf { it.bytesDownloaded },
            )
        }

    override suspend fun getTask(id: String): DownloadTask? = dao.getById(id)?.toDomain()

    override suspend fun enqueue(request: DownloadRequest): String {
        val id = UUID.randomUUID().toString()
        val now = Clock.System.now().toString()
        val task =
            DownloadTask(
                id = id,
                request = request,
                status = DownloadStatus.QUEUED,
                totalBytes = if (request.totalBytes > 0) request.totalBytes else null,
                createdAt = now,
                updatedAt = now,
            )
        dao.upsert(task.toEntity())
        enqueueWork(task)
        return id
    }

    override suspend fun cancel(id: String) {
        if (dao.getById(id) == null) return
        workManager.cancelWorkById(UUID.fromString(id))
        dao.updateStatus(id, DownloadStatus.CANCELLED.name, "用户取消", Clock.System.now().toString())
    }

    override suspend fun retry(id: String) {
        val task = dao.getById(id)?.toDomain() ?: return
        val now = Clock.System.now().toString()
        dao.updateStatus(id, DownloadStatus.QUEUED.name, null, now)
        enqueueWork(task.copy(status = DownloadStatus.QUEUED, error = null, updatedAt = now))
    }

    override suspend fun remove(id: String) {
        workManager.cancelWorkById(UUID.fromString(id))
        dao.delete(id)
    }

    override suspend fun clearCompleted() = dao.clearCompleted()

    private fun enqueueWork(task: DownloadTask) {
        val input =
            Data
                .Builder()
                .putString(DownloadWorker.KEY_TASK_ID, task.id)
                .putString(DownloadWorker.KEY_URL, task.request.url)
                .putString(DownloadWorker.KEY_FILE_NAME, task.request.fileName)
                .putLong(DownloadWorker.KEY_ASSET_ID, task.request.assetId)
                .putLong(DownloadWorker.KEY_TOTAL_BYTES, task.request.totalBytes)
                .putString(DownloadWorker.KEY_SHA256, task.request.expectedSha256)
                .putBoolean(DownloadWorker.KEY_REQUIRE_OWN_SIGNATURE, task.request.requireOwnSignature)
                .build()
        val work =
            OneTimeWorkRequestBuilder<DownloadWorker>()
                // 关键：work 的 id 必须等于任务 id，否则 cancelWorkById(UUID.fromString(taskId))
                // 取消的是一个不存在的 work，界面上点「取消」等于什么都没发生。
                .setId(UUID.fromString(task.id))
                .setInputData(input)
                .addTag(TAG_DOWNLOAD)
                .build()
        workManager.enqueue(work)
    }

    override suspend fun reconcile() {
        withContext(Dispatchers.IO) {
            // WorkManager 查不出来时不碰数据库：宁可什么都不修，也不要误把所有任务标成失败。
            val liveWorkIds = liveWorkIds() ?: return@withContext
            val active = runCatching { dao.getActive() }.getOrDefault(emptyList())
            active.filterNot { it.id in liveWorkIds }.forEach { stale -> markInterrupted(stale.id) }
            cancelOrphanNotifications()
        }
    }

    /** 未结束的 work id 集合；查询失败返回 null（表示这次对账不可信）。 */
    private suspend fun liveWorkIds(): Set<String>? =
        runCatching {
            workManager
                .getWorkInfosByTag(TAG_DOWNLOAD)
                .get()
                .filterNot { it.state.isFinished }
                .mapTo(mutableSetOf()) { it.id.toString() }
        }.getOrNull()

    private suspend fun markInterrupted(taskId: String) {
        runCatching {
            dao.updateStatus(
                id = taskId,
                status = DownloadStatus.FAILED.name,
                error = INTERRUPTED_REASON,
                updatedAt = Clock.System.now().toString(),
            )
        }
    }

    /**
     * 清掉「库里没有对应任务」的下载通知。
     *
     * 判定靠 id 区间（[NOTIFICATION_ID_BASE, BASE + SPAN)）而不是渠道名，
     * 这样在 API 24/25 上也能用（低版本没有 Notification.getChannelId）。
     */
    private suspend fun cancelOrphanNotifications() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val keep =
            runCatching { dao.getActive() }.getOrDefault(emptyList()).mapTo(mutableSetOf()) { task ->
                DownloadNotifications.idFor(task.id)
            }
        val posted = runCatching { manager.activeNotifications.toList() }.getOrDefault(emptyList())
        posted
            .filter { it.id in DOWNLOAD_NOTIFICATION_RANGE }
            .filterNot { it.id in keep }
            .forEach { stale -> runCatching { manager.cancel(stale.tag, stale.id) } }
    }

    private companion object {
        const val TAG_DOWNLOAD = "release_download"
        const val INTERRUPTED_REASON = "任务已中断（进程被系统回收），请重试"

        val DOWNLOAD_NOTIFICATION_RANGE =
            DownloadNotifications.NOTIFICATION_ID_BASE until
                DownloadNotifications.NOTIFICATION_ID_BASE + DownloadNotifications.NOTIFICATION_ID_SPAN
    }
}
