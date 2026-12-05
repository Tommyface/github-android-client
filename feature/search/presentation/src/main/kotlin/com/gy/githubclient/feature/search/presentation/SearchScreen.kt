/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.search.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.domain.link.GitHubLink
import com.gy.githubclient.core.domain.link.GitHubLinkTarget
import com.gy.githubclient.core.presentation.readme.rememberRepoIntro
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostLevel
import com.gy.githubclient.core.presentation.theme.FrostSearchField
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.core.presentation.theme.LocalFrostContentInsets
import com.gy.githubclient.feature.search.domain.model.RepoHit
import com.gy.githubclient.feature.search.domain.model.SearchType
import com.gy.githubclient.feature.search.domain.model.UserHit
import org.koin.androidx.compose.koinViewModel

/**
 * 全局搜索页（v0.19.0 Frost）：类别切换 + 关键字防抖搜索 + 分页结果 + 仓库结果一键收藏。
 * v0.16.0：输入 GitHub 链接时展示「在应用内打开」卡片；仓库结果可点击进入详情。
 *
 * 性能约束：搜索框自身不做 blur（仅 L2 静态填充 + 发丝线），结果卡片全部为静态玻璃；
 * 页面不再新增模糊层，全屏动态模糊层仍由外壳的 2 层承担。
 */
@Composable
fun SearchScreen(
    onOpenRepo: (String, String) -> Unit = { _, _ -> },
    onOpenLink: (GitHubLink) -> Unit = {},
    viewModel: SearchViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<SearchMessage?>(null) }
    val frost = LocalFrostColors.current
    val insets = LocalFrostContentInsets.current

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is SearchEvent.ShowMessage -> message = event.message
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = FrostDimens.PagePadding,
                end = FrostDimens.PagePadding,
                // 通栏占位之外再留 8dp：搜索框紧贴分割线会显得像顶栏的一部分。
                top = insets.top + 8.dp,
                bottom = insets.bottom,
            ),
        verticalArrangement = Arrangement.spacedBy(FrostDimens.CardGap),
    ) {
        item(key = "search-field") {
            // placeholder 参数不是 composable 上下文，先在这里取好文案。
            val placeholder =
                stringResource(
                    R.string.search_placeholder,
                    stringResource(uiState.type.labelRes()),
                )
            FrostSearchField(
                value = uiState.term,
                onValueChange = viewModel::onTermChange,
                placeholder = placeholder,
            )
        }

        uiState.detectedLink?.let { link ->
            item(key = "search-detected-link") {
                DetectedLinkCard(link = link, onOpen = { onOpenLink(link) })
            }
        }

        item(key = "search-types") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(SearchType.entries.toList(), key = { it.name }) { type ->
                    FilterChip(
                        selected = uiState.type == type,
                        onClick = { viewModel.onTypeSelected(type) },
                        label = { Text(stringResource(type.labelRes()), style = MaterialTheme.typography.labelMedium) },
                        colors =
                            FilterChipDefaults.filterChipColors(
                                containerColor = frost.fill(FrostLevel.L2),
                                labelColor = frost.textSecondary,
                                selectedContainerColor = frost.primaryFill.copy(alpha = 0.18f),
                                selectedLabelColor = frost.primaryInk,
                            ),
                    )
                }
            }
        }

        message?.let { msg ->
            item(key = "search-message") {
                Text(
                    text = msg.asText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.primaryInk,
                )
            }
        }

        searchResults(
            uiState = uiState,
            onOpenRepo = onOpenRepo,
            onStarRepo = viewModel::starRepository,
            onToggleFollow = viewModel::toggleFollow,
            onLoadMore = viewModel::loadMore,
        )
    }
}

@Suppress("CyclomaticComplexMethod")
private fun LazyListScope.searchResults(
    uiState: SearchUiState,
    onOpenRepo: (String, String) -> Unit,
    onStarRepo: (RepoHit) -> Unit,
    onToggleFollow: (UserHit) -> Unit,
    onLoadMore: () -> Unit,
) {
    when {
        uiState.term.isBlank() -> {
            item(key = "search-hint") { NoticeBlock(stringResource(R.string.hint_enter_keyword)) }
        }

        uiState.isSearching && uiState.hits.isEmpty() -> {
            item(key = "search-loading") { LoadingBlock() }
        }

        uiState.hasSearched && uiState.hits.isEmpty() && !uiState.isSearching -> {
            item(key = "search-empty") { NoticeBlock(stringResource(R.string.empty_results)) }
        }

        else -> {
            item(key = "search-count") {
                Text(
                    text = stringResource(R.string.result_count, uiState.totalCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalFrostColors.current.textSecondary,
                )
            }
            items(uiState.hits, key = { "${uiState.type.name}_${it.id}" }) { hit ->
                val repoHit = hit as? RepoHit
                val userHit = hit as? UserHit
                val starred = repoHit != null && repoHit.fullName in uiState.starredFullNames
                val following = userHit?.let { uiState.followStatus[it.login] }
                // 仓库条目简介优先 README 首段，取不到回退 GitHub description（用户条目原样）。
                val subtitle = rememberRepoIntro(repoHit?.fullName.orEmpty(), hit.subtitle())
                HitCard(
                    title = hit.title,
                    subtitle = subtitle,
                    starAction =
                        repoHit?.let { repo ->
                            HitStarAction(starred = starred) { onStarRepo(repo) }
                        },
                    followAction =
                        userHit?.let { user ->
                            HitFollowAction(following = following) { onToggleFollow(user) }
                        },
                    onClick =
                        repoHit?.let { repo ->
                            { onOpenRepo(repo.ownerLogin, repo.fullName.substringAfter('/')) }
                        },
                )
            }
            item(key = "search-more") {
                val frost = LocalFrostColors.current
                when {
                    uiState.isLoadingMore -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = frost.primaryInk, modifier = Modifier.height(24.dp))
                        }
                    }

                    uiState.hasNextPage -> {
                        TextButton(
                            onClick = onLoadMore,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColors(contentColor = frost.primaryInk),
                        ) { Text(stringResource(R.string.load_more)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeBlock(text: String) {
    val frost = LocalFrostColors.current
    Box(
        modifier = Modifier.fillMaxWidth().height(220.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = frost.textSecondary)
    }
}

@Composable
private fun LoadingBlock() {
    val frost = LocalFrostColors.current
    Box(
        modifier = Modifier.fillMaxWidth().height(220.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = frost.primaryInk)
    }
}

@Composable
private fun DetectedLinkCard(
    link: GitHubLink,
    onOpen: () -> Unit,
) {
    val frost = LocalFrostColors.current

    FrostCard {
        Text(
            text = stringResource(R.string.detected_link_title),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = frost.primaryInk,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = link.target.displayName(),
            style = MaterialTheme.typography.titleSmall,
            color = frost.textPrimary,
        )
        Text(
            text = link.sourceUrl,
            style = MaterialTheme.typography.bodySmall,
            color = frost.textSecondary,
            maxLines = 1,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onOpen,
                colors = ButtonDefaults.textButtonColors(contentColor = frost.primaryInk),
            ) { Text(link.target.actionLabel()) }
        }
    }
}

private data class HitStarAction(
    val starred: Boolean,
    val onClick: () -> Unit,
)

private data class HitFollowAction(
    /** null=尚未查询关注状态。 */
    val following: Boolean?,
    val onClick: () -> Unit,
)

@Composable
private fun HitCard(
    title: String,
    subtitle: String,
    starAction: HitStarAction? = null,
    followAction: HitFollowAction? = null,
    onClick: (() -> Unit)? = null,
) {
    val frost = LocalFrostColors.current

    FrostCard(onClick = onClick) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = frost.textPrimary,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = frost.textSecondary,
            maxLines = 2,
        )
        if (starAction != null || followAction != null) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                starAction?.let {
                    TextButton(
                        onClick = it.onClick,
                        enabled = !it.starred,
                        colors = ButtonDefaults.textButtonColors(contentColor = frost.primaryInk),
                    ) {
                        Text(stringResource(if (it.starred) R.string.star_done else R.string.star_action))
                    }
                }
                followAction?.let {
                    TextButton(
                        onClick = it.onClick,
                        colors = ButtonDefaults.textButtonColors(contentColor = frost.primaryInk),
                    ) {
                        Text(
                            stringResource(
                                when (it.following) {
                                    true -> R.string.unfollow
                                    false -> R.string.follow
                                    null -> R.string.follow_check_status
                                },
                            ),
                        )
                    }
                }
            }
        }
    }
}

/** 类别 chip 的文案资源（返回 resId，便于在 composable 外选择）。 */
internal fun SearchType.labelRes(): Int =
    when (this) {
        SearchType.REPOSITORY -> R.string.type_repository
        SearchType.CODE -> R.string.type_code
        SearchType.ISSUE -> R.string.type_issue
        SearchType.USER -> R.string.type_user
        SearchType.COMMIT -> R.string.type_commit
    }

/** 链接目标的描述文案（搜索页链接卡片展示用）。 */
@Composable
internal fun GitHubLinkTarget.displayName(): String =
    when (this) {
        is GitHubLinkTarget.Repository -> stringResource(R.string.link_target_repository, "$owner/$repo")
        is GitHubLinkTarget.Files -> stringResource(R.string.link_target_files, "$owner/$repo", ref)
        is GitHubLinkTarget.Releases -> releaseDisplayName(this)
        is GitHubLinkTarget.Commits -> commitsDisplayName(this)
        is GitHubLinkTarget.Actions -> stringResource(R.string.link_target_actions, "$owner/$repo")
        GitHubLinkTarget.Notifications -> stringResource(R.string.link_target_notifications)
        GitHubLinkTarget.Trending -> stringResource(R.string.link_target_trending)
        GitHubLinkTarget.Gists -> stringResource(R.string.link_target_gists)
        GitHubLinkTarget.Home -> stringResource(R.string.link_target_home)
        is GitHubLinkTarget.Download -> stringResource(R.string.link_target_download, fileName)
        is GitHubLinkTarget.External -> stringResource(R.string.link_target_external)
    }

@Composable
private fun releaseDisplayName(target: GitHubLinkTarget.Releases): String =
    when (val tag = target.tag) {
        null -> stringResource(R.string.link_target_releases, "${target.owner}/${target.repo}")
        else -> stringResource(R.string.link_target_release_tag, "${target.owner}/${target.repo}", tag.toString())
    }

@Composable
private fun commitsDisplayName(target: GitHubLinkTarget.Commits): String {
    val subject = "${target.owner}/${target.repo}" + target.ref?.let { " · $it" }.orEmpty()
    return stringResource(R.string.link_target_commits, subject)
}

/** 链接卡片主按钮文案：站内页面才进路由，其余明确交给浏览器/下载队列。 */
@Composable
internal fun GitHubLinkTarget.actionLabel(): String =
    when (this) {
        is GitHubLinkTarget.Download -> stringResource(R.string.action_enqueue_download)
        is GitHubLinkTarget.External, GitHubLinkTarget.Trending, GitHubLinkTarget.Home -> stringResource(R.string.action_open_in_browser)
        else -> stringResource(R.string.action_open_in_app)
    }

/**
 * 语义消息 → 文案（界面层负责"怎么说"）。
 */
@Composable
private fun SearchMessage.asText(): String =
    when (this) {
        is SearchMessage.Starred -> stringResource(R.string.msg_starred, fullName)
        is SearchMessage.AlreadyStarred -> stringResource(R.string.msg_already_starred, fullName)
        is SearchMessage.AlreadyFollowing -> stringResource(R.string.msg_already_following, login)
        is SearchMessage.FollowChanged ->
            stringResource(if (following) R.string.msg_followed else R.string.msg_unfollowed, login)

        is SearchMessage.Error -> errorText()
    }

@Composable
private fun SearchMessage.Error.errorText(): String =
    when (context) {
        SearchMessage.Error.Context.SEARCH -> searchErrorText()
        SearchMessage.Error.Context.STAR -> starErrorText()
    }

@Composable
private fun SearchMessage.Error.searchErrorText(): String =
    when (kind) {
        SearchMessage.Error.Kind.UNAUTHORIZED -> stringResource(R.string.error_search_unauthorized)
        SearchMessage.Error.Kind.RATE_LIMITED -> stringResource(R.string.error_search_rate_limited)
        SearchMessage.Error.Kind.NOT_FOUND -> stringResource(R.string.error_search_not_found)
        SearchMessage.Error.Kind.FORBIDDEN -> stringResource(R.string.error_search_forbidden)
        SearchMessage.Error.Kind.HTTP ->
            if (code == 403) {
                stringResource(R.string.error_search_forbidden_403)
            } else {
                stringResource(R.string.error_search_http, code ?: 0)
            }
        SearchMessage.Error.Kind.CONFLICT -> stringResource(R.string.error_search_conflict)
        SearchMessage.Error.Kind.VALIDATION -> stringResource(R.string.error_search_validation)
        SearchMessage.Error.Kind.NETWORK -> stringResource(R.string.error_network, detail.orEmpty())
        SearchMessage.Error.Kind.UNKNOWN -> stringResource(R.string.error_unknown, detail.orEmpty())
    }

@Composable
private fun SearchMessage.Error.starErrorText(): String =
    stringResource(R.string.error_star_http, code ?: 0)
