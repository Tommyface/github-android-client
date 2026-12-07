/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.data

import com.gy.githubclient.core.data.mirror.BundledMirrors
import com.gy.githubclient.core.data.network.MirrorRewriter
import com.gy.githubclient.core.domain.model.mirror.TrafficKind
import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.discover.data.catalog.BundledFeatured
import com.gy.githubclient.feature.discover.data.local.DiscoverDao
import com.gy.githubclient.feature.discover.data.local.toDomain
import com.gy.githubclient.feature.discover.data.local.toEntity
import com.gy.githubclient.feature.discover.data.remote.GitHubReleaseApi
import com.gy.githubclient.feature.discover.domain.model.CreateReleaseParams
import com.gy.githubclient.feature.discover.domain.model.CreatedRelease
import com.gy.githubclient.feature.discover.domain.model.DiscoverItem
import com.gy.githubclient.feature.discover.domain.model.FeaturedRepo
import com.gy.githubclient.feature.discover.domain.model.MirrorDownloadLink
import com.gy.githubclient.feature.discover.domain.model.ReleaseAttachment
import com.gy.githubclient.feature.discover.domain.model.ReleaseInfo
import com.gy.githubclient.feature.discover.domain.model.TagInfo
import com.gy.githubclient.feature.discover.domain.model.UploadedAsset
import com.gy.githubclient.feature.discover.domain.repository.DiscoverRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock

/**
 * 发现仓储实现：
 * - 种子清单（BundledFeatured）为发现源；
 * - 刷新时并发拉取每个仓库最新 Release，单个失败保留种子卡片（latestRelease=null）；
 * - 结果落 Room（单一数据源），UI 通过 observeItems 观察；
 * - 镜像解析复用 core 的 MirrorRewriter + BundledMirrors（默认选第一个可用社区镜像）。
 */
@Suppress("TooGenericExceptionCaught")
class DiscoverRepositoryImpl(
    private val dao: DiscoverDao,
    private val api: GitHubReleaseApi,
) : DiscoverRepository {
    override fun featuredRepos(): List<FeaturedRepo> = BundledFeatured.ALL

    override fun observeItems(): Flow<List<DiscoverItem>> =
        dao.observeAll().map { list ->
            // 老版本升级后 Room 里可能残留已下线的清单条目（例如改名前后的 owner），
            // 读取时按当前种子清单过滤，避免用户不刷新就一直看到 404 的卡片。
            val allowed = BundledFeatured.ALL.map { it.fullName }.toSet()
            list.filter { it.key in allowed }.map { it.toDomain() }
        }

    override suspend fun refreshReleases(): NetworkResult<Int> =
        withContext(Dispatchers.IO) {
            val seeds = BundledFeatured.ALL
            // 清单可能被改过（仓库改名/下线）；先删掉不再属于清单的旧记录，
            // 否则 Room 里的孤儿条目会一直出现在发现页，点进去就是 404 空态。
            dao.deleteNotIn(seeds.map { it.fullName })
            // 先用种子建立/补齐底稿，保证即使全部 Release 拉取失败也有内容展示。
            val now = Clock.System.now().toString()
            val baseItems =
                seeds.map { seed ->
                    DiscoverItem(featured = seed, latestRelease = null, fetchedAt = null)
                }
            dao.upsertAll(baseItems.map { it.toEntity() })

            // 并发拉取，有限并发度（4）避免触发 GitHub 限流；单仓库失败不影响整体。
            val updated =
                coroutineScope {
                    seeds
                        .chunked(CONCURRENCY)
                        .flatMap { chunk ->
                            chunk
                                .map { seed ->
                                    async {
                                        val release =
                                            when (val result = api.latestRelease(seed.owner, seed.name)) {
                                                is NetworkResult.Success -> result.data
                                                is NetworkResult.Failure -> null
                                            }
                                        DiscoverItem(featured = seed, latestRelease = release, fetchedAt = now)
                                    }
                                }.awaitAll()
                        }
                }
            dao.upsertAll(updated.map { it.toEntity() })

            val successCount = updated.count { it.latestRelease != null }
            if (successCount == 0 && seeds.isNotEmpty()) {
                // 全部失败：若确为限流则透传错误，否则以空成功返回（本地种子已落库）。
                NetworkResult.Failure(ApiError.Network("全部精选仓库的 Release 拉取失败"))
            } else {
                NetworkResult.Success(successCount)
            }
        }

    override suspend fun listReleases(
        owner: String,
        name: String,
        page: Int,
        perPage: Int,
        includePrerelease: Boolean,
    ): NetworkResult<List<ReleaseInfo>> =
        when (val result = api.listReleases(owner, name, page, perPage)) {
            is NetworkResult.Success -> {
                val visible =
                    result.data.filter { release ->
                        !release.isDraft && (includePrerelease || !release.isPrerelease)
                    }
                NetworkResult.Success(visible)
            }

            is NetworkResult.Failure -> result
        }

    override suspend fun listTags(
        owner: String,
        name: String,
        perPage: Int,
    ): NetworkResult<List<TagInfo>> = api.listTags(owner, name, perPage)

    /** 创建 Release（不可幂等，3.3）。 */
    override suspend fun createRelease(
        owner: String,
        name: String,
        params: CreateReleaseParams,
    ): MutationResult<CreatedRelease> =
        api.createRelease(owner, name, params.tag, params.title, params.body, params.prerelease)

    /** 上传 Release 附件（B4，不可幂等）。 */
    override suspend fun uploadReleaseAsset(
        owner: String,
        name: String,
        releaseId: Long,
        attachment: ReleaseAttachment,
    ): MutationResult<UploadedAsset> =
        api.uploadReleaseAsset(owner, name, releaseId, attachment)

    override suspend fun recordRankSnapshots(
        repos: List<Pair<String, Int>>,
        today: String,
    ) {
        if (repos.isEmpty()) return
        dao.upsertSnapshots(
            repos.map { (fullName, stars) ->
                com.gy.githubclient.feature.discover.data.local.RankSnapshotEntity(
                    fullName = fullName,
                    snapshotDate = today,
                    stars = stars,
                )
            },
        )
    }

    override suspend fun rankStarDeltas(
        fullNames: List<String>,
        today: String,
        windowDays: Int,
    ): Map<String, Int> {
        if (fullNames.isEmpty()) return emptyMap()
        val rows = dao.snapshotsFor(fullNames)
        return rows
            .groupBy { it.fullName }
            .mapNotNull { (fullName, history) ->
                com.gy.githubclient.feature.discover.domain.model.StarDelta
                    .compute(history.map { it.snapshotDate to it.stars }, today, windowDays)
                    ?.let { fullName to it }
            }.toMap()
    }

    override fun resolveDownloadLink(assetUrl: String): MirrorDownloadLink {
        if (!MirrorRewriter.shouldRewrite(assetUrl)) {
            return MirrorDownloadLink(assetUrl, null, null, false)
        }
        val kind = MirrorRewriter.classify(assetUrl) ?: TrafficKind.RELEASE_ASSET
        val mirror =
            BundledMirrors.ALL.firstOrNull {
                it.urlTemplate != null && kind in it.trafficKinds
            }
        val template = mirror?.urlTemplate
        val accelerated = template?.let { MirrorRewriter.applyTemplate(it, assetUrl) }
        return MirrorDownloadLink(
            originalUrl = assetUrl,
            acceleratedUrl = accelerated,
            mirrorName = if (accelerated != null) mirror?.name else null,
            isAccelerated = accelerated != null,
        )
    }

    override fun buildShareText(item: DiscoverItem): String {
        val release = item.latestRelease
        // 分享给别人的必须是网页地址：既有的 githubclient:// 深链在对方未装本应用时是死链，
        // 也容易被识别成"不是 GitHub 链接"。
        val repoUrl = "https://github.com/${item.featured.owner}/${item.featured.name}"
        val header = "${item.featured.fullName} — ${item.featured.tagline}"
        val releaseLine = release?.let { "\n最新版本：${it.tagName}" } ?: ""
        val assetLine =
            release?.assets?.firstOrNull()?.let { "\n直接下载：${it.downloadUrl}" } ?: ""
        return "$header\n$repoUrl$releaseLine$assetLine"
    }

    private companion object {
        const val CONCURRENCY = 4
    }
}
