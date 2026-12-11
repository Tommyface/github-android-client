/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.usecase

import com.gy.githubclient.feature.devsettings.domain.manifest.AppManifest
import com.gy.githubclient.feature.devsettings.domain.manifest.CreatedApp
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestCallbackOutcome
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestExchangeResult
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestFlowUrl
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestLaunch
import com.gy.githubclient.feature.devsettings.domain.repository.ManifestFlowRepository
import kotlin.random.Random

/**
 * 准备一次 manifest flow：先占端口（redirect_url 必须与真实监听端口一致），再拼浏览器地址。
 * 返回 null 表示候选端口全被占用。
 */
class PrepareManifestFlowUseCase(
    private val repository: ManifestFlowRepository,
) {
    operator fun invoke(
        appName: String,
        allowWrite: Boolean,
    ): ManifestLaunch? {
        val port = repository.bindCallbackPort() ?: return null
        val state = newState()
        val manifest =
            AppManifest(
                name = appName,
                homepageUrl = ManifestFlowUrl.homepageUrl(),
                redirectUrl = ManifestFlowUrl.callbackUrl(port),
                permissions = if (allowWrite) AppManifest.WRITE_PERMISSIONS else AppManifest.DEFAULT_PERMISSIONS,
            )
        return ManifestLaunch(state = state, port = port, url = ManifestFlowUrl.launchUrl(state, manifest))
    }

    /** state 只用于防伪造回调，16 字节随机数的十六进制足够，且天然是 URL 安全字符。 */
    private fun newState(): String {
        val bytes = Random.nextBytes(16)
        return bytes.joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }
}

class AwaitManifestCallbackUseCase(
    private val repository: ManifestFlowRepository,
) {
    suspend operator fun invoke(
        state: String,
        timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    ): ManifestCallbackOutcome = repository.awaitCallback(expectedState = state, timeoutMillis = timeoutMillis)

    companion object {
        /** 用户要在浏览器里点创建、可能还要登录，5 分钟偏紧，给 10 分钟。 */
        const val DEFAULT_TIMEOUT_MILLIS: Long = 10 * 60 * 1000L
    }
}

class ExchangeManifestCodeUseCase(
    private val repository: ManifestFlowRepository,
) {
    suspend operator fun invoke(code: String): ManifestExchangeResult = repository.exchangeCode(code)
}

class ReleaseManifestCallbackUseCase(
    private val repository: ManifestFlowRepository,
) {
    operator fun invoke() = repository.releaseCallback()
}

class ListCreatedAppsUseCase(
    private val repository: ManifestFlowRepository,
) {
    operator fun invoke(): List<CreatedApp> = repository.createdApps()
}

class DeleteCreatedAppUseCase(
    private val repository: ManifestFlowRepository,
) {
    operator fun invoke(appId: Long) = repository.deleteCreatedApp(appId)
}
