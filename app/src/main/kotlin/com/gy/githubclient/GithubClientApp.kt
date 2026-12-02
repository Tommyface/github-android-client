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
import com.gy.githubclient.platform.diagnostics.AcraCrashCapture
import com.gy.githubclient.platform.diagnostics.CrashRecorder
import com.gy.githubclient.platform.diagnostics.StructuredLogger
import com.gy.githubclient.update.UpdateCheckWorker
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import java.util.concurrent.TimeUnit

class GithubClientApp : Application() {
    override fun attachBaseContext(base: Context) {
        // 时序 P0：必须先 super.attachBaseContext(base)，再 install(this)。
        // super 之前 mBase == null，此时若 install 内部走到 Application.getApplicationContext()
        // 会 NPE（被 runCatching 吞掉）→ 诊断处理器永远装不上，后续崩溃全部不可见。
        super.attachBaseContext(base)
        StartupCrashDiag.install(this)
        runCatching {
            // ACRA 崩溃采集必须最先装（早于 Koin 与任何业务初始化）：
            // 仅采集 + 本地映射 sender，零上传；失败静默，由 CrashRecorder 兜底落盘。
            val acraReady = AcraCrashCapture.install(this)
            val logger = StructuredLogger(base)
            CrashRecorder.install(base, logger, writeFallback = !acraReady)
        }.onFailure { StartupCrashDiag.record(StartupCrashDiag.prefs(base), it, "attachBaseContext") }
    }

    override fun onCreate() {
        super.onCreate()
        // 崩溃捕获已在 attachBaseContext 安装（ACRA 采集 + CrashRecorder 本地留痕）。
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

    private companion object {
        const val UPDATE_CHECK_WORK_NAME = "update_check"
        const val UPDATE_CHECK_INTERVAL_HOURS = 6L
    }
}
