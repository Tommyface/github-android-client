/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.data

import com.gy.githubclient.core.domain.library.InstalledPackageProbe
import com.gy.githubclient.core.domain.library.InstalledPackageState
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.discover.data.remote.GitHubReleaseApi
import com.gy.githubclient.feature.discover.domain.model.ReleaseInfo
import com.gy.githubclient.feature.library.data.local.LibraryDao
import com.gy.githubclient.feature.library.data.local.toDomain
import com.gy.githubclient.feature.library.data.local.toEntity
import com.gy.githubclient.feature.library.domain.model.DownloadCandidate
import com.gy.githubclient.feature.library.domain.model.LibraryEntry
import com.gy.githubclient.feature.library.domain.model.RecentRelease
import com.gy.githubclient.feature.library.domain.model.TrackedApp
import com.gy.githubclient.feature.library.domain.model.isUpdateAvailable
import com.gy.githubclient.feature.library.domain.model.mergeRecentReleases
import com.gy.githubclient.feature.library.domain.model.reconcileInstalledVersion
import com.gy.githubclient.feature.library.domain.model.selectApkAsset
import com.gy.githubclient.feature.library.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** 应用库仓库实现：追踪列表落 Room，更新检查复用统一 Release API。 */
class LibraryRepositoryImpl(
    private val dao: LibraryDao,
    private val releaseApi: GitHubReleaseApi,
    /**
     * 本机安装状态探针（B2/B3）。缺省为 null 时跳过对账——
     * 单测与无 Android 环境的调用不必被迫提供实现。
     */
    private val packageProbe: InstalledPackageProbe? = null,
) : LibraryRepository {
    override fun observeTracked(): Flow<List<TrackedApp>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun addTracked(app: TrackedApp) = dao.upsert(app.toEntity())

    override suspend fun removeTracked(fullName: String) = dao.remove(fullName)

    override suspend fun checkUpdates(apps: List<TrackedApp>): List<LibraryEntry> {
        // C1：同一仓库可能被追踪多次（换 ABI 再追一次、同仓库两个包），
        // Release 只拉一次再复用。否则 N 条记录会打 N 次 /releases/latest，
        // 白烧限流配额，还可能因为两次请求之间发了新版而给出互相矛盾的结论。
        val groupCounts = apps.groupingBy { it.fullName }.eachCount()
        val cache = mutableMapOf<String, NetworkResult<ReleaseInfo>>()

        suspend fun latestFor(app: TrackedApp): NetworkResult<ReleaseInfo> {
            cache[app.fullName]?.let { return it }
            val fetched = releaseApi.latestRelease(app.owner, app.name)
            cache[app.fullName] = fetched
            return fetched
        }

        return apps.map { app -> checkOne(app, groupCounts[app.fullName] ?: 1, ::latestFor) }
    }

    override suspend fun recentReleases(
        apps: List<TrackedApp>,
        limit: Int,
        perRepo: Int,
    ): List<RecentRelease> {
        // 同一仓库只问一次：追了三套 ABI 不该拉三遍同一个仓库的历史发布。
        val repos = apps.distinctBy { it.fullName }
        val perRepoLists =
            repos.map { app ->
                when (val result = releaseApi.listReleases(app.owner, app.name, page = 1, perPage = perRepo)) {
                    is NetworkResult.Success ->
                        result.data
                            .filterNot { it.isDraft || it.isPrerelease }
                            .map {
                                RecentRelease(
                                    owner = app.owner,
                                    name = app.name,
                                    tagName = it.tagName,
                                    publishedAt = it.publishedAt,
                                    isPrerelease = it.isPrerelease,
                                    htmlUrl = it.htmlUrl,
                                )
                            }

                    is NetworkResult.Failure -> emptyList()
                }
            }
        return mergeRecentReleases(perRepoLists, limit)
    }

    private suspend fun checkOne(
        app: TrackedApp,
        groupSize: Int,
        latestFor: suspend (TrackedApp) -> NetworkResult<ReleaseInfo>,
    ): LibraryEntry {
        val state =
            if (app.packageName.isNotBlank() && packageProbe != null) {
                packageProbe.probe(app.packageName)
            } else {
                null
            }
        val current = reconcileInstalledVersion(app, state)
        if (current != app) dao.upsert(current.toEntity())

        // 已卸载的不再打网络：既省配额，也避免把「本机没有」和「有新版」混成一个状态。
        if (state is InstalledPackageState.NotInstalled) {
            return LibraryEntry(app = current, installedOnDevice = false, groupSize = groupSize)
        }

        return when (val result = latestFor(current)) {
            is NetworkResult.Success -> {
                val release = result.data
                val apk = selectApkAsset(release.assets, current.abi)
                LibraryEntry(
                    app = current,
                    latestVersion = release.tagName,
                    publishedAt = release.publishedAt,
                    hasUpdate = isUpdateAvailable(release.tagName, current.installedVersion),
                    download =
                        apk?.let {
                            DownloadCandidate(
                                assetName = it.name,
                                url = it.downloadUrl,
                                size = it.size,
                                sha256 = it.sha256,
                            )
                        },
                    installedOnDevice = true,
                    groupSize = groupSize,
                )
            }

            is NetworkResult.Failure ->
                LibraryEntry(app = current, error = describeError(result), groupSize = groupSize)
        }
    }

    /**
     * 与系统实际安装状态对账（B2/B3）：判定规则在
     * [reconcileInstalledVersion]（纯函数、可穷举测试），这里只负责
     * 「取状态 → 变了就落库」。包名未知时不做任何判断，避免误报卸载。
     */

    private fun describeError(failure: NetworkResult.Failure): String =
        when (val error = failure.error) {
            com.gy.githubclient.core.domain.network.ApiError.NotFound -> "无公开 Release"
            com.gy.githubclient.core.domain.network.ApiError.Unauthorized -> "登录已失效"
            is com.gy.githubclient.core.domain.network.ApiError.RateLimited -> "API 限流，稍后重试"
            is com.gy.githubclient.core.domain.network.ApiError.Network -> "网络错误：${error.cause}"
            is com.gy.githubclient.core.domain.network.ApiError.Http -> "请求失败（${error.code}）"
            is com.gy.githubclient.core.domain.network.ApiError.Unknown -> error.message
        }
}
