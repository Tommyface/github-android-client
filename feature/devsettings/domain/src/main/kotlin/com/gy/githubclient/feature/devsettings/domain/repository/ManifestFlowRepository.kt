/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.repository

import com.gy.githubclient.feature.devsettings.domain.manifest.CreatedApp
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestCallbackOutcome
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestExchangeResult

/**
 * GitHub App Manifest Flow 的落地接口。
 *
 * 之所以要绕道一个本机回环端口：manifest 只能通过浏览器 form POST 提交，
 * 而 `app-manifests/{code}/conversions` 是免认证端点，code 必须由设备的 HTTP 回调接住。
 * 这条链路已在 v0.21.20 之后实测通过（GitHub 接受 `http://127.0.0.1:<port>` 作为 redirect_url）。
 */
interface ManifestFlowRepository {
    /** 从候选端口里绑一个可用的回环端口，返回实际端口；全部失败返回 null。 */
    fun bindCallbackPort(): Int?

    /** 关闭回环 server（用户取消或页面销毁时必须调用，否则端口一直被占）。 */
    fun releaseCallback()

    /**
     * 阻塞等待 GitHub 回调，直到拿到 code、超时或被 [releaseCallback] 打断。
     * 调用方负责放到 IO 线程。
     */
    suspend fun awaitCallback(
        expectedState: String,
        timeoutMillis: Long,
    ): ManifestCallbackOutcome

    /** 用 code 换取 App 凭据，并把凭据写进加密存储。 */
    suspend fun exchangeCode(code: String): ManifestExchangeResult

    /** 本机已创建过的 App（只含可展示字段）。 */
    fun createdApps(): List<CreatedApp>

    /** 删除本机保存的 App 凭据；不会动 GitHub 上的 App 本体。 */
    fun deleteCreatedApp(appId: Long)
}
