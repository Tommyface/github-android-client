/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.domain.model

/*
 * Actions workflow run 只读模型（v0.14.0 A3）：GET /repos/{o}/{r}/actions/runs。
 */

/** run 状态（GitHub status 原始值归一化到展示态）。 */
enum class RunStatus {
    COMPLETED,
    IN_PROGRESS,
    QUEUED,
    UNKNOWN,
    ;

    companion object {
        fun from(raw: String?): RunStatus =
            when (raw?.lowercase()) {
                "completed" -> COMPLETED
                "in_progress" -> IN_PROGRESS
                "queued", "waiting", "requested", "pending" -> QUEUED
                else -> UNKNOWN
            }
    }
}

/** 单次 workflow run 列表项（最小完备只读视图）。 */
data class WorkflowRun(
    val id: Long,
    val name: String,
    val event: String,
    val status: String,
    val conclusion: String?,
    val headBranch: String,
    val headSha: String,
    val runNumber: Int,
    val htmlUrl: String,
    val createdAt: String?,
    val updatedAt: String?,
) {
    val shortSha: String get() = headSha.take(7)

    val normalizedStatus: RunStatus get() = RunStatus.from(status)

    val normalizedConclusion: CheckConclusion get() = CheckConclusion.from(conclusion ?: status)
}

/** 分页结果：runs + 是否还有更多。 */
data class WorkflowRunPage(
    val runs: List<WorkflowRun>,
    val hasMore: Boolean,
)

/**
 * 单个 workflow job（v0.14.0 A5 日志读取）：run 的 jobs 列表项，只读。
 */
data class WorkflowJob(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String?,
    val startedAt: String?,
    val completedAt: String?,
) {
    val normalizedStatus: RunStatus get() = RunStatus.from(status)

    val normalizedConclusion: CheckConclusion get() = CheckConclusion.from(conclusion ?: status)
}

/** jobs 分页结果：jobs + 是否还有更多。 */
data class WorkflowJobPage(
    val jobs: List<WorkflowJob>,
    val hasMore: Boolean,
)

/**
 * 某个 job 的运行日志（已脱敏）：内容在网络层出口即完成脱敏，
 * 任何凭据/token 形态的文本都不会进入领域与展示层。
 */
data class JobLog(
    val jobId: Long,
    val content: String,
)

/**
 * 一次 workflow 运行的构建产物（M20）。
 *
 * [expired] 为真表示 GitHub 已按保留期清理，[archiveDownloadUrl] 会 410/404，
 * 界面上必须禁掉下载按钮并说明原因，而不是点了才报错。
 */
data class RunArtifact(
    val id: Long,
    val name: String,
    val sizeInBytes: Long,
    val expired: Boolean,
    val archiveDownloadUrl: String,
) {
    /** 人类可读体积（1 位小数，MB 起步）。 */
    val readableSize: String
        get() {
            val mb = sizeInBytes / 1024.0 / 1024.0
            return if (mb >= 1.0) "%.1f MB".format(mb) else "${sizeInBytes / 1024} KB"
        }
}
