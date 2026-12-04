/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostSearchField
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.repo.domain.model.RepoType
import com.gy.githubclient.feature.repo.domain.model.Repository
import org.koin.androidx.compose.koinViewModel

/** 仓库管理主页面：筛选 + 搜索 + 列表 + 刷新/加载更多。 */
@Composable
fun RepoListScreen(
    onOpenDetail: (owner: String, name: String) -> Unit,
    onCreateRepository: () -> Unit = {},
    viewModel: RepoViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val repos by viewModel.repositories.collectAsStateWithLifecycle()

    // 页面标题由外壳的 Frost 通栏统一绘制；这里再写一遍就是同屏两个「我的仓库」。
    // 搜索与刷新同一行、筛选与新建同一行，把整行按钮从底部移走 —— 原来「刷新 / 新建仓库」
    // 两个通栏按钮固定在底部，既吃掉一屏 120dp，又把列表压得只剩两张卡片。
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            // 用 40dp 的轻量搜索框替换 56dp 的 OutlinedTextField：顶栏 + 搜索 + 筛选
            // 三行原本吃掉近 200dp，列表只剩三行可见。
            FrostSearchField(
                value = uiState.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = stringResource(R.string.repo_list_search_hint),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = viewModel::refresh,
                enabled = !uiState.isRefreshing,
            ) {
                Text(
                    stringResource(
                        if (uiState.isRefreshing) R.string.repo_list_refreshing else R.string.repo_list_refresh,
                    ),
                )
            }
        }
        Spacer(Modifier.height(4.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RepoType.entries.forEach { type ->
                    FilterChip(
                        selected = uiState.filter.type == type,
                        onClick = { viewModel.onTypeSelected(type) },
                        label = { Text(stringResource(type.labelRes())) },
                    )
                }
            }
            TextButton(onClick = onCreateRepository) {
                Text(stringResource(R.string.create_repo_entry))
            }
        }
        Spacer(Modifier.height(4.dp))

        if (uiState.isRefreshing && repos.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(repos, key = { it.id }) { repo ->
                RepoCard(
                    repo = repo,
                    onClick = { onOpenDetail(repo.owner.login, repo.name) },
                    onToggleStar = { viewModel.toggleStar(repo) },
                )
            }
            item {
                if (repos.isNotEmpty()) {
                    if (uiState.isLoadingMore) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.height(24.dp))
                        }
                    } else {
                        TextButton(
                            onClick = viewModel::loadMore,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.repo_common_load_more)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RepoCard(
    repo: Repository,
    onClick: () -> Unit,
    onToggleStar: () -> Unit,
) {
    // 说明文字先在组合期取好：semantics 的 lambda 不是 composable 上下文。
    val starDescription =
        stringResource(
            if (repo.isStarred) R.string.repo_list_starred_desc else R.string.repo_list_unstarred_desc,
            repo.fullName,
        )
    FrostCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = repo.fullName,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            // 星标从 TextButton 换成可点文本：TextButton 自带 48dp 最小高度，
            // 单靠它就能把一行卡片撑到 80dp 以上，卡片因此看着"空"。
            Text(
                text = if (repo.isStarred) "★" else "☆",
                style = MaterialTheme.typography.titleMedium,
                color = if (repo.isStarred) LocalFrostColors.current.primary else LocalFrostColors.current.textTertiary,
                modifier =
                    Modifier
                        .clickable(onClick = onToggleStar)
                        .padding(start = 16.dp, top = 2.dp, bottom = 2.dp)
                        // 只念"★"用户不知道在给谁加星标：补上仓库名与动作。
                        .semantics { contentDescription = starDescription },
            )
        }
        repo.description?.let { desc ->
            Spacer(Modifier.height(2.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = LocalFrostColors.current.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repo.language?.let {
                Text(
                    "● $it",
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalFrostColors.current.textTertiary,
                )
            }
            Text(
                "★ ${repo.stargazersCount}",
                style = MaterialTheme.typography.labelSmall,
                color = LocalFrostColors.current.textTertiary,
            )
            Text(
                "⑂ ${repo.forksCount}",
                style = MaterialTheme.typography.labelSmall,
                color = LocalFrostColors.current.textTertiary,
            )
            if (repo.isPrivate) {
                Text(
                    stringResource(R.string.repo_list_private),
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalFrostColors.current.textTertiary,
                )
            }
        }
    }
}

private fun RepoType.labelRes(): Int =
    when (this) {
        RepoType.ALL -> R.string.repo_type_all
        RepoType.OWNER -> R.string.repo_type_owner
        RepoType.PUBLIC -> R.string.repo_type_public
        RepoType.PRIVATE -> R.string.repo_type_private
        RepoType.MEMBER -> R.string.repo_type_member
    }
