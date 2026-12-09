/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.download

/*

 * 下载请求（4.3 横向依赖清账）：discover / library / repo 等 feature 的 presentation 层
 * 都需要把文件交给下载器，因此请求模型与入队端口下沉到 core:domain，
 * 由 feature:download 提供实现，避免 presentation 互相 import。
 */
data class DownloadRequest(
    val url: String,
    val fileName: String,
    val suggestedFileName: String? = null,
    val repoOwner: String? = null,
    val repoName: String? = null,
    val releaseTag: String? = null,
    val assetId: Long = 0L,
    val totalBytes: Long = -1L,
    val useMirror: Boolean = true,
    /** GitHub 官方 sha256（小写十六进制，无算法前缀）；null 表示无官方摘要、跳过校验。 */
    val expectedSha256: String? = null,
    /**
     * 是否要求产物必须由**本 App 自己的证书**签名。
     *
     * 只对自更新包为 true：那时"签名必须等于我的指纹"是防替换的硬要求。
     * 默认 false —— 商店 / 应用库 / Discover 下载的是**别人**的 APK，
     * 用本 App 证书去比必然不匹配，会把每一个第三方 APK 都判成伪造并删除
     * （0.21.9 之前的真实缺陷）。
     */
    val requireOwnSignature: Boolean = false,
)

/** 下载入队端口：消费方只依赖此接口，实现在 feature:download。 */
interface DownloadEnqueuer {
    /** 入队一个下载请求，返回任务 id。 */
    suspend fun enqueue(request: DownloadRequest): String
}
