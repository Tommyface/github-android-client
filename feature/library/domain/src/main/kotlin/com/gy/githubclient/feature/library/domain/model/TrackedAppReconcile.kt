/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.domain.model

import com.gy.githubclient.core.domain.library.InstalledPackageState

/**
 * 把「本机实际装了什么」合进台账记录（B2/B3）。
 *
 * 纯函数，不碰数据库也不碰 PackageManager：仓储层负责取状态与落库，
 * 这里只回答「这条记录该变成什么样」，因此可以穷举测试。
 *
 * 三条规则：
 * 1. 装着：以系统 versionName 为准。用户手填错了自愈，在系统里升级了自动跟上；
 * 2. 没装：清空版本号。留着旧版本号会让界面断言「已是最新」，而本机根本没有它；
 * 3. 包名未知（null）：原样返回。宁可不动，也不能把老记录误判成「已卸载」。
 */
fun reconcileInstalledVersion(
    app: TrackedApp,
    state: InstalledPackageState?,
): TrackedApp =
    when (state) {
        is InstalledPackageState.Installed -> {
            val actual = state.versionName?.trim()?.takeIf { it.isNotBlank() }
            if (actual == null || actual == app.installedVersion) app else app.copy(installedVersion = actual)
        }

        InstalledPackageState.NotInstalled ->
            if (app.installedVersion.isBlank()) app else app.copy(installedVersion = "")

        null -> app
    }
