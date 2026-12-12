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
import com.gy.githubclient.feature.download.domain.model.ReconcileReport
import com.gy.githubclient.feature.download.domain.repository.DownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import java.util.UUID
import java.util.concurrent.TimeUnit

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

    override suspend fun reconcile(): ReconcileReport =
        withContext(Dispatchers.IO) {
            // 顺序：先摸 WorkManager 里还活着的 work，杀掉库里已经没有记录的幽灵 work，
            // 再清通知，最后才对账任务状态。任何一步失败都不影响后面的步骤。
            val liveWorkIds = liveWorkIds()
            val ghosts = if (liveWorkIds == null) 0 else cancelGhostWorks(liveWorkIds)
            if (ghosts > 0) delay(CANCEL_GRACE_MS) // 等 worker 真正停下，否则它会把通知又贴回来
            val cleared = runCatching { clearStaleNotifications() }.getOrDefault(0)
            if (liveWorkIds == null) {
                return@withContext ReconcileReport(
                    notificationsCleared = cleared,
                    cancelledGhostWorks = ghosts,
                )
            }
            val interrupted =
                runCatching { dao.getActive() }
                    .getOrDefault(emptyList())
                    .filterNot { task -> task.id in liveWorkIds }
            interrupted.forEach { stale -> markInterrupted(stale.id) }
            ReconcileReport(
                markedInterrupted = interrupted.size,
                notificationsCleared = cleared,
                cancelledGhostWorks = ghosts,
            )
        }

    /**
     * 取消「WorkManager 里还活着、但库里已经没有这条任务」的 work，返回取消条数。
     *
     * WorkManager 的 work 是持久化的：跨版本覆盖安装、清过应用数据之后，
     * 旧 work 依然会被重新调度执行。而 `DownloadWorker` 的全部入参都来自 work 自带的
     * inputData，不依赖 Room，于是它会照常下载、照常贴通知——用户看到的就是
     * 「通知栏有两条 15% 的下载，下载管理里 0 个任务，点哪都取消不掉」。
     * 通知能 cancel 掉一瞬间，但 worker 下一个进度回调立刻又贴回来，所以必须先把 work 杀掉。
     */
    private suspend fun cancelGhostWorks(liveWorkIds: Set<String>): Int {
        val known = runCatching { dao.allIds() }.getOrDefault(emptyList()).toSet()
        val ghostIds = liveWorkIds.filterNot { it in known }
        ghostIds.forEach { id ->
            runCatching { workManager.cancelWorkById(UUID.fromString(id)) }
        }
        return ghostIds.size
    }

    /** 未结束的 work id 集合；查询失败或超时返回 null（表示这次对账不可信）。 */
    private suspend fun liveWorkIds(): Set<String>? =
        runCatching {
            workManager
                .getWorkInfosByTag(TAG_DOWNLOAD)
                .get(QUERY_TIMEOUT_SECONDS, TimeUnit.SECONDS)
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
     * 清掉「库里没有对应进行中任务」的下载通知，返回清掉的条数。
     *
     * 两条路径：
     * 1. 能枚举到活动通知 → 精确取消（渠道名或 id 区间命中、且不在 keep 集合里）；
     * 2. 枚举为空且库里确实没有进行中任务 → 按 id 区间兜底扫一遍。
     *    部分定制 ROM 的 `getActiveNotifications()` 会返回空数组，这条兜底是给它们留的。
     */
    private suspend fun clearStaleNotifications(): Int {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return 0
        val keep = activeNotificationIds()
        val posted = runCatching { manager.activeNotifications.toList() }.getOrDefault(emptyList())
        val stale = posted.filter { DownloadNotifications.isDownloadNotification(it) }.filterNot { it.id in keep }
        if (stale.isNotEmpty()) {
            stale.forEach { postedNotification ->
                runCatching { manager.cancel(postedNotification.tag, postedNotification.id) }
            }
            return stale.size
        }
        if (posted.isEmpty() && keep.isEmpty()) {
            DOWNLOAD_NOTIFICATION_RANGE.forEach { id -> runCatching { manager.cancel(null, id) } }
        }
        return 0
    }

    private suspend fun activeNotificationIds(): Set<Int> =
        runCatching { dao.getActive() }
            .getOrDefault(emptyList())
            .mapTo(mutableSetOf()) { task -> DownloadNotifications.idFor(task.id) }

    private companion object {
        const val TAG_DOWNLOAD = "release_download"
        const val INTERRUPTED_REASON = "任务已中断（进程被系统回收），请重试"
        const val QUERY_TIMEOUT_SECONDS = 3L
        const val CANCEL_GRACE_MS = 800L

        val DOWNLOAD_NOTIFICATION_RANGE =
            DownloadNotifications.NOTIFICATION_ID_BASE until
                DownloadNotifications.NOTIFICATION_ID_BASE + DownloadNotifications.NOTIFICATION_ID_SPAN
    }
}
