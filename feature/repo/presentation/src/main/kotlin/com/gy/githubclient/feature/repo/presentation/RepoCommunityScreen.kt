/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.repo.domain.model.RepoTag
import com.gy.githubclient.feature.repo.domain.model.RepoUser
import org.koin.androidx.compose.koinViewModel

/**
 * 仓库社区页（M21）：标签 / Star 者 / Watch 者，三个只读 Tab。
 *
 * 为什么做成一个页面三个 Tab，而不是详情页再塞三张卡片：
 * 详情页已经有贡献者、Fork、标签、里程碑四张卡，再加三张会把它做成滚动地狱；
 * 这三类数据也确实是"进来看一眼"的次级内容，放二级页更合适。
 */
@Composable
fun RepoCommunityScreen(
    owner: String,
    name: String,
    onBack: () -> Unit,
    viewModel: RepoCommunityViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val frost = LocalFrostColors.current

    LaunchedEffect(owner, name) { viewModel.init(owner, name) }

    Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onBack) { Text(stringResource(R.string.repo_community_back)) }
            Spacer(Modifier.padding(4.dp))
            Text(
                stringResource(R.string.repo_community_title),
                style = MaterialTheme.typography.titleMedium,
                color = frost.textPrimary,
            )
        }
        Spacer(Modifier.height(8.dp))

        TabRow(selectedTabIndex = state.tab.ordinal) {
            CommunityTab.entries.forEach { tab ->
                Tab(
                    selected = state.tab == tab,
                    onClick = { viewModel.selectTab(tab) },
                    text = { Text(stringResource(tab.labelRes()), style = MaterialTheme.typography.labelMedium) },
                )
            }
        }

        when {
            state.loading ->
                Box(Modifier.fillMaxWidth().padding(top = 32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

            state.error ->
                Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(R.string.repo_community_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.danger,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { viewModel.retry() }) { Text(stringResource(R.string.repo_community_retry)) }
                }

            else ->
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (state.currentIsEmpty) {
                        item {
                            Text(
                                stringResource(
                                    if (state.tab == CommunityTab.Tags) {
                                        R.string.repo_community_empty_tags
                                    } else {
                                        R.string.repo_community_empty_users
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = frost.textTertiary,
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                    }
                    when (state.tab) {
                        CommunityTab.Tags ->
                            items(state.tags, key = { "tag_${it.name}_${it.sha}" }) { tag -> TagRow(tag) }

                        CommunityTab.Stargazers ->
                            items(state.stargazers, key = { "star_${it.login}" }) { user -> UserRow(user) }

                        CommunityTab.Watchers ->
                            items(state.watchers, key = { "watch_${it.login}" }) { user -> UserRow(user) }
                    }
                    // 两个用户列表都只取第一页，页面必须说清楚，不能让用户以为是全量。
                    if (state.tab != CommunityTab.Tags && !state.currentIsEmpty) {
                        item {
                            Text(
                                stringResource(R.string.repo_community_page_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = frost.textTertiary,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                }
        }
    }
}

/** Tab 的展示文案（M21）。 */
private fun CommunityTab.labelRes(): Int =
    when (this) {
        CommunityTab.Tags -> R.string.repo_community_tab_tags
        CommunityTab.Stargazers -> R.string.repo_community_tab_stargazers
        CommunityTab.Watchers -> R.string.repo_community_tab_watchers
    }

/** 一条 tag：名称 + 短 sha（tag 被移动过时靠 sha 区分）。 */
@Composable
private fun TagRow(tag: RepoTag) {
    val frost = LocalFrostColors.current
    FrostCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("🏷", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.padding(4.dp))
            Text(tag.name, style = MaterialTheme.typography.bodyMedium, color = frost.textPrimary, modifier = Modifier.weight(1f))
            Text(tag.shortSha, style = MaterialTheme.typography.labelSmall, color = frost.textTertiary)
        }
    }
}

/** 一个用户：头像（失败回退首字母）+ @login。 */
@Composable
private fun UserRow(user: RepoUser) {
    val frost = LocalFrostColors.current
    FrostCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val avatarUrl = user.avatarUrl
            if (avatarUrl.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.size(32.dp).clip(CircleShape),
                    color = frost.glowMint,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            user.login.take(1).uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = frost.textPrimary,
                        )
                    }
                }
            } else {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = user.login,
                    modifier = Modifier.size(32.dp).clip(CircleShape),
                )
            }
            Spacer(Modifier.padding(4.dp))
            Text("@${user.login}", style = MaterialTheme.typography.bodySmall, color = frost.textPrimary)
        }
    }
}
