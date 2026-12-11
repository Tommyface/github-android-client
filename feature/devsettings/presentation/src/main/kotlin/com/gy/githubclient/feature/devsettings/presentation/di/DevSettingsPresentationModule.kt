/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.presentation.di

import com.gy.githubclient.feature.devsettings.presentation.DevSettingsViewModel
import com.gy.githubclient.feature.devsettings.presentation.ManifestFlowViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** devsettings presentation 层 DI：ViewModel。 */
val devSettingsPresentationModule =
    module {
        viewModel {
            DevSettingsViewModel(
                listSshKeys = get(),
                deleteSshKey = get(),
                addSshKeyUseCase = get(),
                listGpgKeys = get(),
                deleteGpgKey = get(),
                addGpgKeyUseCase = get(),
                listInstallations = get(),
            )
        }
        viewModel {
            ManifestFlowViewModel(
                prepareFlow = get(),
                awaitCallback = get(),
                exchangeCode = get(),
                releaseCallback = get(),
                listCreatedApps = get(),
                deleteCreatedApp = get(),
            )
        }
    }
