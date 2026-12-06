/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.data

import android.content.Context
import com.gy.githubclient.core.domain.library.InstalledPackageProbe
import com.gy.githubclient.core.domain.library.InstalledPackageState
import com.gy.githubclient.platform.apkinstall.ApkInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 用 `PackageManager` 查询本机安装状态（B2/B3）。
 *
 * 只做一件事：把「这个包名在本机是什么版本 / 有没有」翻译成 [InstalledPackageState]。
 * 判定逻辑（要不要清版本号、要不要从「可更新」里剔除）在仓储层，可用 JVM 单测穷举。
 */
class InstalledPackageProbeImpl(
    private val context: Context,
) : InstalledPackageProbe {
    override suspend fun probe(packageName: String): InstalledPackageState =
        withContext(Dispatchers.IO) {
            if (packageName.isBlank()) return@withContext InstalledPackageState.NotInstalled
            val facts =
                ApkInspector.inspectInstalled(context, packageName)
                    ?: return@withContext InstalledPackageState.NotInstalled
            InstalledPackageState.Installed(versionName = facts.versionName)
        }
}
