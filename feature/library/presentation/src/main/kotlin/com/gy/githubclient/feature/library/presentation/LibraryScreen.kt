/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.library.domain.model.AbiVariant
import com.gy.githubclient.feature.library.domain.model.LibraryEntry
import com.gy.githubclient.feature.library.domain.model.RecentRelease
import org.koin.androidx.compose.koinViewModel

/**
 * 应用库页（对应参考项目的「应用库」）：追踪一批仓库的 Release，
 * 批量检查更新、按可更新/已是最新分组、单项或一键更新。
 */
@Composable
fun LibraryScreen(
    onOpenRelease: (owner: String, name: String) -> Unit = { _, _ -> },
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val frost = LocalFrostColors.current
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
        // 标题交给外壳通栏；这里只留「添加」入口。
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { showAdd = !showAdd }) {
                Text(stringResource(if (showAdd) R.string.collapse else R.string.add))
            }
        }
        Text(
            stringResource(R.string.subtitle),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textSecondary,
        )
        Spacer(Modifier.height(8.dp))

        if (showAdd) {
            AddTrackedForm(onAdd = { owner, name, display, installed, abi ->
                viewModel.add(owner, name, display, installed, abi)
                showAdd = false
            })
            Spacer(Modifier.height(8.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = viewModel::checkAll,
                enabled = !uiState.isChecking && uiState.entries.isNotEmpty(),
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(if (uiState.isChecking) R.string.checking_updates else R.string.check_updates))
            }
            OutlinedButton(
                onClick = viewModel::updateAll,
                enabled = uiState.entries.any { it.hasUpdate && it.installedOnDevice },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.update_all))
            }
        }
        Spacer(Modifier.height(12.dp))

        when {
            uiState.entries.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.empty_hint), color = frost.textTertiary)
                }
            }

            else -> {
                // 三段而不是两段：本机没有的包既不是「可更新」也不是「已是最新」，
                // 混进任何一段都会得出明显不成立的结论（B3）。
                val updatable = uiState.entries.filter { it.hasUpdate && it.installedOnDevice }
                val upToDate = uiState.entries.filter { !it.hasUpdate && it.installedOnDevice }
                val uninstalled = uiState.entries.filter { !it.installedOnDevice }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(FrostDimens.CardGap)) {
                    // C2：最近发布流放在最前面——用户进这条页最想先知道"这些仓库最近发了什么"，
                    // 而不是先看自己装的那几个要不要更新。
                    if (uiState.feed.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.recent_feed_section)) }
                        items(uiState.feed, key = { "feed_${it.fullName}#${it.tagName}" }) { release ->
                            RecentReleaseCard(release, onClick = { onOpenRelease(release.owner, release.name) })
                        }
                    }
                    if (updatable.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.updatable_section, updatable.size)) }
                        items(updatable, key = { it.app.fullName }) { entry ->
                            EntryCard(entry, onOpenRelease, viewModel::update, viewModel::remove)
                        }
                    }
                    if (upToDate.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.up_to_date_section, upToDate.size)) }
                        items(upToDate, key = { it.app.fullName }) { entry ->
                            EntryCard(entry, onOpenRelease, onUpdate = null, onRemove = viewModel::remove)
                        }
                    }
                    if (uninstalled.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.uninstalled_section, uninstalled.size)) }
                        items(uninstalled, key = { it.app.fullName }) { entry ->
                            EntryCard(entry, onOpenRelease, onUpdate = null, onRemove = viewModel::remove)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentReleaseCard(
    release: RecentRelease,
    onClick: () -> Unit,
) {
    val frost = LocalFrostColors.current
    FrostCard(onClick = onClick) {
        Column(Modifier.fillMaxWidth()) {
            Text(release.fullName, style = MaterialTheme.typography.labelSmall, color = frost.textTertiary)
            Text(release.tagName, style = MaterialTheme.typography.titleSmall, color = frost.textPrimary)
            release.publishedAt?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = frost.textTertiary)
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        // 小字号强调文字用 primaryInk（深绿），保证对比度 ≥ 4.5:1。
        color = LocalFrostColors.current.primaryInk,
    )
}

@Composable
private fun AddTrackedForm(onAdd: (String, String, String, String, String) -> Unit) {
    var owner by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var display by remember { mutableStateOf("") }
    var installed by remember { mutableStateOf("") }
    var abi by remember { mutableStateOf(AbiVariant.ANY) }

    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            OutlinedTextField(value = owner, onValueChange = {
                owner = it
            }, label = { Text(stringResource(R.string.label_owner)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = name, onValueChange = {
                name = it
            }, label = { Text(stringResource(R.string.label_name)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = display, onValueChange = {
                display = it
            }, label = { Text(stringResource(R.string.label_display_name)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = installed, onValueChange = {
                installed = it
            }, label = { Text(stringResource(R.string.label_installed_version)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.variant_label),
                style = MaterialTheme.typography.labelMedium,
                color = LocalFrostColors.current.textSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AbiVariant.entries.forEach { variant ->
                    FilterChip(
                        selected = abi == variant,
                        onClick = { abi = variant },
                        label = { Text(variant.label) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { onAdd(owner, name, display, installed, abi.token) },
                enabled = owner.isNotBlank() && name.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.add_tracking))
            }
        }
    }
}

@Composable
private fun EntryCard(
    entry: LibraryEntry,
    onOpenRelease: (String, String) -> Unit,
    onUpdate: ((LibraryEntry) -> Unit)?,
    onRemove: (String) -> Unit,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Text(
                entry.app.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = frost.textPrimary,
            )
            Text(
                entry.app.fullName,
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
            // C1：同仓库被追踪多次时标出来——它们共用一次更新检查，版本必然一致。
            if (entry.groupSize > 1) {
                Text(
                    stringResource(R.string.library_same_repo_group, entry.groupSize),
                    style = MaterialTheme.typography.labelSmall,
                    color = frost.textSecondary,
                )
            }
            Spacer(Modifier.height(4.dp))
            when {
                entry.error != null ->
                    Text(
                        stringResource(R.string.check_failed, entry.error.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.danger,
                        // 单项检查失败是状态变化，主动朗读。
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                !entry.installedOnDevice ->
                    Text(
                        stringResource(R.string.uninstalled_line),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textTertiary,
                    )
                entry.hasUpdate -> {
                    val fromVersion = entry.app.installedVersion.ifBlank { stringResource(R.string.not_installed) }
                    Text(
                        stringResource(R.string.version_upgrade, fromVersion, entry.latestVersion.orEmpty()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = frost.primaryInk,
                        // 发现可更新版本是关键状态变化，主动朗读。
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    entry.download?.let {
                        Text(
                            stringResource(R.string.asset_variant, it.assetName),
                            style = MaterialTheme.typography.labelSmall,
                            color = frost.textSecondary,
                        )
                    }
                    entry.publishedAt?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = frost.textTertiary,
                        )
                    }
                }
                else ->
                    Text(
                        stringResource(R.string.up_to_date_line, entry.latestVersion.orEmpty(), entry.publishedAt.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textTertiary,
                    )
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onUpdate != null && entry.hasUpdate) {
                    Button(onClick = { onUpdate(entry) }) { Text(stringResource(R.string.update)) }
                }
                TextButton(onClick = { onOpenRelease(entry.app.owner, entry.app.name) }) {
                    Text(stringResource(R.string.detail))
                }
                TextButton(onClick = { onRemove(entry.app.fullName) }) {
                    Text(stringResource(R.string.remove))
                }
            }
        }
    }
}
