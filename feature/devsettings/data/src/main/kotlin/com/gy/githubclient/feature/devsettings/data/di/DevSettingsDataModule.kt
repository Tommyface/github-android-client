/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.data.di

import com.gy.githubclient.feature.devsettings.data.DevSettingsRepositoryImpl
import com.gy.githubclient.feature.devsettings.data.manifest.AppCredentialVault
import com.gy.githubclient.feature.devsettings.data.manifest.LoopbackCallbackServer
import com.gy.githubclient.feature.devsettings.data.manifest.ManifestConversionsApi
import com.gy.githubclient.feature.devsettings.data.manifest.ManifestFlowRepositoryImpl
import com.gy.githubclient.feature.devsettings.data.remote.DevSettingsApi
import com.gy.githubclient.feature.devsettings.domain.repository.DevSettingsRepository
import com.gy.githubclient.feature.devsettings.domain.repository.ManifestFlowRepository
import com.gy.githubclient.feature.devsettings.domain.usecase.AddGpgKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.AddInstallationRepoUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.AddSshKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.AwaitManifestCallbackUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.DeleteCreatedAppUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.DeleteGpgKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.DeleteSshKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ExchangeManifestCodeUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListCreatedAppsUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListGpgKeysUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListInstallationReposUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListInstallationsUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListSshKeysUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListUserReposUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.PrepareManifestFlowUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ReleaseManifestCallbackUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.RemoveInstallationRepoUseCase
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val devSettingsDataModule =
    module {
        single { DevSettingsApi(get()) }
        single<DevSettingsRepository> { DevSettingsRepositoryImpl(get()) }
        factory { ListSshKeysUseCase(get()) }
        factory { AddSshKeyUseCase(get()) }
        factory { DeleteSshKeyUseCase(get()) }
        factory { ListGpgKeysUseCase(get()) }
        factory { AddGpgKeyUseCase(get()) }
        factory { DeleteGpgKeyUseCase(get()) }
        factory { ListInstallationsUseCase(get()) }
        factory { ListInstallationReposUseCase(get()) }
        factory { RemoveInstallationRepoUseCase(get()) }
        factory { AddInstallationRepoUseCase(get()) }
        factory { ListUserReposUseCase(get()) }

        // Manifest Flow：回环 server 必须是单例（端口与 socket 状态跨调用共享），
        // 凭据保险库同理，否则每次取出的都是不同实例。
        single { LoopbackCallbackServer() }
        single { ManifestConversionsApi() }
        single { AppCredentialVault(androidContext()) }
        single<ManifestFlowRepository> { ManifestFlowRepositoryImpl(get(), get(), get()) }
        factory { PrepareManifestFlowUseCase(get()) }
        factory { AwaitManifestCallbackUseCase(get()) }
        factory { ExchangeManifestCodeUseCase(get()) }
        factory { ReleaseManifestCallbackUseCase(get()) }
        factory { ListCreatedAppsUseCase(get()) }
        factory { DeleteCreatedAppUseCase(get()) }
    }
