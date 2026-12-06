/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.library

/**
 * 本机某个包名的安装现状。
 *
 * 只有「装着 / 没装」两种事实，没有第三种猜测：读不到包信息就是没装
 * （`PackageManager.getPackageInfo` 对未安装包抛 NameNotFoundException）。
 */
sealed interface InstalledPackageState {
    /** 已安装；[versionName] 可能为 null（极少数包不带 versionName）。 */
    data class Installed(
        val versionName: String?,
    ) : InstalledPackageState

    /** 本机没有这个包，或包名不可用。 */
    data object NotInstalled : InstalledPackageState
}

/**
 * 查询本机安装状态的能力。
 *
 * 应用库打开时用它跟台账对账：装着的读真实版本，卸载了的标出来。
 * 放在 core:domain 是为了让 `feature/library/data` 的仓储逻辑可以纯 JVM 单测——
 * 平台耦合（`PackageManager`）只存在于实现里。
 */
interface InstalledPackageProbe {
    suspend fun probe(packageName: String): InstalledPackageState
}
