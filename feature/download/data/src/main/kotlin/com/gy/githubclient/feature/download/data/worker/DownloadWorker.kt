/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.data.worker

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.gy.githubclient.core.domain.library.TrackedAppRecorder
import com.gy.githubclient.core.domain.network.AssetIdentity
import com.gy.githubclient.core.domain.network.Downloader
import com.gy.githubclient.feature.download.data.download.ApkSignatureVerifier
import com.gy.githubclient.feature.download.data.download.Sha256Verifier
import com.gy.githubclient.feature.download.data.local.DownloadDao
import com.gy.githubclient.feature.download.domain.model.DownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.Clock
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** 后台下载 Worker：调用 Downloader，实时更新 Room 任务状态与前台通知。 */
@Suppress("TooGenericExceptionCaught")
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params),
    KoinComponent {
    private val downloader: Downloader by inject()
    private val dao: DownloadDao by inject()
    private val trackedAppRecorder: TrackedAppRecorder by inject()

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        // 幽灵 work 防护：work 的入参全在 inputData 里，不依赖 Room，所以一条「库里已经
        // 没有记录」的旧 work 照样会跑完、照样贴通知，变成谁也看不见、也取消不掉的下载。
        // 每次调度先确认库里还有这条任务，没有就立刻收摊并把通知撤掉。
        val record = runCatching { dao.getById(taskId) }.getOrNull()
        if (record == null || record.status in TERMINAL_STATUSES) {
            runCatching {
                applicationContext
                    .getSystemService(NotificationManager::class.java)
                    ?.cancel(DownloadNotifications.idFor(taskId))
            }
            return Result.failure()
        }
        val url = inputData.getString(KEY_URL) ?: return Result.failure()
        val fileName = inputData.getString(KEY_FILE_NAME) ?: return Result.failure()
        val assetId = inputData.getLong(KEY_ASSET_ID, 0L)
        val totalBytes = inputData.getLong(KEY_TOTAL_BYTES, -1L)
        val expectedSha256 = inputData.getString(KEY_SHA256)
        val requireOwnSignature = inputData.getBoolean(KEY_REQUIRE_OWN_SIGNATURE, false)

        DownloadNotifications.ensureChannel(applicationContext)
        val notificationId = DownloadNotifications.idFor(taskId)
        val title = fileName.substringBeforeLast('.', fileName)
        // setForeground 在 Android 12+ 会抛 ForegroundServiceStartNotAllowedException、
        // 在 targetSdk 34+ 清单缺 dataSync 类型时抛 MissingForegroundServiceTypeException。
        // 原实现把它放在 try 之外，异常直接逃出 doWork 导致进程崩溃：点下载闪退、
        // 重开时 WorkManager 重跑同一任务再崩、直到重试耗尽才恢复。
        // 现在降级为"无前台通知继续下载"，绝不让 UI 进程崩。
        // 前台服务起不来时系统可能随时杀掉后台任务，但仍尝试下载：失败会走下面的 catch。
        safeForeground(notificationId, title, "准备下载…", null, indeterminate = true)
        runCatching { markStatus(taskId, DownloadStatus.DOWNLOADING, null) }

        val spec = DownloadSpec(taskId, url, fileName, assetId, totalBytes, expectedSha256, requireOwnSignature)
        // 最外层兜底：任何逃出业务 try 的异常（通知、数据库）都只标记失败，绝不让进程崩。
        return runCatching { downloadAndFinish(spec, notificationId, title) }
            .getOrElse { e ->
                if (e is CancellationException) throw e
                runCatching { markStatus(taskId, DownloadStatus.FAILED, e.message ?: "下载失败") }
                Result.failure()
            }
    }

    /** 一次下载任务的全部入参，避免长参数列表（detekt LongParameterList）。 */
    private data class DownloadSpec(
        val taskId: String,
        val url: String,
        val fileName: String,
        val assetId: Long,
        val totalBytes: Long,
        val expectedSha256: String?,
        val requireOwnSignature: Boolean,
    )

    private suspend fun downloadAndFinish(
        spec: DownloadSpec,
        notificationId: Int,
        title: String,
    ): Result {
        val taskId = spec.taskId
        val fileName = spec.fileName
        val expectedSha256 = spec.expectedSha256
        try {
            downloader
                .download(
                    url = spec.url,
                    suggestedFileName = fileName,
                    bypassMirror = false,
                    identity = AssetIdentity(assetId = spec.assetId, size = spec.totalBytes),
                ).collect { progress ->
                    dao.updateProgress(
                        id = taskId,
                        bytes = progress.bytesDownloaded,
                        total = progress.totalBytes,
                        percent = progress.percent,
                        status = DownloadStatus.DOWNLOADING.name,
                        updatedAt = now(),
                    )
                    safeForeground(
                        notificationId,
                        title,
                        "${progress.percent ?: "?"}%",
                        progress.percent,
                    )
                }

            val path = downloader.getDownloadedFilePath(fileName)
            if (path == null) {
                markStatus(taskId, DownloadStatus.FAILED, "下载完成但未找到文件")
                return Result.failure()
            }

            // 完整性校验：有官方 sha256 摘要时必须一致；镜像传输被篡改/截断的文件在此拦截。
            if (expectedSha256 != null && !Sha256Verifier.verify(java.io.File(path), expectedSha256)) {
                val actual = Sha256Verifier.digest(java.io.File(path))
                java.io.File(path).delete()
                markStatus(
                    taskId,
                    DownloadStatus.FAILED,
                    "SHA-256 校验失败，文件已删除（预期 $expectedSha256，实际 $actual）",
                )
                safeForeground(notificationId, title, "校验失败已删除", 100)
                return Result.failure()
            }

            // APK 签名指纹校验（v0.5.3 M3）：只对**自更新包**生效。
            // 期望指纹按构建变体取：debug 用公开调试证书指纹，release 用正式证书指纹（M0-08）。
            //
            // 为什么必须收窄到自更新：商店 / 应用库 / Discover 下载的是**别人**签名的 APK，
            // 拿本 App 的证书去比必然不匹配。原实现对所有 .apk 无条件校验，
            // 结果是每一个第三方 APK 都被判「签名不匹配」并删除——追踪与安装整条链失效。
            // 第三方 APK 的可信性由上面的 GitHub digest（SHA-256）担保；没有摘要时不硬拦，
            // 因为此时拿不到任何可校验的期望值，拦下来只会让正常下载全部失败。
            if (spec.requireOwnSignature && fileName.endsWith(".apk", ignoreCase = true)) {
                val certHex = apkCertificateHex(path)
                val expected = ApkSignatureVerifier.expectedFor(isDebuggableBuild())
                if (certHex == null || !ApkSignatureVerifier.matches(certHex, expected)) {
                    java.io.File(path).delete()
                    markStatus(taskId, DownloadStatus.FAILED, "APK 签名指纹不匹配（防替换校验），文件已删除")
                    safeForeground(notificationId, title, "签名不匹配已删除", 100)
                    return Result.failure()
                }
            }

            dao.updateComplete(taskId, path, DownloadStatus.DONE.name, now())
            safeForeground(notificationId, title, "下载完成", 100)
            recordToLibrary(taskId, path)
            return Result.success()
        } catch (c: CancellationException) {
            // WorkManager 取消（用户停止、约束失效、进程回收）不是下载失败：
            // 原实现把 `CancellationException` 一起 catch 住，标成 FAILED 并返回 failure，
            // 于是"我主动取消"在列表里显示为"下载失败"，还可能触发 WorkManager 重试。
            // 这条分支必须放在 `catch (Exception)` 之前——它是 Exception 的子类。
            throw c
        } catch (e: Exception) {
            markStatus(taskId, DownloadStatus.FAILED, e.message ?: "下载失败")
            return Result.failure()
        }
    }

    private suspend fun markStatus(
        taskId: String,
        status: DownloadStatus,
        error: String?,
    ) {
        dao.updateStatus(taskId, status.name, error, now())
    }

    /**
     * 把这次下载的版本登记进应用库（0.21.4 / B1）。
     *
     * 台账里的「已装版本」原先靠用户在添加表单手填，装完不更新，
     * 「可更新 / 已是最新」因此建立在一个可能填错的数字上。现在从已下载 APK 的
     * 包内 versionName 回写——这是产物自带的事实，不需要用户参与。
     *
     * 只处理 .apk；非 APK 产物（zip、日志、测试报告）与缺少仓库坐标的任务直接跳过。
     * 登记失败一律吞掉：台账是辅助信息，不能把一个成功的下载变成失败。
     */
    private suspend fun recordToLibrary(
        taskId: String,
        apkPath: String,
    ) {
        if (!apkPath.endsWith(".apk", ignoreCase = true)) return
        val task = runCatching { dao.getById(taskId) }.getOrNull() ?: return
        val owner = task.repoOwner?.takeIf { it.isNotBlank() } ?: return
        val repo = task.repoName?.takeIf { it.isNotBlank() } ?: return
        runCatching { trackedAppRecorder.recordDownloadedApk(owner, repo, apkPath) }
    }

    /**
     * 前台通知的安全封装：失败只返回 false，不抛异常。
     *
     * v0.21.16 的真因（真机堆栈实证，Android 17 / API 37）：
     * `ForegroundInfo(id, notification)` 两参构造把 `foregroundServiceType` 置为 0（none），
     * WorkManager 随即用 type=none 调 `Service.startForeground`，系统抛
     * `InvalidForegroundServiceTypeException`（API 34 起是 MissingForegroundServiceTypeException）。
     * 这行异常发生在 **SystemForegroundService.onStartCommand** 里、由主线程 UncaughtException
     * 带出，`runCatching` 根本兜不住 —— 清单里声明了 dataSync 也没用，运行时显式传 0 会覆盖它。
     *
     * 后果链：点下载 → 前台服务起不来 → 进程崩；重开 App 时 WorkManager 重跑同一任务 →
     * 同一个异常 → 又崩，看起来就是"启动闪退、进不去界面"。
     *
     * 修法：显式把 `FOREGROUND_SERVICE_TYPE_DATA_SYNC` 传进去（API 29+）。
     */
    private suspend fun safeForeground(
        notificationId: Int,
        title: String,
        text: String,
        percent: Int?,
        indeterminate: Boolean = false,
    ): Boolean {
        val notification = DownloadNotifications.build(applicationContext, title, text, percent, indeterminate)
        val info =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                ForegroundInfo(notificationId, notification)
            }
        return runCatching { setForeground(info) }.isSuccess
    }

    /**
     * 当前安装包是否可调试（debuggable）。
     *
     * 用运行时 FLAG_DEBUGGABLE 而非编译期常量：数据层不应依赖 app 模块，
     * 且这样测试包/正式包各自使用对应的期望证书指纹。
     */
    private fun isDebuggableBuild(): Boolean =
        applicationContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    /** 读取 APK 的签名证书 SHA-256（hex）；解析失败返回 null（调用方按不匹配处理）。 */
    private fun apkCertificateHex(apkPath: String): String? {
        val pm = applicationContext.packageManager
        val flags =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
        val info = pm.getPackageArchiveInfo(apkPath, flags) ?: return null
        val signatures =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.apkContentsSigners?.toList()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.toList()
            }
        val cert = signatures?.firstOrNull() ?: return null
        return ApkSignatureVerifier.certificateSha256Hex(cert.toByteArray())
    }

    private fun now(): String = Clock.System.now().toString()

    companion object {
        val TERMINAL_STATUSES =
            setOf(DownloadStatus.DONE.name, DownloadStatus.FAILED.name, DownloadStatus.CANCELLED.name)

        const val KEY_TASK_ID = "taskId"
        const val KEY_URL = "url"
        const val KEY_FILE_NAME = "fileName"
        const val KEY_ASSET_ID = "assetId"
        const val KEY_TOTAL_BYTES = "totalBytes"
        const val KEY_SHA256 = "expectedSha256"
        const val KEY_REQUIRE_OWN_SIGNATURE = "requireOwnSignature"
    }
}
