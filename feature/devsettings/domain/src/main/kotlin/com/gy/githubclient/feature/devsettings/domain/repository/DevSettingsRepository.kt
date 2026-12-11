/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.repository

import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.devsettings.domain.model.AppInstallation
import com.gy.githubclient.feature.devsettings.domain.model.GpgKey
import com.gy.githubclient.feature.devsettings.domain.model.InstalledRepo
import com.gy.githubclient.feature.devsettings.domain.model.SshKey

/**
 * 开发者设置仓库：只做 GitHub 有公开 REST 端点的那部分。
 *
 * 明确不做（无 API，只能网页）：细粒度/经典 PAT 的创建与列举、OAuth App 的增删改。
 */
interface DevSettingsRepository {
    suspend fun listSshKeys(): NetworkResult<List<SshKey>>

    suspend fun addSshKey(
        title: String,
        key: String,
    ): MutationResult<SshKey>

    suspend fun deleteSshKey(keyId: Long): MutationResult<Unit>

    suspend fun listGpgKeys(): NetworkResult<List<GpgKey>>

    suspend fun addGpgKey(armoredPublicKey: String): MutationResult<GpgKey>

    suspend fun deleteGpgKey(keyId: Long): MutationResult<Unit>

    suspend fun listInstallations(): NetworkResult<List<AppInstallation>>

    /** 某个安装可访问的仓库列表。 */
    suspend fun listInstallationRepos(installationId: Long): NetworkResult<List<InstalledRepo>>

    /** 把单个仓库从安装里移除（仅对 `repository_selection=selected` 的安装有效）。 */
    suspend fun removeInstallationRepo(
        installationId: Long,
        repoId: Long,
    ): MutationResult<Unit>
}
