/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.data

import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.devsettings.data.remote.DevSettingsApi
import com.gy.githubclient.feature.devsettings.domain.model.AppInstallation
import com.gy.githubclient.feature.devsettings.domain.model.GpgKey
import com.gy.githubclient.feature.devsettings.domain.model.RepoCandidate
import com.gy.githubclient.feature.devsettings.domain.model.SshKey
import com.gy.githubclient.feature.devsettings.domain.repository.DevSettingsRepository

class DevSettingsRepositoryImpl(
    private val api: DevSettingsApi,
) : DevSettingsRepository {
    override suspend fun listSshKeys(): NetworkResult<List<SshKey>> =
        api.listSshKeys()

    override suspend fun addSshKey(
        title: String,
        key: String,
    ) = api.addSshKey(title = title, key = key)

    override suspend fun deleteSshKey(keyId: Long) = api.deleteSshKey(keyId)

    override suspend fun listGpgKeys(): NetworkResult<List<GpgKey>> =
        api.listGpgKeys()

    override suspend fun addGpgKey(armoredPublicKey: String) = api.addGpgKey(armoredPublicKey)

    override suspend fun deleteGpgKey(keyId: Long) = api.deleteGpgKey(keyId)

    override suspend fun listInstallationRepos(installationId: Long) = api.listInstallationRepos(installationId)

    override suspend fun removeInstallationRepo(
        installationId: Long,
        repoId: Long,
    ) = api.removeInstallationRepo(installationId = installationId, repoId = repoId)

    override suspend fun listInstallations(): NetworkResult<List<AppInstallation>> =
        api.listInstallations()

    override suspend fun addInstallationRepo(
        installationId: Long,
        repoId: Long,
    ) = api.addInstallationRepo(installationId = installationId, repoId = repoId)

    override suspend fun listUserRepos(): NetworkResult<List<RepoCandidate>> = api.listUserRepos()
}
