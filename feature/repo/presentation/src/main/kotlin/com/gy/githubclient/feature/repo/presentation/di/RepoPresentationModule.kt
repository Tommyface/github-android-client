/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation.di

import com.gy.githubclient.feature.repo.domain.usecase.MergePullRequestUseCase
import com.gy.githubclient.feature.repo.presentation.ActionsViewModel
import com.gy.githubclient.feature.repo.presentation.CommitViewModel
import com.gy.githubclient.feature.repo.presentation.CreateRepositoryViewModel
import com.gy.githubclient.feature.repo.presentation.FileBrowserViewModel
import com.gy.githubclient.feature.repo.presentation.IssueTranslateViewModel
import com.gy.githubclient.feature.repo.presentation.IssueWriteViewModel
import com.gy.githubclient.feature.repo.presentation.RepoCommunityViewModel
import com.gy.githubclient.feature.repo.presentation.RepoSettingsViewModel
import com.gy.githubclient.feature.repo.presentation.RepoViewModel
import com.gy.githubclient.feature.repo.presentation.RunLogViewModel
import com.gy.githubclient.feature.repo.presentation.UploadFileViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** repo presentation 层 DI：ViewModel。 */
val repoPresentationModule =
    module {
        viewModel {
            RepoViewModel(
                observeRepositories = get(),
                refreshRepositories = get(),
                setStarred = get(),
                forkRepository = get(),
                getRepository = get(),
                listBranches = get(),
                getReadme = get(),
                getStarHistory = get(),
                listIssues = get(),
                getIssueDetail = get(),
                listPullFiles = get(),
                getCheckOverview = get(),
                getLanguages = get(),
                listContributors = get(),
                listLabels = get(),
                listMilestones = get(),
                listForks = get(),
                enqueueDownload = get(),
            )
        }
        viewModel { FileBrowserViewModel(get(), get(), get(), get()) }
        viewModel { CommitViewModel(get(), get()) }
        viewModel { ActionsViewModel(get(), get(), get()) }
        viewModel { RunLogViewModel(get(), get()) }
        // M21：仓库社区页（标签 / Star 者 / Watch 者）
        viewModel { RepoCommunityViewModel(get(), get(), get()) }
        // P-205：仓库写操作界面（设置 / 删除 / 创建 / 上传）
        viewModel { RepoSettingsViewModel(get(), get(), get()) }
        viewModel { CreateRepositoryViewModel(get()) }
        viewModel { UploadFileViewModel(get()) }
        // 3.1：Issue / PR 写操作界面；3.2：PR 合并
        viewModel { IssueWriteViewModel(get(), get(), get(), get<MergePullRequestUseCase>()) }
        // 正文离线翻译（ML Kit on-device）：语义状态由界面映射文案
        viewModel { IssueTranslateViewModel(get(), get()) }
    }
