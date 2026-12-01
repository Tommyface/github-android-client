/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation.snapshot

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.gy.githubclient.core.presentation.theme.GithubClientTheme
import com.gy.githubclient.core.presentation.theme.ThemeMode
import com.gy.githubclient.feature.auth.presentation.DeviceFlowUiState.AwaitingAuthorization
import com.gy.githubclient.feature.auth.presentation.OAuthDeviceFlowCard
import org.junit.Rule
import org.junit.Test

/**
 * 登录页 Paparazzi 快照（视觉回归试点 5 屏之一）。
 *
 * LoginScreen 路由依赖 Koin ViewModel；试点取其核心静态片段 OAuthDeviceFlowCard，
 * 覆盖最有代表性的「已获取授权码、等待用户授权」状态。
 */
class LoginDeviceFlowCardSnapshotTest {
    @get:Rule
    val paparazzi =
        Paparazzi(
            deviceConfig = DeviceConfig.PIXEL_5,
            theme = "android:Theme.Material.Light.NoActionBar",
        )

    @Test
    fun deviceFlowCardAwaitingAuthorization() {
        paparazzi.snapshot {
            GithubClientTheme(themeMode = ThemeMode.LIGHT) {
                Surface(Modifier.padding(16.dp)) {
                    OAuthDeviceFlowCard(
                        deviceFlow =
                            AwaitingAuthorization(
                                userCode = "ABCD-1234",
                                verificationUri = "https://github.com/login/device",
                                expiresAtMillis = 1_800_000L,
                            ),
                        onStart = {},
                        onCancel = {},
                    )
                }
            }
        }
    }
}
