/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain.usecase

import com.gy.githubclient.feature.discover.domain.model.DiscoverItem
import com.gy.githubclient.feature.discover.domain.model.FeaturedRepo
import com.gy.githubclient.feature.discover.domain.model.MirrorDownloadLink
import com.gy.githubclient.feature.discover.domain.repository.DiscoverRepository
import kotlinx.coroutines.flow.Flow

/** 拉取任意仓库的多版本 Release 列表（v0.8.0 M14）。 */
class ListReleasesUseCase(
    private val repository: DiscoverRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        page: Int = 1,
        perPage: Int = 30,
        includePrerelease: Boolean = false,
    ) = repository.listReleases(owner, name, page, perPage, includePrerelease)
}

/** 拉取任意仓库的 Git Tag 列表（v0.8.0 M14）。 */
class ListTagsUseCase(
    private val repository: DiscoverRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        perPage: Int = 30,
    ) = repository.listTags(owner, name, perPage)
}

/** 观察发现列表（数据库为单一数据源）。 */
class ObserveDiscoverUseCase(
    private val repository: DiscoverRepository,
) {
    operator fun invoke(): Flow<List<DiscoverItem>> = repository.observeItems()
}

/** 拉取精选仓库最新 Release。 */
class RefreshDiscoverUseCase(
    private val repository: DiscoverRepository,
) {
    suspend operator fun invoke() = repository.refreshReleases()
}

/** 获取精选仓库种子清单。 */
class GetFeaturedReposUseCase(
    private val repository: DiscoverRepository,
) {
    operator fun invoke(): List<FeaturedRepo> = repository.featuredRepos()
}

/** 解析 Release Asset 的镜像下载链接。 */
class ResolveDownloadLinkUseCase(
    private val repository: DiscoverRepository,
) {
    operator fun invoke(assetUrl: String): MirrorDownloadLink = repository.resolveDownloadLink(assetUrl)
}

/** 生成分享文本。 */
class BuildShareTextUseCase(
    private val repository: DiscoverRepository,
) {
    operator fun invoke(item: DiscoverItem): String = repository.buildShareText(item)
}

/** C3：记录榜单仓库当天的 star 数（供后续算增量）。 */
class RecordRankSnapshotsUseCase(
    private val repository: DiscoverRepository,
) {
    suspend operator fun invoke(
        repos: List<Pair<String, Int>>,
        today: String,
    ) = repository.recordRankSnapshots(repos, today)
}

/** C3：取近 N 天的 star 增量；数据不足的仓库不会出现在结果里。 */
class RankStarDeltasUseCase(
    private val repository: DiscoverRepository,
) {
    suspend operator fun invoke(
        fullNames: List<String>,
        today: String,
        windowDays: Int,
    ): Map<String, Int> = repository.rankStarDeltas(fullNames, today, windowDays)
}
