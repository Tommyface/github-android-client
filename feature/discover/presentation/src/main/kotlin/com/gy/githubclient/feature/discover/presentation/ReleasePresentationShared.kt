/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation

import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.feature.discover.domain.model.MirrorDownloadLink
import com.gy.githubclient.feature.discover.domain.model.ReleaseAsset
import com.gy.githubclient.feature.download.domain.model.DownloadRequest

/**
 * 把 Release 资产构造为下载请求（v0.8.0 M14）。
 * 发现页与多版本列表页共用同一构造逻辑，保证镜像 / 摘要 / 溯源字段一致。
 */
internal fun buildAssetDownloadRequest(
    asset: ReleaseAsset,
    owner: String,
    name: String,
    tag: String,
    link: MirrorDownloadLink,
): DownloadRequest =
    DownloadRequest(
        url = asset.downloadUrl,
        fileName = asset.name.ifBlank { "download.bin" },
        suggestedFileName = asset.name.ifBlank { null },
        repoOwner = owner,
        repoName = name,
        releaseTag = tag,
        assetId = asset.id,
        totalBytes = asset.size,
        useMirror = link.isAccelerated,
        expectedSha256 = asset.sha256,
    )

/**
 * 网络错误 → 语义化分类（发现页与多版本列表页共用）。
 * 与 [DiscoverError] 同一约定：ViewModel 只说"发生了什么"，文案由界面 strings.xml 映射。
 */
internal fun discoverError(error: ApiError): DiscoverError =
    when (error) {
        ApiError.Unauthorized -> DiscoverError.Unauthorized
        is ApiError.RateLimited -> DiscoverError.RateLimited
        ApiError.NotFound -> DiscoverError.NotFound
        is ApiError.Network -> DiscoverError.Network(error.cause)
        is ApiError.Http -> DiscoverError.Http(error.code)
        is ApiError.Unknown -> DiscoverError.Unknown
    }
