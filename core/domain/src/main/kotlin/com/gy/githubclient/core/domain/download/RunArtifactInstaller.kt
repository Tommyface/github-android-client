/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.download

/**
 * CI 产物安装端口（M20）：把一个 Actions artifact（zip）下载、解出 APK、交给系统安装器。
 *
 * 为什么单独一个端口而不是复用 [DownloadEnqueuer]：
 * - artifact 下载**必须带 Authorization**，而通用下载器的 URL 是公开的（Release 资产）；
 * - artifact 是 zip，安装前必须解压并挑出 APK，通用下载器不处理归档；
 * - 这是"点一下就要装"的一次性动作，不该在下载列表里留一条常驻任务。
 *
 * 实现放在 `platform:apkinstall`（需要 Context 与安装守卫），消费方只依赖本接口。
 */
interface RunArtifactInstaller {
    /**
     * 下载 [zipUrl] 指向的 artifact 并安装其中的 APK。
     *
     * 实现约定：所有临时文件写在 `cacheDir/exports/` 下（FileProvider 白名单内），
     * 安装交给系统安装器，本方法只负责"拉到可以安装的那一刻"。
     */
    suspend fun install(zipUrl: String): ArtifactInstallResult
}

/** 产物安装结果。 */
sealed class ArtifactInstallResult {
    /** 已拉起系统安装器。 */
    data class Launched(
        val apkPath: String,
    ) : ArtifactInstallResult()

    /** 失败；[message] 可直接展示给用户。 */
    data class Failed(
        val code: Code,
        val message: String,
    ) : ArtifactInstallResult() {
        enum class Code {
            /** 网络失败、超时、401/403/404。 */
            DOWNLOAD_FAILED,

            /** zip 里没有 .apk（产物可能只是日志或测试报告）。 */
            NO_APK_IN_ZIP,

            /** 缺「安装未知应用」权限，需要引导用户去授权。 */
            NEED_PERMISSION,

            /** 包本身有问题（损坏、签名读不出）。 */
            INSTALL_REJECTED,
        }
    }
}
