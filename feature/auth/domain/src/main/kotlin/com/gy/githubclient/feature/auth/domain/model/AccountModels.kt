/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.domain.model

/**
 * 多账号模型：账号列表里的一条公开画像。
 *
 * token 明文永不进入领域模型——只存在于加密存储（SecureTokenStore），
 * [isActive] 标记该账号是否为当前活跃账号（网络层 token 来源）。
 */
data class AccountProfile(
    val login: String,
    val displayName: String?,
    val avatarUrl: String?,
    val htmlUrl: String,
    val isActive: Boolean,
)

/** 切换活跃账号的结果（不含 token 等敏感信息）。 */
sealed interface AccountSwitchResult {
    data class Success(
        val login: String,
    ) : AccountSwitchResult

    data object AccountNotFound : AccountSwitchResult
}

/** 移除账号的结果；移除活跃账号时按降级策略切到下一个或回到登出态。 */
sealed interface AccountRemovalResult {
    /** 被移除的不是活跃账号，活跃账号不变。 */
    data object Removed : AccountRemovalResult

    /** 活跃账号被移除，已自动切换到下一个账号。 */
    data class ActiveRemovedSwitchedTo(
        val login: String,
    ) : AccountRemovalResult

    /** 最后一个账号被移除，回到登出态。 */
    data object SignedOut : AccountRemovalResult

    data object AccountNotFound : AccountRemovalResult
}
