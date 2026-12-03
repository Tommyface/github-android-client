/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.domain.usecase

import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.domain.network.PageResult
import com.gy.githubclient.feature.repo.domain.model.Branch
import com.gy.githubclient.feature.repo.domain.model.CheckOverview
import com.gy.githubclient.feature.repo.domain.model.Contributor
import com.gy.githubclient.feature.repo.domain.model.FileContent
import com.gy.githubclient.feature.repo.domain.model.FileEntry
import com.gy.githubclient.feature.repo.domain.model.IssueDetail
import com.gy.githubclient.feature.repo.domain.model.IssueItem
import com.gy.githubclient.feature.repo.domain.model.JobLog
import com.gy.githubclient.feature.repo.domain.model.LanguageShare
import com.gy.githubclient.feature.repo.domain.model.PullFile
import com.gy.githubclient.feature.repo.domain.model.Readme
import com.gy.githubclient.feature.repo.domain.model.RepoFilter
import com.gy.githubclient.feature.repo.domain.model.RepoTree
import com.gy.githubclient.feature.repo.domain.model.Repository
import com.gy.githubclient.feature.repo.domain.model.StarHistory
import com.gy.githubclient.feature.repo.domain.model.WorkflowJobPage
import com.gy.githubclient.feature.repo.domain.model.WorkflowRunPage
import com.gy.githubclient.feature.repo.domain.repository.RepoRepository
import kotlinx.coroutines.flow.Flow

/** 观察仓库缓存列表。 */
class ObserveRepositoriesUseCase(
    private val repository: RepoRepository,
) {
    operator fun invoke(filter: RepoFilter): Flow<List<Repository>> =
        repository.observeRepositories(filter)
}

/** 刷新仓库列表；[append] 为 true 时分页追加。 */
class RefreshRepositoriesUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        filter: RepoFilter,
        append: Boolean = false,
    ): NetworkResult<Int> = repository.refreshRepositories(filter, append)
}

/** 获取单个仓库详情。 */
class GetRepositoryUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<Repository> = repository.getRepository(owner, name)
}

/** 列出仓库分支。 */
class ListBranchesUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<List<Branch>> = repository.listBranches(owner, name)
}

/** 获取仓库 README（无 README 返回 null）。 */
class GetReadmeUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<Readme?> = repository.getReadme(owner, name)
}

/** star / unstar。 */
class SetStarredUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        starred: Boolean,
    ): NetworkResult<Unit> = repository.setStarred(owner, name, starred)
}

/** 查询是否已星标（404 视为未星标）。 */
class IsStarredUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<Boolean> = repository.isStarred(owner, name)
}

/** Fork 到当前用户账号（202 异步）。 */
class ForkRepositoryUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<Repository> = repository.fork(owner, name)
}

/** 获取星标趋势（按周累计曲线）。 */
class GetStarHistoryUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<StarHistory> = repository.getStarHistory(owner, name)
}

/** Issue / PR 只读列表。 */
class ListIssuesUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        state: String = "all",
    ): NetworkResult<PageResult<IssueItem>> = repository.listIssues(owner, name, state)
}

/** Issue / PR 详情（含评论时间线）。 */
class GetIssueDetailUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        number: Int,
    ): NetworkResult<IssueDetail> = repository.getIssueDetail(owner, name, number)
}

/** 一次运行的全部产物（M20）。 */
class ListRunArtifactsUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        runId: Long,
    ): NetworkResult<List<com.gy.githubclient.feature.repo.domain.model.RunArtifact>> =
        repository.listRunArtifacts(owner, name, runId)
}

/** PR 变更文件（v0.20.0 M19 PR diff）。 */
class ListPullFilesUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        number: Int,
    ): NetworkResult<List<PullFile>> = repository.listPullFiles(owner, name, number)
}

/** 列出仓库目录内容（v0.9.0 M17）。 */
class ListContentsUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        path: String = "",
        ref: String,
    ): NetworkResult<List<FileEntry>> = repository.listContents(owner, name, path, ref)
}

/** 读取仓库单文件文本（v0.9.0 M17）。 */
class GetFileContentUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        path: String,
        ref: String,
    ): NetworkResult<FileContent> = repository.getFileContent(owner, name, path, ref)
}

/** 获取某次提交的 CI 检查概览（v0.13.0 A2）。 */
class GetCheckOverviewUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        sha: String,
    ): NetworkResult<CheckOverview> = repository.getCheckOverview(owner, name, sha)
}

/** 获取 Actions workflow run 分页列表（v0.14.0 A3，只读）。 */
class ListWorkflowRunsUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        page: Int = 1,
        perPage: Int = 30,
    ): NetworkResult<WorkflowRunPage> = repository.listWorkflowRuns(owner, name, page, perPage)
}

/** 某 run 的 job 列表（v0.14.0 A5 日志读取前置，只读）。 */
class ListRunJobsUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        runId: Long,
        page: Int = 1,
        perPage: Int = 30,
    ): NetworkResult<WorkflowJobPage> = repository.listRunJobs(owner, name, runId, page, perPage)
}

/**
 * 某 job 的运行日志（v0.14.0 A5，只读）。
 * 内容已在数据层出口脱敏；调用方拿到的任何凭据/token 形态文本都已被打码。
 */
class GetRunJobLogUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        jobId: Long,
    ): NetworkResult<JobLog> = repository.getJobLog(owner, name, jobId)
}

/** 获取某文件的提交历史（v0.14.0 A4 降级，只读）。 */
class ListFileCommitsUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        path: String,
        ref: String,
    ): NetworkResult<List<com.gy.githubclient.feature.repo.domain.model.CommitSummary>> =
        repository.listFileCommits(owner, name, path, ref)
}

/** 递归文件树（v0.16.0 P2-a，只读）。 */
class GetTreeUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        ref: String,
    ): NetworkResult<RepoTree> = repository.getTree(owner, name, ref)
}

/** 语言构成（v0.16.0 P2-b，只读）。 */
class GetLanguagesUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<List<LanguageShare>> = repository.getLanguages(owner, name)
}

/** 贡献者列表（v0.16.0 P2-c，只读）。 */
class ListContributorsUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<List<Contributor>> = repository.listContributors(owner, name)
}

/** 仓库标签（v0.17.0 P3-a，只读）。 */
class ListLabelsUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<List<com.gy.githubclient.feature.repo.domain.model.RepoLabel>> =
        repository.listLabels(owner, name)
}

/** 里程碑（v0.17.0 P3-b，只读）。 */
class ListMilestonesUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<List<com.gy.githubclient.feature.repo.domain.model.Milestone>> =
        repository.listMilestones(owner, name)
}

/** Fork 列表（v0.17.0 P3-c，只读）。 */
class ListForksUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<PageResult<com.gy.githubclient.feature.repo.domain.model.ForkItem>> =
        repository.listForks(owner, name)
}

/** 清空缓存（登出时）。 */
class ClearRepoCacheUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke() = repository.clearCache()
}

/** Tag 列表（M21，只读）。 */
class ListTagsUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<List<com.gy.githubclient.feature.repo.domain.model.RepoTag>> =
        repository.listTags(owner, name)
}

/** Star 过的人（M21，只读）。 */
class ListStargazersUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<List<com.gy.githubclient.feature.repo.domain.model.RepoUser>> =
        repository.listStargazers(owner, name)
}

/** Watch 的人（M21，只读）。 */
class ListWatchersUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
    ): NetworkResult<List<com.gy.githubclient.feature.repo.domain.model.RepoUser>> =
        repository.listWatchers(owner, name)
}
