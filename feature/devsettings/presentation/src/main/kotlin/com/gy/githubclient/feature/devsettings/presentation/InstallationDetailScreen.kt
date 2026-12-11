/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostPageBackground
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.devsettings.domain.model.InstalledRepo
import com.gy.githubclient.feature.devsettings.domain.usecase.ListInstallationReposUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.RemoveInstallationRepoUseCase
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * 单个 GitHub App 安装的详情：它被授予的仓库，以及逐个收回。
 *
 * 只做仓库级授权管理，不做「创建 App」——创建走 manifest flow，
 * 要求浏览器对 GitHub 发一个 form POST，纯客户端没有可靠路径。
 */
@Composable
fun InstallationDetailScreen(
    installationId: Long,
    appSlug: String,
    onBack: () -> Unit,
    listRepos: ListInstallationReposUseCase = koinInject(),
    removeRepo: RemoveInstallationRepoUseCase = koinInject(),
) {
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var repos by remember { mutableStateOf<List<InstalledRepo>>(emptyList()) }
    var reloadToken by remember { mutableStateOf(0) }
    var pendingRemove by remember { mutableStateOf<InstalledRepo?>(null) }
    var removing by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val removedText = stringResource(R.string.inst_repo_removed)
    val removeFailedText = stringResource(R.string.inst_repo_remove_failed)

    LaunchedEffect(reloadToken) {
        loading = true
        failed = false
        when (val result = listRepos(installationId)) {
            is NetworkResult.Success -> repos = result.data
            is NetworkResult.Failure -> failed = true
        }
        loading = false
    }

    FrostPageBackground {
        Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
            InstallationHeader(appSlug = appSlug, onBack = onBack)
            Spacer(Modifier.height(FrostDimens.SectionGap))
            Text(
                text = stringResource(R.string.inst_detail_hint),
                style = MaterialTheme.typography.bodySmall,
                color = LocalFrostColors.current.textSecondary,
            )
            Spacer(Modifier.height(FrostDimens.CardGap))
            when {
                loading ->
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                failed ->
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.inst_detail_load_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalFrostColors.current.textSecondary,
                        )
                        Spacer(Modifier.height(FrostDimens.SectionGap))
                        Button(onClick = { reloadToken += 1 }) {
                            Text(stringResource(R.string.inst_detail_retry))
                        }
                    }
                repos.isEmpty() ->
                    FrostCard {
                        Text(
                            text = stringResource(R.string.inst_detail_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalFrostColors.current.textSecondary,
                        )
                    }
                else ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(FrostDimens.CardGap),
                        contentPadding = PaddingValues(bottom = FrostDimens.PagePadding),
                    ) {
                        items(repos, key = { it.id }) { repo ->
                            RepoRow(
                                repo = repo,
                                enabled = !removing,
                                onRemove = { pendingRemove = repo },
                            )
                        }
                    }
            }
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            SnackbarHost(hostState = snackbarHostState)
        }
    }

    pendingRemove?.let { repo ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text(stringResource(R.string.inst_detail_remove_title)) },
            text = { Text(stringResource(R.string.inst_detail_remove_body, repo.fullName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemove = null
                        if (removing) return@TextButton
                        removing = true
                        scope.launch {
                            val result = removeRepo(installationId, repo.id)
                            removing = false
                            if (result is MutationResult.Success) {
                                repos = repos.filterNot { it.id == repo.id }
                                snackbarHostState.showSnackbar(removedText)
                            } else {
                                snackbarHostState.showSnackbar(removeFailedText)
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.inst_detail_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) {
                    Text(stringResource(R.string.devsettings_cancel))
                }
            },
        )
    }
}

@Composable
private fun InstallationHeader(
    appSlug: String,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrostDimens.CardGap),
    ) {
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.devsettings_back))
        }
        Text(
            text = appSlug,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
            color = LocalFrostColors.current.textPrimary,
        )
    }
}

@Composable
private fun RepoRow(
    repo: InstalledRepo,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = repo.fullName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = frost.textPrimary,
                    fontFamily = FontFamily.Monospace,
                )
                if (repo.isPrivate) {
                    Text(
                        text = stringResource(R.string.inst_private_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.textTertiary,
                    )
                }
            }
            TextButton(onClick = onRemove, enabled = enabled) {
                Text(
                    text = stringResource(R.string.inst_detail_remove),
                    style = MaterialTheme.typography.labelMedium,
                    color = frost.danger,
                )
            }
        }
    }
}
