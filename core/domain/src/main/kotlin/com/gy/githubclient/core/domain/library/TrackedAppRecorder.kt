/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.library

/**
 * 把「刚下载完的包属于哪个仓库、是什么版本」登记到应用库的端口。
 *
 * 为什么放在 core:domain 而不是直接让下载模块调用应用库：
 * konsist 规则 5 禁止 feature 之间新增横向依赖（债务只减不增）。下载侧只认这个接口，
 * 由 `feature/library/data` 提供实现并在 Koin 里绑定，两个 feature 互不相识。
 *
 * 为什么挂在「下载完成」而不是「安装完成」：
 * 安装动作交给系统安装器（`startActivity(ACTION_INSTALL_PACKAGE)`），应用拿不到
 * "用户是否点了安装"的同步结果；Android 也没有可靠的安装完成回调（PACKAGE_ADDED
 * 是隐式广播，进程不在时收不到）。而下载完成时本地已经有 APK，包内 versionName
 * 是可读的事实——台账记「本地已备好哪个版本」，比记一个猜出来的「已安装」更诚实。
 */
interface TrackedAppRecorder {
    /**
     * 记录一次下载完成的 APK。实现方应容错：解析失败、仓库坐标缺失时静默跳过，
     * 不得因为台账登记失败而影响下载结果。
     */
    suspend fun recordDownloadedApk(
        owner: String,
        name: String,
        apkPath: String,
    )
}
