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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.gy.githubclient.feature.profile.domain.model.OrgMember
import com.gy.githubclient.feature.profile.domain.model.OrgSummary
import org.koin.androidx.compose.koinViewModel

/** 组织信息页（v0.15.0 A5，只读）。 */
@Composable
fun OrgScreen(
    onBack: () -> Unit,
    viewModel: OrgViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val frost = LocalFrostColors.current

    Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            Text(
                stringResource(R.string.org_title),
                style = MaterialTheme.typography.headlineSmall,
                color = frost.textPrimary,
            )
        }
        Spacer(Modifier.height(FrostDimens.SectionGap))
        OutlinedTextField(
            value = uiState.query,
            onValueChange = viewModel::onQueryChange,
            label = { Text(stringResource(R.string.org_query_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = viewModel::load, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.org_query_button))
        }
        Spacer(Modifier.height(FrostDimens.SectionGap))

        if (uiState.isLoading) {
            CircularProgressIndicator()
        }
        uiState.message?.let {
            Text(
                it.asText(),
                color = frost.danger,
                // 错误信息加 liveRegion，查询失败时读屏主动播报。
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            uiState.org?.let { org ->
                item { OrgSummaryCard(org = org) }
                item {
                    Text(
                        stringResource(R.string.org_members_count, uiState.members.size),
                        style = MaterialTheme.typography.titleMedium,
                        color = frost.textPrimary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                }
                items(uiState.members, key = { it.login }) { member ->
                    OrgMemberRow(member = member)
                }
                item {
                    Text(
                        stringResource(R.string.org_source_note),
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
private fun OrgSummaryCard(org: OrgSummary) {
    val context = LocalContext.current
    val frost = LocalFrostColors.current
    FrostCard {
        Text(org.name ?: org.login, style = MaterialTheme.typography.titleMedium, color = frost.textPrimary)
        Text("@${org.login}", style = MaterialTheme.typography.bodySmall, color = frost.textSecondary)
        org.description?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = frost.textPrimary, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.org_stats, org.publicRepos, org.followers),
            style = MaterialTheme.typography.bodyMedium,
            color = frost.textSecondary,
        )
        val meta = listOfNotNull(org.location, org.blog).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(meta, style = MaterialTheme.typography.labelSmall, color = frost.textTertiary)
        }
        OutlinedButton(
            onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(org.htmlUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.org_view_in_browser))
        }
    }
}

@Composable
private fun OrgMemberRow(member: OrgMember) {
    val frost = LocalFrostColors.current
    FrostCard {
        Text("@${member.login}", style = MaterialTheme.typography.bodyMedium, color = frost.textPrimary)
    }
}

/**
 * 语义消息 → 文案（界面层负责"怎么说"）。
 */
@Composable
private fun OrgMessage.asText(): String =
    when (this) {
        is OrgMessage.EmptyQuery -> stringResource(R.string.org_empty_query)
        is OrgMessage.Error ->
            when (kind) {
                OrgErrorKind.UNAUTHORIZED -> stringResource(R.string.error_unauthorized)
                OrgErrorKind.RATE_LIMITED -> stringResource(R.string.error_rate_limited)
                OrgErrorKind.NOT_FOUND -> stringResource(R.string.org_not_found)
                OrgErrorKind.NETWORK -> stringResource(R.string.error_network, detail.orEmpty())
                OrgErrorKind.HTTP -> stringResource(R.string.error_http, code ?: 0)
                OrgErrorKind.UNKNOWN -> stringResource(R.string.error_unknown_detail, detail.orEmpty())
            }
    }
