/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation.snapshot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.gy.githubclient.core.domain.model.repo.RepoOwner
import com.gy.githubclient.core.domain.model.repo.Repository
import com.gy.githubclient.core.presentation.theme.GithubClientTheme
import com.gy.githubclient.core.presentation.theme.ThemeMode
import com.gy.githubclient.feature.repo.domain.model.IssueComment
import com.gy.githubclient.feature.repo.domain.model.IssueDetail
import com.gy.githubclient.feature.repo.presentation.IssueDetailView
import com.gy.githubclient.feature.repo.presentation.RepoInfoCard
import com.gy.githubclient.feature.repo.presentation.TranslationUiState.Idle
import org.junit.Rule
import org.junit.Test

/**
 * 仓库详情 / Issue 详情 Paparazzi 快照（视觉回归试点 5 屏之二）。
 *
 * RepoDetailScreen 路由依赖 Koin ViewModel；试点取其内部静态片段
 * RepoInfoCard（仓库概览）与 IssueDetailView（Issue / PR 详情，含评论时间线）。
 */
class RepoDetailSnapshotTest {
    @get:Rule
    val paparazzi =
        Paparazzi(
            deviceConfig = DeviceConfig.PIXEL_5,
            theme = "android:Theme.Material.Light.NoActionBar",
        )

    private fun sampleRepo() =
        Repository(
            id = 1L,
            name = "GithubAndroidClient",
            fullName = "gy/GithubAndroidClient",
            owner = RepoOwner(login = "gy", avatarUrl = null, htmlUrl = "https://github.com/gy"),
            description = "安卓 GitHub 客户端",
            htmlUrl = "https://github.com/gy/GithubAndroidClient",
            isPrivate = false,
            isFork = false,
            isArchived = false,
            defaultBranch = "main",
            language = "Kotlin",
            stargazersCount = 42,
            forksCount = 7,
            openIssuesCount = 3,
            updatedAt = "2026-12-01T08:00:00Z",
        )

    @Test
    fun repoInfoCard() {
        paparazzi.snapshot {
            GithubClientTheme(themeMode = ThemeMode.LIGHT) {
                Surface(Modifier.fillMaxWidth()) {
                    RepoInfoCard(sampleRepo())
                }
            }
        }
    }

    @Test
    fun issueDetailOpenWithComments() {
        paparazzi.snapshot {
            GithubClientTheme(themeMode = ThemeMode.LIGHT) {
                Surface(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        IssueDetailView(
                            detail =
                                IssueDetail(
                                    number = 128,
                                    title = "下载 APK 后无法安装",
                                    state = "open",
                                    isPullRequest = false,
                                    author = "someone",
                                    body = "在 Pixel 5 上下载 v1.2.0 的 APK，点击安装后无响应。\n\n复现步骤：\n1. 打开发现页\n2. 下载最新 release",
                                    htmlUrl = "https://github.com/gy/GithubAndroidClient/issues/128",
                                    comments =
                                        listOf(
                                            IssueComment(
                                                author = "gy",
                                                body = "收到，已定位为 FileProvider 路径问题，本周修复。",
                                                createdAt = "2026-11-30T10:00:00Z",
                                            ),
                                        ),
                                ),
                            translation = Idle,
                            onTranslate = {},
                            onShowOriginal = {},
                            onClose = {},
                            onComment = {},
                            onRequestCloseIssue = {},
                            onReopenIssue = {},
                            onRequestMerge = {},
                        )
                    }
                }
            }
        }
    }
}
