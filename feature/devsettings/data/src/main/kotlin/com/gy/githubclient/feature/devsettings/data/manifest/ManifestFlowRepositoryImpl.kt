/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.data.manifest

import com.gy.githubclient.feature.devsettings.domain.manifest.CreatedApp
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestCallbackOutcome
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestExchangeResult
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestFailure
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestFlowUrl
import com.gy.githubclient.feature.devsettings.domain.repository.ManifestFlowRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class ManifestFlowRepositoryImpl(
    private val server: LoopbackCallbackServer,
    private val conversions: ManifestConversionsApi,
    private val vault: AppCredentialVault,
) : ManifestFlowRepository {
    override fun bindCallbackPort(): Int? = server.bind(ManifestFlowUrl.PORT_CANDIDATES)

    override fun releaseCallback() = server.close()

    override suspend fun awaitCallback(
        expectedState: String,
        timeoutMillis: Long,
    ): ManifestCallbackOutcome =
        withContext(Dispatchers.IO) {
            server.await(expectedState = expectedState, timeoutMillis = timeoutMillis)
        }

    override suspend fun exchangeCode(code: String): ManifestExchangeResult {
        val result = conversions.convert(code)
        val app = result.app
        val secret = result.clientSecret
        val pem = result.privateKeyPem
        if (app == null || secret.isNullOrEmpty() || pem.isNullOrEmpty()) {
            val reason = if (result.httpStatus == 0) ManifestFailure.NETWORK else ManifestFailure.EXCHANGE_REJECTED
            return ManifestExchangeResult.Failure(reason = reason, detail = result.errorMessage)
        }
        val saved =
            runCatching {
                vault.save(app = app, clientSecret = secret, privateKeyPem = pem)
            }
        return if (saved.isSuccess) {
            ManifestExchangeResult.Success(app = app)
        } else {
            ManifestExchangeResult.Failure(reason = ManifestFailure.STORAGE)
        }
    }

    override fun createdApps(): List<CreatedApp> = vault.summaries()

    override fun deleteCreatedApp(appId: Long) = vault.delete(appId)
}
