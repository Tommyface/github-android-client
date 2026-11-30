/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.presentation

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.profile.domain.model.GistFile
import com.gy.githubclient.feature.profile.domain.model.GistItem
import org.koin.androidx.compose.koinViewModel

/** Gist 浏览页（v0.15.0 A6，只读）。 */
@Composable
fun GistScreen(
    onBack: () -> Unit,
    viewModel: GistViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val detail = uiState.detail
    val frost = LocalFrostColors.current

    Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = if (detail != null) viewModel::closeDetail else onBack) {
                Text(stringResource(if (detail != null) R.string.back_to_list else R.string.back))
            }
            Text(
                stringResource(R.string.gist_title),
                style = MaterialTheme.typography.headlineSmall,
                color = frost.textPrimary,
            )
        }
        Spacer(Modifier.height(FrostDimens.SectionGap))
        if (uiState.isLoading) {
            CircularProgressIndicator()
        }
        uiState.message?.let {
            Text(
                it.asText(),
                color = frost.danger,
                // 错误信息加 liveRegion，加载失败时读屏主动播报。
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        if (detail != null) {
            GistDetailView(gist = detail)
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(uiState.gists, key = { it.id }) { gist ->
                    GistRow(gist = gist, onClick = { viewModel.openDetail(gist.id) })
                }
                item {
                    Text(
                        stringResource(R.string.gist_source_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.textTertiary,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GistRow(
    gist: GistItem,
    onClick: () -> Unit,
) {
    val frost = LocalFrostColors.current
    FrostCard(onClick = onClick) {
        val title = gist.description?.takeIf { it.isNotBlank() } ?: (gist.primaryFile?.filename ?: stringResource(R.string.gist_unnamed))
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            color = frost.textPrimary,
        )
        val meta = listOfNotNull(gist.primaryLanguage, stringResource(R.string.gist_files_count, gist.files.size)).joinToString(" · ")
        Text(meta, style = MaterialTheme.typography.labelSmall, color = frost.textTertiary)
    }
}

@Composable
private fun GistDetailView(gist: GistItem) {
    val context = LocalContext.current
    val frost = LocalFrostColors.current
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            gist.description?.takeIf { it.isNotBlank() } ?: stringResource(R.string.gist_unnamed),
            style = MaterialTheme.typography.titleMedium,
            color = frost.textPrimary,
        )
        val visibility = stringResource(if (gist.isPublic) R.string.gist_visibility_public else R.string.gist_visibility_private)
        Text(
            stringResource(R.string.gist_owner_visibility, gist.ownerLogin, visibility),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
        Spacer(Modifier.height(FrostDimens.SectionGap))
        gist.files.forEach { file ->
            GistFileView(file = file)
            Spacer(Modifier.height(8.dp))
        }
        TextButton(
            onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(gist.htmlUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
        ) {
            Text(stringResource(R.string.gist_view_in_browser))
        }
    }
}

@Composable
private fun GistFileView(file: GistFile) {
    val frost = LocalFrostColors.current
    FrostCard {
        Text(
            file.filename,
            style = MaterialTheme.typography.titleSmall,
            color = frost.textPrimary,
        )
        val meta = listOfNotNull(file.language, file.type, "${file.size} B").joinToString(" · ")
        Text(meta, style = MaterialTheme.typography.labelSmall, color = frost.textTertiary)
        Spacer(Modifier.height(8.dp))
        when {
            file.truncated ->
                Text(
                    stringResource(R.string.gist_truncated),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textSecondary,
                )
            file.hasContent ->
                Text(
                    file.content.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textPrimary,
                )
            else -> Text(stringResource(R.string.gist_no_content), style = MaterialTheme.typography.bodySmall, color = frost.textSecondary)
        }
    }
}

/**
 * 语义消息 → 文案（界面层负责"怎么说"）。
 */
@Composable
private fun GistMessage.asText(): String =
    when (this) {
        is GistMessage.NoProfile -> stringResource(R.string.no_profile)
        is GistMessage.Error ->
            when (kind) {
                GistErrorKind.UNAUTHORIZED -> stringResource(R.string.error_unauthorized)
                GistErrorKind.RATE_LIMITED -> stringResource(R.string.error_rate_limited)
                GistErrorKind.NOT_FOUND -> stringResource(R.string.error_not_found)
                GistErrorKind.NETWORK -> stringResource(R.string.error_network, detail.orEmpty())
                GistErrorKind.HTTP -> stringResource(R.string.error_http, code ?: 0)
                GistErrorKind.UNKNOWN -> stringResource(R.string.error_unknown_detail, detail.orEmpty())
            }
    }
