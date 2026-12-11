/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.data.di

import com.gy.githubclient.feature.devsettings.data.DevSettingsRepositoryImpl
import com.gy.githubclient.feature.devsettings.data.remote.DevSettingsApi
import com.gy.githubclient.feature.devsettings.domain.repository.DevSettingsRepository
import com.gy.githubclient.feature.devsettings.domain.usecase.AddGpgKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.AddSshKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.DeleteGpgKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.DeleteSshKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListGpgKeysUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListInstallationReposUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListInstallationsUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListSshKeysUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.RemoveInstallationRepoUseCase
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
    }
