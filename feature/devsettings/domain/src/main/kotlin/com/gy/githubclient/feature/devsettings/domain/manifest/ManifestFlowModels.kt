/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.manifest

/** GitHub 回调带回的凭据代码，`code` 一次性且约 1 小时有效。 */
data class ManifestCallback(
    val code: String,
    val state: String,
)

/**
 * 本机保存的已创建 App。
 *
 * **刻意不含私钥与 client_secret**：私钥只留在加密存储里，绝不进 UI 状态、日志或快照，
 * 否则一次 Compose 状态转储就等于把凭据泄露到崩溃文件里。
 */
data class CreatedApp(
    val id: Long,
    val slug: String,
    val htmlUrl: String,
    val clientId: String,
    val createdAt: String? = null,
)

/** 失败原因枚举化：文案在表现层用字符串资源解析，域层不碰中文。 */
enum class ManifestFailure {
    PORT_UNAVAILABLE,
    CALLBACK_TIMEOUT,
    STATE_MISMATCH,
    AUTHORIZATION_DENIED,
    NETWORK,
    EXCHANGE_REJECTED,
    STORAGE,
    CANCELLED,
}

sealed interface ManifestCallbackOutcome {
    data class Received(
        val callback: ManifestCallback,
    ) : ManifestCallbackOutcome

    data object Timeout : ManifestCallbackOutcome

    data class Failed(
        val reason: ManifestFailure,
    ) : ManifestCallbackOutcome
}

sealed interface ManifestExchangeResult {
    data class Success(
        val app: CreatedApp,
    ) : ManifestExchangeResult

    data class Failure(
        val reason: ManifestFailure,
        val detail: String? = null,
    ) : ManifestExchangeResult
}

/** 一次流程的启动参数：绑到的端口、随机 state、给浏览器打开的地址。 */
data class ManifestLaunch(
    val state: String,
    val port: Int,
    val url: String,
)
