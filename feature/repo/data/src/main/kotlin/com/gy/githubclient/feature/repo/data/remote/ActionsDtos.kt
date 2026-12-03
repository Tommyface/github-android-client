/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data.remote

import com.gy.githubclient.feature.repo.domain.model.WorkflowJob
import com.gy.githubclient.feature.repo.domain.model.WorkflowJobPage
import com.gy.githubclient.feature.repo.domain.model.WorkflowRun
import com.gy.githubclient.feature.repo.domain.model.WorkflowRunPage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** GET /repos/{o}/{r}/actions/runs 响应包装。 */
@Serializable
data class WorkflowRunsResponseDto(
    @SerialName("total_count") val totalCount: Int = 0,
    @SerialName("workflow_runs") val workflowRuns: List<WorkflowRunDto> = emptyList(),
)

@Serializable
data class WorkflowRunDto(
    val id: Long = 0L,
    val name: String = "",
    val event: String = "",
    val status: String = "",
    val conclusion: String? = null,
    @SerialName("head_branch") val headBranch: String = "",
    @SerialName("head_sha") val headSha: String = "",
    @SerialName("run_number") val runNumber: Int = 0,
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    fun toDomain() =
        WorkflowRun(
            id = id,
            name = name,
            event = event,
            status = status,
            conclusion = conclusion,
            headBranch = headBranch,
            headSha = headSha,
            runNumber = runNumber,
            htmlUrl = htmlUrl,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )
}

/** 转换为分页结果：本页条数 < perPage 视为无更多（total_count 仅作参考，GitHub 列表稳定）。 */
fun WorkflowRunsResponseDto.toPage(perPage: Int): WorkflowRunPage =
    WorkflowRunPage(
        runs = workflowRuns.map { it.toDomain() },
        hasMore = workflowRuns.size >= perPage,
    )

/** GET /repos/{o}/{r}/actions/runs/{run_id}/jobs 响应包装（v0.14.0 A5）。 */
@Serializable
data class WorkflowJobsResponseDto(
    @SerialName("total_count") val totalCount: Int = 0,
    val jobs: List<WorkflowJobDto> = emptyList(),
)

@Serializable
data class WorkflowJobDto(
    val id: Long = 0L,
    val name: String = "",
    val status: String = "",
    val conclusion: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
) {
    fun toDomain() =
        WorkflowJob(
            id = id,
            name = name,
            status = status,
            conclusion = conclusion,
            startedAt = startedAt,
            completedAt = completedAt,
        )
}

/** 转换为 jobs 分页结果：本页条数 < perPage 视为无更多。 */
fun WorkflowJobsResponseDto.toJobPage(perPage: Int): WorkflowJobPage =
    WorkflowJobPage(
        jobs = jobs.map { it.toDomain() },
        hasMore = jobs.size >= perPage,
    )

/** GET /repos/{o}/{r}/actions/runs/{run_id}/artifacts 响应包装（M20）。 */
@Serializable
data class RunArtifactsResponseDto(
    @SerialName("total_count") val totalCount: Int = 0,
    val artifacts: List<RunArtifactDto> = emptyList(),
)

@Serializable
data class RunArtifactDto(
    val id: Long = 0L,
    val name: String = "",
    @SerialName("size_in_bytes") val sizeInBytes: Long = 0L,
    val expired: Boolean = false,
    @SerialName("archive_download_url") val archiveDownloadUrl: String = "",
) {
    fun toDomain() =
        com.gy.githubclient.feature.repo.domain.model.RunArtifact(
            id = id,
            name = name,
            sizeInBytes = sizeInBytes,
            expired = expired,
            archiveDownloadUrl = archiveDownloadUrl,
        )
}
