/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.domain.model

/** 仓库列表归属维度，对应 GET /user/repos 的 type 参数。 */
enum class RepoType {
    ALL,
    OWNER,
    PUBLIC,
    PRIVATE,
    MEMBER,
}

/** 排序字段，对应 GET /user/repos 的 sort 参数。 */
enum class RepoSort {
    CREATED,
    UPDATED,
    PUSHED,
    NAME,
}

/** 排序方向。 */
enum class SortDirection {
    ASC,
    DESC,
}

/**
 * 仓库基础模型（Repository / RepoOwner / RepoVisibility / LicenseInfo / RepoPermission）
 * 已下沉到 core:domain（4.3 横向依赖清账），此处保留 typealias 以免存量引用漂移。
 */
typealias RepoVisibility = com.gy.githubclient.core.domain.model.repo.RepoVisibility
typealias RepoOwner = com.gy.githubclient.core.domain.model.repo.RepoOwner
typealias RepoPermission = com.gy.githubclient.core.domain.model.repo.RepoPermission
typealias LicenseInfo = com.gy.githubclient.core.domain.model.repo.LicenseInfo
typealias Repository = com.gy.githubclient.core.domain.model.repo.Repository

/** 分支最小信息。 */
data class Branch(
    val name: String,
    val sha: String,
    val isProtected: Boolean,
)

/** 仓库 README（v0.6.0 M6）：原始 Markdown 文本，渲染由 presentation 层负责。 */
data class Readme(
    /** 文件名（README.md / README_zh-CN.md 等）。 */
    val fileName: String,
    /** 已解码的 Markdown 原文。 */
    val content: String,
)

/**
 * 文件树条目（v0.9.0 M17）：来自 GET /contents/{path} 的目录列表项。
 * [type] = "file" | "dir" | "symlink" | "submodule"。
 */
data class FileEntry(
    val name: String,
    val path: String,
    val type: String,
    val size: Long = 0,
    val sha: String = "",
    val downloadUrl: String? = null,
) {
    val isDirectory: Boolean get() = type == "dir"
}

/** 文件内容（v0.9.0 M17）：base64 已解码为文本；过大或二进制时 [content] 为空并给出原因。 */
data class FileContent(
    val path: String,
    val name: String,
    val content: String,
    val size: Long,
    /** true 表示无内嵌文本（>1MB 或非 UTF-8），UI 应引导到浏览器/download_url。 */
    val isTextUnavailable: Boolean = false,
    val downloadUrl: String? = null,
)

/** Issue / PR 只读列表项。PR 与 Issue 共用端点，以 isPullRequest 区分。 */
data class IssueItem(
    val number: Int,
    val title: String,
    val state: String,
    val isPullRequest: Boolean,
    val author: String,
    val commentCount: Int,
    val createdAt: String?,
    val htmlUrl: String,
)

/** Issue 评论时间线条目。 */
data class IssueComment(
    val author: String,
    val body: String,
    val createdAt: String?,
)

/** Issue / PR 详情（正文 + 评论时间线）。 */
data class IssueDetail(
    val number: Int,
    val title: String,
    val state: String,
    val isPullRequest: Boolean,
    val author: String,
    val body: String?,
    val htmlUrl: String,
    val comments: List<IssueComment>,
)

/**
 * PR 变更文件（`GET /repos/{o}/{r}/pulls/{n}/files` 单条）。
 *
 * [patch] 为空有两种含义，必须区分：二进制文件（图片、APK）GitHub 不返回 patch，
 * 或者是纯改名 / 只改文件权限（diff 为空）。界面统一显示"无可显示的文本差异"，
 * 不要当成加载失败。
 */
data class PullFile(
    val filename: String,
    val status: String,
    val additions: Int,
    val deletions: Int,
    val patch: String?,
) {
    /** 是否二进制 / 无文本差异。 */
    val hasTextDiff: Boolean get() = !patch.isNullOrBlank()
}

/** 星标历史单周原始增量（对应 stargazers/history 的一个条目）。 */
data class StarWeekEntry(
    /** 该周起始的 Unix 秒时间戳。 */
    val weekStartEpoch: Long,
    /** 该周新增星标数（GitHub 返回的是周增量，非累计）。 */
    val weeklyStars: Int,
    /** 周日开始的每日增量。 */
    val dailyStars: List<Int> = emptyList(),
)

/** 星标趋势曲线上的一个点：累计到该周的星标总数。 */
data class StarHistoryPoint(
    val weekStartEpoch: Long,
    val weeklyStars: Int,
    val cumulativeStars: Int,
)

/** 星标趋势：points 按时间升序（旧→新）。 */
data class StarHistory(
    val points: List<StarHistoryPoint>,
) {
    /** 曲线末端累计值（即区间内当前总星标数）。 */
    val currentTotal: Int get() = points.lastOrNull()?.cumulativeStars ?: 0

    /** 单周最大增量，供图表纵轴参考。 */
    val peakWeekly: Int get() = points.maxOfOrNull { it.weeklyStars } ?: 0

    companion object {
        /**
         * GitHub stargazers/history 以「最新周在前」返回，且 total 为周增量。
         * 这里反转为时间升序后逐周累加，得到可绘制的累计曲线。
         * 负增量（异常数据）按 0 处理，避免累计值倒退。
         */
        fun fromWeekly(entries: List<StarWeekEntry>): StarHistory {
            var running = 0
            val points =
                entries.asReversed().map { entry ->
                    running += entry.weeklyStars.coerceAtLeast(0)
                    StarHistoryPoint(
                        weekStartEpoch = entry.weekStartEpoch,
                        weeklyStars = entry.weeklyStars,
                        cumulativeStars = running,
                    )
                }
            return StarHistory(points)
        }
    }
}

/** 仓库列表查询条件。 [page] 从 1 开始。 */
@Suppress("LongParameterList")
data class RepoFilter(
    val type: RepoType = RepoType.OWNER,
    val sort: RepoSort = RepoSort.UPDATED,
    val direction: SortDirection = SortDirection.DESC,
    val page: Int = 1,
    val perPage: Int = DEFAULT_PER_PAGE,
) {
    /** 返回下一页条件，供分页加载使用。 */
    fun nextPage(): RepoFilter = copy(page = page + 1)

    companion object {
        const val DEFAULT_PER_PAGE = 30
    }
}
