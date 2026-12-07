/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation.di

import com.gy.githubclient.feature.discover.presentation.DiscoverViewModel
import com.gy.githubclient.feature.discover.presentation.ReadmeTranslateViewModel
import com.gy.githubclient.feature.discover.presentation.ReleaseCreateViewModel
import com.gy.githubclient.feature.discover.presentation.ReleaseListViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** 发现/商店 presentation 层 DI。 */
val discoverPresentationModule =
    module {
        viewModel { DiscoverViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        viewModel { ReleaseListViewModel(get(), get(), get(), get()) }
        // 项目介绍离线翻译（版本详情通栏按钮），与 Issue 正文翻译共用同一套 engine
        viewModel { ReadmeTranslateViewModel(get(), get()) }
        // 3.3：创建 Release
        viewModel { ReleaseCreateViewModel(get()) }
    }
