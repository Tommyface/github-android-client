/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/** 账号管理语义消息 → 用户可读文案（Compose 上下文内取资源）。 */
@Composable
fun AccountMessage.asText(): String =
    when (this) {
        is AccountMessage.Switched -> stringResource(R.string.account_switched, login)
        is AccountMessage.ActiveRemoved -> stringResource(R.string.account_active_removed, login)
        else -> removalText()
    }

/** 移除/降级类文案；拆出以控主 when 复杂度（detekt ≤15）。 */
@Composable
private fun AccountMessage.removalText(): String =
    when (this) {
        is AccountMessage.Removed -> stringResource(R.string.account_removed, login)
        AccountMessage.SignedOut -> stringResource(R.string.account_signed_out)
        AccountMessage.NotFound -> stringResource(R.string.account_not_found)
        else -> ""
    }
