/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.feature.download.domain.model.DownloadStats
import com.gy.githubclient.feature.download.domain.model.DownloadTask
import com.gy.githubclient.feature.download.domain.usecase.CancelDownloadUseCase
import com.gy.githubclient.feature.download.domain.usecase.ClearCompletedDownloadsUseCase
import com.gy.githubclient.feature.download.domain.usecase.ObserveDownloadStatsUseCase
import com.gy.githubclient.feature.download.domain.usecase.ObserveDownloadsUseCase
import com.gy.githubclient.feature.download.domain.usecase.ReconcileDownloadsUseCase
import com.gy.githubclient.feature.download.domain.usecase.RemoveDownloadUseCase
import com.gy.githubclient.feature.download.domain.usecase.RetryDownloadUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 下载管理页 ViewModel。
 *
 * v0.21.11：所有订阅与事件都加异常边界。此前这里是裸的 `viewModelScope.launch { useCase() }`
 * 和裸 `stateIn`——数据层抛一次异常（Room 打开失败、迁移校验不过、DAO 查询报错），
 * 异常会从协程冒到主线程，表现为**打开页面即闪退**，且页面越有用越像「这个功能坏了」。
 * 现在的约定：读失败退回空态、点失败不带走进程；真因交给崩溃留痕去记。
 */
@Suppress("LongParameterList") // 用例按 Koin 注入平铺，沿用 DevSettingsViewModel 的先例
class DownloadViewModel(
    observeDownloads: ObserveDownloadsUseCase,
    observeStats: ObserveDownloadStatsUseCase,
    private val cancel: CancelDownloadUseCase,
    private val retry: RetryDownloadUseCase,
    private val remove: RemoveDownloadUseCase,
    private val clearCompleted: ClearCompletedDownloadsUseCase,
    private val reconcile: ReconcileDownloadsUseCase,
) : ViewModel() {
    init {
        // 进页面先对账：把被系统回收的「进行中」任务标成失败，并清掉挂着的孤儿通知。
        launchSafely { reconcile() }
    }

    val tasks: StateFlow<List<DownloadTask>> =
        observeDownloads()
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val stats: StateFlow<DownloadStats> =
        observeStats()
            .catch { emit(DownloadStats(0, 0, 0, 0L)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadStats(0, 0, 0, 0L))

    fun onCancel(id: String) = launchSafely { cancel(id) }

    fun onRetry(id: String) = launchSafely { retry(id) }

    fun onRemove(id: String) = launchSafely { remove(id) }

    fun onClearCompleted() = launchSafely { clearCompleted() }

    /**
     * 手动清一次通知栏里的残留下载。
     *
     * 自动对账只在进页面时跑一次；用户若在页面已经打开的情况下通知还在，
     * 说明那次对账没生效（枚举被 ROM 限制等），给他一个能反复点的按钮而不是干等。
     */
    fun onCleanupOrphanNotifications() = launchSafely { reconcile() }

    /** 事件不抛给进程：取消要重抛，其余吞掉——点了没反应好过整页闪退。 */
    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // 有意静默：诊断信息由 StructuredLogger / CrashRecorder 记录，界面不阻塞。
            }
        }
    }
}
