/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.di

import com.gy.githubclient.core.audit.di.auditModule
import com.gy.githubclient.core.data.di.coreNetworkModule
import com.gy.githubclient.core.data.di.translateModule
import com.gy.githubclient.core.domain.download.RunArtifactInstaller
import com.gy.githubclient.core.domain.translate.TranslationPreferences
import com.gy.githubclient.core.domain.update.UpdateCoordinator
import com.gy.githubclient.feature.auth.data.di.authDataModule
import com.gy.githubclient.feature.auth.domain.repository.AuthRepository
import com.gy.githubclient.feature.auth.presentation.di.authPresentationModule
import com.gy.githubclient.feature.discover.data.di.discoverDataModule
import com.gy.githubclient.feature.devsettings.data.di.devSettingsDataModule
import com.gy.githubclient.feature.devsettings.presentation.di.devSettingsPresentationModule
import com.gy.githubclient.feature.discover.presentation.di.discoverPresentationModule
import com.gy.githubclient.feature.download.data.di.downloadDataModule
import com.gy.githubclient.feature.download.presentation.di.downloadPresentationModule
import com.gy.githubclient.feature.library.data.di.libraryDataModule
import com.gy.githubclient.feature.library.presentation.di.libraryPresentationModule
import com.gy.githubclient.feature.profile.data.di.profileDataModule
import com.gy.githubclient.feature.profile.presentation.di.profilePresentationModule
import com.gy.githubclient.feature.repo.data.di.repoDataModule
import com.gy.githubclient.feature.repo.presentation.di.repoPresentationModule
import com.gy.githubclient.feature.search.data.di.searchDataModule
import com.gy.githubclient.feature.search.presentation.di.searchPresentationModule
import com.gy.githubclient.feature.starred.data.di.starredDataModule
import com.gy.githubclient.feature.starred.presentation.di.starredPresentationModule
import com.gy.githubclient.platform.apkinstall.RunArtifactInstallerImpl
import com.gy.githubclient.settings.AppCacheManager
import com.gy.githubclient.settings.AppSettingsStore
import com.gy.githubclient.settings.AppTranslationPreferences
import com.gy.githubclient.settings.SettingsViewModel
import com.gy.githubclient.update.UpdateCandidateSourceImpl
import com.gy.githubclient.update.UpdateCheckViewModel
import com.gy.githubclient.update.UpdateSkipLedgerImpl
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** core 层共享依赖：目前只承载应用级 ViewModel。 */
val coreModule =
    module {
        viewModel {
            UpdateCheckViewModel(
                appContext = androidContext(),
                downloadManager = get(),
                coordinator =
                    UpdateCoordinator(
                        source = UpdateCandidateSourceImpl(),
                        ledger = UpdateSkipLedgerImpl(androidContext()),
                    ),
            )
        }
    }

/** 应用级 DI 汇总：聚合 core 与各 feature 模块。 */
val appModules =
    listOf(
        coreModule,
        // 写操作审计（core:audit）：所有写操作落库，可导出「操作审计报告」
        auditModule,
        // 外观设置（主题模式 / 代码字号）：单例，供 MainActivity 与设置页共享
        module { single { AppSettingsStore(androidContext()) } },
        // 设置页的系统状态（M22）：缓存占用与清理、API 配额
        module {
            single { AppCacheManager(androidContext()) }
            viewModel { SettingsViewModel(get(), get()) }
        },
        // CI 产物安装（M20）：下载 artifact zip → 解出 APK → 拉起系统安装器。
        // token 每次现取（不缓存），退出登录后立即失效。
        module {
            single<RunArtifactInstaller> {
                RunArtifactInstallerImpl(
                    context = androidContext(),
                    tokenProvider = { get<AuthRepository>().getPrimaryToken() },
                )
            }
        },
        // 离线翻译目标语言偏好：桥接 AppSettingsStore 与 core:domain 接口
        module { single<TranslationPreferences> { AppTranslationPreferences(get()) } },
        // 离线翻译引擎（ML Kit on-device，core:data）
        translateModule,
        coreNetworkModule,
        authDataModule,
        authPresentationModule,
        repoDataModule,
        repoPresentationModule,
        searchDataModule,
        searchPresentationModule,
        discoverDataModule,
        discoverPresentationModule,
        downloadDataModule,
        downloadPresentationModule,
        devSettingsDataModule,
        devSettingsPresentationModule,
        profileDataModule,
        profilePresentationModule,
        starredDataModule,
        starredPresentationModule,
        libraryDataModule,
        libraryPresentationModule,
    )
