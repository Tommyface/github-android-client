/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data.di

import androidx.room.Room
import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.feature.repo.data.RepoRepositoryImpl
import com.gy.githubclient.feature.repo.data.local.RepoDao
import com.gy.githubclient.feature.repo.data.local.RepoDatabase
import com.gy.githubclient.feature.repo.data.remote.GitHubRepoApi
import com.gy.githubclient.feature.repo.data.remote.GitHubWriteApi
import com.gy.githubclient.feature.repo.domain.repository.RepoRepository
import com.gy.githubclient.feature.repo.domain.usecase.AddIssueCommentUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ClearRepoCacheUseCase
import com.gy.githubclient.feature.repo.domain.usecase.CreateIssueUseCase
import com.gy.githubclient.feature.repo.domain.usecase.CreateRepositoryUseCase
import com.gy.githubclient.feature.repo.domain.usecase.DeleteRepositoryUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ForkRepositoryUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetCheckOverviewUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetCommitDetailUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetFileContentUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetIssueDetailUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetLanguagesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetReadmeUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetRepositoryUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetRunJobLogUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetStarHistoryUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetTreeUseCase
import com.gy.githubclient.feature.repo.domain.usecase.IsStarredUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListBranchesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListCommitsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListContentsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListContributorsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListFileCommitsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListForksUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListIssuesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListLabelsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListMilestonesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListPullFilesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListRunArtifactsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListRunJobsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListStargazersUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListTagsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListWatchersUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListWorkflowRunsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.MergePullRequestUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ObserveRepositoriesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.RefreshRepositoriesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.SetIssueStateUseCase
import com.gy.githubclient.feature.repo.domain.usecase.SetStarredUseCase
import com.gy.githubclient.feature.repo.domain.usecase.UpdateRepoSettingsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.UploadFileUseCase
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/** repo data 层 DI：Room 缓存 + 远程 API + 仓库 + 用例。 */
val repoDataModule =
    module {
        single<RepoDatabase> {
            Room
                .databaseBuilder(
                    androidContext(),
                    RepoDatabase::class.java,
                    RepoDatabase.NAME,
                ).fallbackToDestructiveMigration()
                .build()
        }

        single<RepoDao> { get<RepoDatabase>().repoDao() }

        single { GitHubRepoApi(get<GitHubApiClient>()) }

        // 写操作通道（M2-05/07/08）：统一信封 + 审计
        single { GitHubWriteApi(get<GitHubApiClient>()) }

        single<RepoRepository> {
            RepoRepositoryImpl(
                dao = get<RepoDao>(),
                api = get<GitHubRepoApi>(),
                writeApi = get<GitHubWriteApi>(),
            )
        }

        factory { ObserveRepositoriesUseCase(get<RepoRepository>()) }
        factory { RefreshRepositoriesUseCase(get<RepoRepository>()) }
        factory { GetRepositoryUseCase(get<RepoRepository>()) }
        factory { GetReadmeUseCase(get<RepoRepository>()) }
        factory { GetStarHistoryUseCase(get<RepoRepository>()) }
        factory { ListIssuesUseCase(get<RepoRepository>()) }
        factory { GetIssueDetailUseCase(get<RepoRepository>()) }
        factory { ListPullFilesUseCase(get<RepoRepository>()) }
        factory { ListRunArtifactsUseCase(get<RepoRepository>()) }
        factory { ListBranchesUseCase(get<RepoRepository>()) }
        factory { ListContentsUseCase(get<RepoRepository>()) }
        factory { GetFileContentUseCase(get<RepoRepository>()) }
        factory { ListCommitsUseCase(get<RepoRepository>()) }
        factory { GetCommitDetailUseCase(get<RepoRepository>()) }
        factory { GetCheckOverviewUseCase(get<RepoRepository>()) }
        factory { ListWorkflowRunsUseCase(get<RepoRepository>()) }
        factory { ListRunJobsUseCase(get<RepoRepository>()) }
        factory { GetRunJobLogUseCase(get<RepoRepository>()) }
        factory { ListFileCommitsUseCase(get<RepoRepository>()) }
        factory { GetTreeUseCase(get<RepoRepository>()) }
        factory { GetLanguagesUseCase(get<RepoRepository>()) }
        factory { ListContributorsUseCase(get<RepoRepository>()) }
        factory { ListLabelsUseCase(get<RepoRepository>()) }
        factory { ListMilestonesUseCase(get<RepoRepository>()) }
        factory { ListForksUseCase(get<RepoRepository>()) }
        factory { ListTagsUseCase(get<RepoRepository>()) }
        factory { ListStargazersUseCase(get<RepoRepository>()) }
        factory { ListWatchersUseCase(get<RepoRepository>()) }
        factory { SetStarredUseCase(get<RepoRepository>()) }
        factory { IsStarredUseCase(get<RepoRepository>()) }
        factory { ForkRepositoryUseCase(get<RepoRepository>()) }
        factory { ClearRepoCacheUseCase(get<RepoRepository>()) }
        factory { UpdateRepoSettingsUseCase(get<RepoRepository>()) }
        factory { DeleteRepositoryUseCase(get<RepoRepository>()) }
        factory { CreateRepositoryUseCase(get<RepoRepository>()) }
        factory { UploadFileUseCase(get<RepoRepository>()) }
        // 3.1：Issue / PR 写操作（创建、评论、关闭）
        factory { CreateIssueUseCase(get<RepoRepository>()) }
        factory { AddIssueCommentUseCase(get<RepoRepository>()) }
        factory { SetIssueStateUseCase(get<RepoRepository>()) }
        factory { MergePullRequestUseCase(get<RepoRepository>()) }
    }
