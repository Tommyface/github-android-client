/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.usecase

import com.gy.githubclient.feature.devsettings.domain.repository.DevSettingsRepository

class ListSshKeysUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke() = repository.listSshKeys()
}

class AddSshKeyUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke(
        title: String,
        key: String,
    ) = repository.addSshKey(title = title, key = key)
}

class DeleteSshKeyUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke(keyId: Long) = repository.deleteSshKey(keyId)
}

class ListGpgKeysUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke() = repository.listGpgKeys()
}

class AddGpgKeyUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke(armoredPublicKey: String) = repository.addGpgKey(armoredPublicKey)
}

class DeleteGpgKeyUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke(keyId: Long) = repository.deleteGpgKey(keyId)
}

class ListInstallationReposUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke(installationId: Long) = repository.listInstallationRepos(installationId)
}

class RemoveInstallationRepoUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke(
        installationId: Long,
        repoId: Long,
    ) = repository.removeInstallationRepo(installationId = installationId, repoId = repoId)
}

class ListInstallationsUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke() = repository.listInstallations()
}

/** 把仓库加回某个安装。 */
class AddInstallationRepoUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke(
        installationId: Long,
        repoId: Long,
    ) = repository.addInstallationRepo(installationId = installationId, repoId = repoId)
}

/** 拉用户仓库作为「可加回」候选池，差集在表现层算（需要已授权列表）。 */
class ListUserReposUseCase(
    private val repository: DevSettingsRepository,
) {
    suspend operator fun invoke() = repository.listUserRepos()
}
