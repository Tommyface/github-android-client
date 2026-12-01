/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.snapshot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.gy.githubclient.core.presentation.theme.GithubClientTheme
import com.gy.githubclient.core.presentation.theme.ThemeMode
import com.gy.githubclient.update.NewVersionCard
import com.gy.githubclient.update.NewVersionCardState
import com.gy.githubclient.update.PrereleaseSwitch
import com.gy.githubclient.update.UpdateCheckUiState
import com.gy.githubclient.update.UpdateStateCapsules
import org.junit.Rule
import org.junit.Test

/**
 * 检查更新页 Paparazzi 快照（视觉回归试点 5 屏之一）。
 *
 * UpdateCheckScreen 的 ViewModel 依赖 Context + DownloadManager + UpdateCoordinator，
 * 不适合在纯 JVM 快照里构造；改用其静态状态片段组合还原页面主体：
 * 状态胶囊 + 预发布开关 + 新版本卡片。
 */
class UpdateCheckSnapshotTest {
    @get:Rule
    val paparazzi =
        Paparazzi(
            deviceConfig = DeviceConfig.PIXEL_5,
            theme = "android:Theme.Material.Light.NoActionBar",
        )

    @Test
    fun updateCheckIdleState() {
        paparazzi.snapshot {
            GithubClientTheme(themeMode = ThemeMode.LIGHT) {
                Surface(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        UpdateStateCapsules(UpdateCheckUiState.Idle)
                        Spacer(Modifier.height(12.dp))
                        PrereleaseSwitch(checked = false, onChange = {})
                        Spacer(Modifier.height(12.dp))
                        NewVersionCard(
                            state =
                                NewVersionCardState(
                                    tagName = "v1.2.3",
                                    sizeBytes = 18_432_512L,
                                    sha256 = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90",
                                    forced = false,
                                    reason = "修复 Issue 评论无法发送",
                                ),
                            onDownload = {},
                            onSkip = {},
                        )
                    }
                }
            }
        }
    }
}
