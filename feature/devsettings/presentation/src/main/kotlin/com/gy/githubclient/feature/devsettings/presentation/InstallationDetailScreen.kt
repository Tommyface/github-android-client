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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostPageBackground
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.devsettings.domain.model.InstalledRepo
import com.gy.githubclient.feature.devsettings.domain.model.RepoCandidate
import com.gy.githubclient.feature.devsettings.domain.usecase.AddInstallationRepoUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListInstallationReposUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListUserReposUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.RemoveInstallationRepoUseCase
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** 仓库选择器的状态：打开时才去拉候选，关掉就丢弃列表。 */
private data class RepoPickerState(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val candidates: List<RepoCandidate> = emptyList(),
    val query: String = "",
    val addingId: Long? = null,
)

/** 仓库列表区域：把加载态/失败态/空态从一个函数里挪出来，避免主 Composable 复杂度超阈值。 */
@Suppress("LongParameterList") // 状态与回调成组平铺，拆成对象只会增加一层间接
@Composable
private fun ReposContent(
    loading: Boolean,
    failed: Boolean,
    repos: List<InstalledRepo>,
    removing: Boolean,
    onRetry: () -> Unit,
    onRemove: (InstalledRepo) -> Unit,
) {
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
                Button(onClick = onRetry) {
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
                    RepoRow(repo = repo, enabled = !removing, onRemove = { onRemove(repo) })
                }
            }
    }
}

@Composable
private fun RemoveRepoDialog(
    repo: InstalledRepo,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inst_detail_remove_title)) },
        text = { Text(stringResource(R.string.inst_detail_remove_body, repo.fullName)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.inst_detail_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.devsettings_cancel))
            }
        },
    )
}

/**
 * 单个 GitHub App 安装的详情：它被授予的仓库，以及逐个收回 / 加回。
 *
 * 加回走 `PUT /user/installations/{id}/repositories/{repoId}`；候选池是
 * 「用户可见仓库」减去「已授权仓库」——GitHub 没有直接给未授权仓库的端点。
 */
@Suppress("LongParameterList") // 用例按 Koin 注入平铺，沿用 DevSettingsViewModel 的先例
@Composable
fun InstallationDetailScreen(
    installationId: Long,
    appSlug: String,
    onBack: () -> Unit,
    listRepos: ListInstallationReposUseCase = koinInject(),
    removeRepo: RemoveInstallationRepoUseCase = koinInject(),
    addRepo: AddInstallationRepoUseCase = koinInject(),
    listUserRepos: ListUserReposUseCase = koinInject(),
) {
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var repos by remember { mutableStateOf<List<InstalledRepo>>(emptyList()) }
    var reloadToken by remember { mutableStateOf(0) }
    var pendingRemove by remember { mutableStateOf<InstalledRepo?>(null) }
    var removing by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(RepoPickerState()) }
    var pickerToken by remember { mutableStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val removedText = stringResource(R.string.inst_repo_removed)
    val removeFailedText = stringResource(R.string.inst_repo_remove_failed)
    val addedText = stringResource(R.string.inst_repo_added)
    val addFailedText = stringResource(R.string.inst_repo_add_failed)

    LaunchedEffect(reloadToken) {
        loading = true
        failed = false
        when (val result = listRepos(installationId)) {
            is NetworkResult.Success -> repos = result.data
            is NetworkResult.Failure -> failed = true
        }
        loading = false
    }

    // 打开选择器（或点了重试）时才拉用户仓库，避免每次进详情页都多打一轮分页请求。
    LaunchedEffect(picker.visible, pickerToken) {
        if (picker.visible) {
            val installedIds = repos.mapTo(mutableSetOf()) { it.id }
            picker = picker.copy(loading = true, failed = false)
            when (val result = listUserRepos()) {
                is NetworkResult.Success ->
                    picker =
                        picker.copy(
                            loading = false,
                            candidates = result.data.filterNot { it.id in installedIds },
                        )
                is NetworkResult.Failure -> picker = picker.copy(loading = false, failed = true)
            }
        }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        picker = RepoPickerState(visible = true)
                        pickerToken += 1
                    },
                    enabled = !loading && !failed,
                ) {
                    Text(stringResource(R.string.inst_detail_add))
                }
            }
            ReposContent(
                loading = loading,
                failed = failed,
                repos = repos,
                removing = removing,
                onRetry = { reloadToken += 1 },
                onRemove = { repo -> pendingRemove = repo },
            )
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            SnackbarHost(hostState = snackbarHostState)
        }
    }

    pendingRemove?.let { repo ->
        RemoveRepoDialog(
            repo = repo,
            onDismiss = { pendingRemove = null },
            onConfirm = {
                pendingRemove = null
                if (!removing) {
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
                }
            },
        )
    }

    if (picker.visible) {
        AddRepoDialog(
            state = picker,
            onQueryChange = { value -> picker = picker.copy(query = value) },
            onRetry = { pickerToken += 1 },
            onDismiss = { picker = RepoPickerState() },
            onAdd = { candidate ->
                if (picker.addingId == null) {
                    picker = picker.copy(addingId = candidate.id)
                    scope.launch {
                        val result = addRepo(installationId, candidate.id)
                        picker = picker.copy(addingId = null)
                        if (result is MutationResult.Success) {
                            val added =
                                InstalledRepo(
                                    id = candidate.id,
                                    fullName = candidate.fullName,
                                    isPrivate = candidate.isPrivate,
                                )
                            repos = repos + added
                            picker = picker.copy(candidates = picker.candidates.filterNot { it.id == candidate.id })
                            snackbarHostState.showSnackbar(addedText)
                        } else {
                            snackbarHostState.showSnackbar(addFailedText)
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun AddRepoDialog(
    state: RepoPickerState,
    onQueryChange: (String) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onAdd: (RepoCandidate) -> Unit,
) {
    val keywords = state.query.trim()
    val visible =
        if (keywords.isEmpty()) {
            state.candidates
        } else {
            state.candidates.filter { it.fullName.contains(keywords, ignoreCase = true) }
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inst_add_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.inst_add_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalFrostColors.current.textSecondary,
                )
                Spacer(Modifier.height(FrostDimens.CardGap))
                when {
                    state.loading ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(FrostDimens.CardGap))
                            Text(
                                text = stringResource(R.string.inst_add_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalFrostColors.current.textSecondary,
                            )
                        }
                    state.failed ->
                        Column {
                            Text(
                                text = stringResource(R.string.inst_add_load_failed),
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalFrostColors.current.textSecondary,
                            )
                            TextButton(onClick = onRetry) {
                                Text(stringResource(R.string.inst_detail_retry))
                            }
                        }
                    else -> {
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = onQueryChange,
                            label = { Text(stringResource(R.string.inst_add_search)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(FrostDimens.CardGap))
                        if (visible.isEmpty()) {
                            Text(
                                text = stringResource(R.string.inst_add_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalFrostColors.current.textSecondary,
                            )
                        } else {
                            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                                items(visible, key = { "candidate-${it.id}" }) { candidate ->
                                    CandidateRow(
                                        candidate = candidate,
                                        busy = state.addingId == candidate.id,
                                        enabled = state.addingId == null,
                                        onAdd = { onAdd(candidate) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.inst_add_close))
            }
        },
    )
}

@Composable
private fun CandidateRow(
    candidate: RepoCandidate,
    busy: Boolean,
    enabled: Boolean,
    onAdd: () -> Unit,
) {
    val frost = LocalFrostColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.fullName,
                style = MaterialTheme.typography.bodySmall,
                color = frost.textPrimary,
                fontFamily = FontFamily.Monospace,
            )
            if (candidate.isPrivate) {
                Text(
                    text = stringResource(R.string.inst_private_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = frost.textTertiary,
                )
            }
        }
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
            TextButton(onClick = onAdd, enabled = enabled) {
                Text(stringResource(R.string.inst_add_action), style = MaterialTheme.typography.labelMedium)
            }
        }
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
