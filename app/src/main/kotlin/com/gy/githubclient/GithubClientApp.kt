/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient

import android.app.Application
import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.gy.githubclient.di.appModules
import com.gy.githubclient.diagnostics.StartupCrashDiag
import com.gy.githubclient.feature.download.domain.repository.DownloadManager
import com.gy.githubclient.platform.diagnostics.CrashRecorder
import com.gy.githubclient.platform.diagnostics.StructuredLogger
import com.gy.githubclient.update.UpdateCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import java.util.concurrent.TimeUnit

class GithubClientApp : Application() {
    override fun attachBaseContext(base: Context) {
        // 时序 P0：必须先 super.attachBaseContext(base)，再 install(this)。
        // super 之前 mBase == null，此时若 install 内部走到 Application.getApplicationContext()
        // 会 NPE（被 runCatching 吞掉）→ 诊断处理器永远装不上，后续崩溃全部不可见。
        super.attachBaseContext(base)
        StartupCrashDiag.install(this)
    }

    override fun onCreate() {
        super.onCreate()
        // 崩溃捕获移到 onCreate：attachBaseContext 阶段 getApplicationContext()
        // 尚未就绪（v0.19.5 起 StructuredLogger 在此构造即 NPE → 启动闪退，0.19.12
        // 诊断页实证）。Application onCreate 时 context 已完整。
        runCatching {
            // v0.21.15：不再依赖 ACRA 采集。
            // 事实证明 acraReady 为 true 时 writeFallback=false，而 ACRA 在 KEY_VALUE_LIST 下
            // 交给本地 sender 的报告取不到任何单字段（连 PHONE_MODEL 都空），导出的十条记录全是空壳，
            // 排查全靠猜。自带处理器直接拿 Throwable，堆栈一定完整，设备信息自己补。
            val logger = StructuredLogger(this)
            CrashRecorder.install(this, logger, writeFallback = true)
        }
        val logger = StructuredLogger(this)
        logger.info("app_start", mapOf("version" to BuildConfig.VERSION_NAME))
        // startKoin 失败也不能吞掉崩溃现场：记录到诊断 prefs 后原样抛出，
        // 由全局处理器接住，MainActivity 下次启动可独立渲染诊断页。
        runCatching {
            startKoin {
                androidContext(this@GithubClientApp)
                // OAuth client_id 下发给 data 层（OAuthDeviceFlowRepositoryImpl）。
                properties(mapOf("oauth.clientId" to BuildConfig.OAUTH_CLIENT_ID))
                modules(appModules)
            }
        }.onFailure {
            StartupCrashDiag.record(StartupCrashDiag.prefs(this), it, "startKoin")
            throw it
        }
        runCatching { scheduleUpdateCheck() }
        runCatching { sweepOrphanDownloads() }
    }

    /**
     * 启动即清扫下载区的遗留状态。
     *
     * 用户不会主动去点「下载管理」，所以对账不能只挂在那个页面的 ViewModel 上：
     * 一条跨版本存活下来的幽灵下载，会在通知栏一直挂着进度，直到有人进那个页面才可能被处理。
     */
    private fun sweepOrphanDownloads() {
        val manager = runCatching { GlobalContext.get().get<DownloadManager>() }.getOrNull() ?: return
        appScope.launch { runCatching { manager.reconcile() } }
    }

    /** 自更新检查：每 6 小时一次，KEEP 策略避免重复排队；304 条件请求零配额消耗。 */
    private fun scheduleUpdateCheck() {
        val request =
            PeriodicWorkRequestBuilder<UpdateCheckWorker>(UPDATE_CHECK_INTERVAL_HOURS, TimeUnit.HOURS)
                .build()
        WorkManager
            .getInstance(this)
            .enqueueUniquePeriodicWork(UPDATE_CHECK_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private companion object {
        const val UPDATE_CHECK_WORK_NAME = "update_check"
        const val UPDATE_CHECK_INTERVAL_HOURS = 6L
    }
}
