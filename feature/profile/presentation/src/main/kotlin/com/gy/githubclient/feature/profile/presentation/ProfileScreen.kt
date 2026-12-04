/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.presentation

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.profile.domain.model.UserProfile
import org.koin.androidx.compose.koinViewModel

/**
 * 「我的」页：展示当前用户画像与统计，提供星标仓库、通知、下载、镜像设置入口，并可退出登录。
 */
@Suppress("LongParameterList") // 导航回调逐一显式注入，属 Compose 页面常规形态
@Composable
fun ProfileScreen(
    onOpenStarred: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenMirrorSettings: () -> Unit,
    onOpenPermissionAudit: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenUpdateCheck: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenActivity: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenOrg: () -> Unit = {},
    onOpenGists: () -> Unit = {},
    viewModel: ProfileViewModel = koinViewModel(),
) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val frost = LocalFrostColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    // 文案必须在 composable 上下文里取：stringResource 不能在 LaunchedEffect 里调用。
    // 因此这里先把**语义消息**存进 state，再在组合期解析成文案。
    var pendingMessage by remember { mutableStateOf<ProfileMessage?>(null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ProfileEvent.ShowMessage -> pendingMessage = event.message
            }
        }
    }

    val messageText = pendingMessage?.asText()
    LaunchedEffect(messageText) {
        val text = messageText
        if (text != null) {
            snackbarHostState.showSnackbar(text)
            pendingMessage = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 标题由外壳的 Frost 通栏绘制（本页在 AppScaffold 里已登记 title）。
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(FrostDimens.PagePadding)) {
            Spacer(Modifier.height(4.dp))

            if (profile == null) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                ProfileHeader(profile = profile!!)
            }

            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.profile_section_features), style = MaterialTheme.typography.titleMedium, color = frost.textPrimary)
            Spacer(Modifier.height(8.dp))

            FrostCard {
                FullWidthButton(
                    text = stringResource(R.string.profile_entry_starred),
                    onClick = onOpenStarred,
                    contentDescription = stringResource(R.string.profile_entry_starred_desc),
                )
                HorizontalDivider()
                FullWidthButton(
                    text = stringResource(R.string.profile_entry_activity),
                    onClick = onOpenActivity,
                    contentDescription = stringResource(R.string.profile_entry_activity_desc),
                )
                HorizontalDivider()
                FullWidthButton(
                    text = stringResource(R.string.profile_entry_gists),
                    onClick = onOpenGists,
                    contentDescription = stringResource(R.string.profile_entry_gists_desc),
                )
                HorizontalDivider()
                FullWidthButton(
                    text = stringResource(R.string.profile_entry_org),
                    onClick = onOpenOrg,
                    contentDescription = stringResource(R.string.profile_entry_org_desc),
                )
                HorizontalDivider()
                FullWidthButton(
                    text = stringResource(R.string.profile_entry_library),
                    onClick = onOpenLibrary,
                    contentDescription = stringResource(R.string.profile_entry_library_desc),
                )
                HorizontalDivider()
                FullWidthButton(
                    text = stringResource(R.string.profile_entry_notifications),
                    onClick = onOpenNotifications,
                    contentDescription = stringResource(R.string.profile_entry_notifications_desc),
                )
                HorizontalDivider()
                FullWidthButton(text = stringResource(R.string.profile_entry_downloads), onClick = onOpenDownloads)
                HorizontalDivider()
                FullWidthButton(text = stringResource(R.string.profile_entry_mirror), onClick = onOpenMirrorSettings)
                HorizontalDivider()
                FullWidthButton(
                    text = stringResource(R.string.profile_entry_settings),
                    onClick = onOpenSettings,
                    contentDescription = stringResource(R.string.profile_entry_settings_desc),
                )
                HorizontalDivider()
                FullWidthButton(
                    text = stringResource(R.string.profile_entry_permission),
                    onClick = onOpenPermissionAudit,
                    contentDescription = stringResource(R.string.profile_entry_permission_desc),
                )
                HorizontalDivider()
                FullWidthButton(
                    text = stringResource(R.string.profile_entry_update),
                    onClick = onOpenUpdateCheck,
                    contentDescription = stringResource(R.string.profile_entry_update_desc),
                )
                HorizontalDivider()
                // v0.12.0 N9：贡献热力图仅 GraphQL contributionsCollection 提供，
                // fine-grained PAT 不支持 GraphQL（官方明示）；诚实降级为跳网页，不臆造数据。
                val profileUrl = profile?.htmlUrl?.ifBlank { "https://github.com/${profile?.login.orEmpty()}" } ?: "https://github.com"
                FullWidthButton(
                    text = stringResource(R.string.profile_entry_heatmap),
                    contentDescription = stringResource(R.string.profile_entry_heatmap_desc),
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(profileUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                )
                Text(
                    stringResource(R.string.profile_heatmap_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = frost.textTertiary,
                )
            }

            Spacer(Modifier.height(24.dp))
            OutlinedButton(
                onClick = viewModel::signOut,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = frost.danger),
            ) {
                Text(stringResource(R.string.profile_sign_out))
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun ProfileHeader(profile: UserProfile) {
    val frost = LocalFrostColors.current
    // 头像/昵称横排：原来是垂直居中堆叠 + 72dp 头像 + 一堆各占一行的副信息，
    // 单张卡片长到 300dp 以上，一屏只能看到一个"我的"。
    FrostCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(52.dp).clip(CircleShape),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    // 首字母在底层：头像为空或加载失败时自然露出来，无需另做错误态。
                    // 原先这里**只有**这个字母，没有任何图片加载代码，所以头像永远是个字母。
                    Text(
                        text =
                            profile.name
                                ?.firstOrNull()
                                ?.uppercaseChar()
                                ?.toString()
                                ?: profile.login
                                    .firstOrNull()
                                    ?.uppercaseChar()
                                    ?.toString()
                                    .orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    profile.avatarUrl?.takeIf { it.isNotBlank() }?.let { url ->
                        // avatars.githubusercontent.com 与 api.github.com 不同域，
                        // 不走镜像改写，直连即可（Coil 自带磁盘缓存）。
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            }
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = profile.name ?: profile.login,
                    style = MaterialTheme.typography.titleMedium,
                    color = frost.textPrimary,
                )
                Text(
                    text = "@${profile.login}",
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textTertiary,
                )
                profile.bio?.takeIf { it.isNotBlank() }?.let { bio ->
                    Text(
                        text = bio,
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.textSecondary,
                    )
                }
                // company / location / 个人网站 / 创建时间合并成一条元信息，
                // 原来这四项各占一行，四行小字只为说明"这个人是谁"。
                val meta =
                    listOfNotNull(
                        profile.company,
                        profile.location,
                        profile.blog?.takeIf { it.isNotBlank() },
                        profile.createdAt?.take(10),
                    ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.textTertiary,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider()
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            StatItem(value = profile.publicRepos, label = stringResource(R.string.stat_repos))
            StatItem(value = profile.followers, label = stringResource(R.string.stat_followers))
            StatItem(value = profile.following, label = stringResource(R.string.stat_following))
            StatItem(value = profile.publicGists, label = "Gist")
        }
    }
}

@Composable
private fun StatItem(
    value: Int,
    label: String,
) {
    val frost = LocalFrostColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value.toString(), style = MaterialTheme.typography.titleMedium, color = frost.textPrimary)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = frost.textTertiary)
    }
}

/**
 * 整行入口按钮。
 *
 * [contentDescription]：TalkBack 朗读用的**纯文字**描述——
 * 按钮文本里带 emoji，直接念会读成"白黑星 星标仓库"，因此这里显式覆盖语义。
 */
@Composable
private fun FullWidthButton(
    text: String,
    onClick: () -> Unit,
    contentDescription: String? = null,
) {
    val frost = LocalFrostColors.current
    // 参考稿的入口是「白底列表行 + 右侧箭头」：原实现用 Material Button 整行实心绿，
    // 十几个入口叠在一起就是一片绿胶囊，既压过内容也分不清主次。
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 15.dp)
                .semantics {
                    contentDescription?.let { this.contentDescription = it }
                },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = frost.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(text = "›", fontSize = 20.sp, color = frost.textTertiary)
    }
}

/**
 * 语义消息 → 文案（界面层负责"怎么说"）。
 */
@Composable
private fun ProfileMessage.asText(): String =
    when (this) {
        is ProfileMessage.Error ->
            when (kind) {
                ProfileErrorKind.UNAUTHORIZED -> stringResource(R.string.error_unauthorized)
                ProfileErrorKind.RATE_LIMITED -> stringResource(R.string.error_rate_limited)
                ProfileErrorKind.NOT_FOUND -> stringResource(R.string.error_not_found)
                ProfileErrorKind.NETWORK -> stringResource(R.string.error_network, detail.orEmpty())
                ProfileErrorKind.HTTP -> stringResource(R.string.error_http, code ?: 0)
                ProfileErrorKind.UNKNOWN -> stringResource(R.string.error_unknown_detail, detail.orEmpty())
            }
    }
