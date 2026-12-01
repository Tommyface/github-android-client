/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation.di

import com.gy.githubclient.feature.auth.presentation.AccountManagerViewModel
import com.gy.githubclient.feature.auth.presentation.AuthViewModel
import com.gy.githubclient.feature.auth.presentation.PermissionAuditViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** auth presentation 层 DI：ViewModel。 */
val authPresentationModule =
    module {
        viewModel {
            AuthViewModel(
                signInWithPat = get(),
                signInWithOAuth = get(),
                bindNotificationToken = get(),
                startDeviceFlow = get(),
                pollDeviceToken = get(),
                observeAuthState = get(),
                signOut = get(),
                restoreSession = get(),
                enrollTotp = get(),
                verifyTotp = get(),
                totpEnrollment = get(),
                clearTotp = get(),
            )
        }
        viewModel { PermissionAuditViewModel(auditPermissions = get()) }
        viewModel {
            AccountManagerViewModel(
                observeAccounts = get(),
                switchAccount = get(),
                removeAccount = get(),
            )
        }
    }
