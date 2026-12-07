/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain.repository

import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.discover.domain.model.CreateReleaseParams
import com.gy.githubclient.feature.discover.domain.model.CreatedRelease
import com.gy.githubclient.feature.discover.domain.model.DiscoverItem
import com.gy.githubclient.feature.discover.domain.model.FeaturedRepo
import com.gy.githubclient.feature.discover.domain.model.MirrorDownloadLink
import com.gy.githubclient.feature.discover.domain.model.ReleaseAttachment
import com.gy.githubclient.feature.discover.domain.model.ReleaseInfo
import com.gy.githubclient.feature.discover.domain.model.TagInfo
import com.gy.githubclient.feature.discover.domain.model.UploadedAsset
import kotlinx.coroutines.flow.Flow

/**
 * 商店发现仓储契约。
 * 数据源 = 本地精选仓库种子 + GitHub Releases REST（拉取每个仓库最新发布）。
 * 镜像/分享能力通过 core 层的实现注入，本契约只暴露解析后的领域结果。
 */
interface DiscoverRepository {
    /** 精选仓库种子清单（产品配置）。 */
    fun featuredRepos(): List<FeaturedRepo>

    /** 观察发现列表（缓存 + 最新 Release 聚合结果）。 */
    fun observeItems(): Flow<List<DiscoverItem>>

    /**
     * 刷新全部精选仓库的最新 Release。
     * @return 成功更新的仓库数量。
     */
    suspend fun refreshReleases(): NetworkResult<Int>

    /**
     * 拉取任意仓库的多版本 Release 列表（v0.8.0 M14）。
     * @param includePrerelease 是否包含预发布；draft 永远过滤（未发布资产不可下载）。
     */
    suspend fun listReleases(
        owner: String,
        name: String,
        page: Int = 1,
        perPage: Int = 30,
        includePrerelease: Boolean = false,
    ): NetworkResult<List<ReleaseInfo>>

    /** 拉取任意仓库的 Git Tag 列表（v0.8.0 M14）。 */
    suspend fun listTags(
        owner: String,
        name: String,
        perPage: Int = 30,
    ): NetworkResult<List<TagInfo>>

    /** 创建 Release（不可幂等，3.3）。 */
    suspend fun createRelease(
        owner: String,
        name: String,
        params: CreateReleaseParams,
    ): MutationResult<CreatedRelease>

    /**
     * 给已创建的 Release 上传一个附件（B4）。POST /releases/{id}/assets。
     *
     * 不可幂等：同名资产重复上传会被 422 拒绝，失败不自动重试。
     */
    suspend fun uploadReleaseAsset(
        owner: String,
        name: String,
        releaseId: Long,
        attachment: ReleaseAttachment,
    ): MutationResult<UploadedAsset>

    /**
     * C3：记录一批仓库当天的 star 数（同仓库同日覆盖）。
     *
     * 打开榜单一侧顺手写，不做后台定时任务——自用场景没必要为"每天准点采"
     * 常驻一个 WorkManager。
     */
    suspend fun recordRankSnapshots(
        repos: List<Pair<String, Int>>,
        today: String,
    )

    /** C3：取这些仓库近 [windowDays] 天的 star 增量；数据不足的仓库不出现在结果里。 */
    suspend fun rankStarDeltas(
        fullNames: List<String>,
        today: String,
        windowDays: Int,
    ): Map<String, Int>

    /** 把 Release Asset 直连地址解析为镜像加速链接。 */
    fun resolveDownloadLink(assetUrl: String): MirrorDownloadLink

    /** 生成仓库/Release 的分享文本（含 deep link）。 */
    fun buildShareText(item: DiscoverItem): String
}
