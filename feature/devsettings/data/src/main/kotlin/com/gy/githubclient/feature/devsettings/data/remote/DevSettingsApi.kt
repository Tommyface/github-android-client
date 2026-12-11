/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.data.remote

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.data.network.GitHubJson
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.core.mutation.MutationSpec
import com.gy.githubclient.feature.devsettings.domain.model.AppInstallation
import com.gy.githubclient.feature.devsettings.domain.model.GpgKey
import com.gy.githubclient.feature.devsettings.domain.model.SshKey
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * Developer settings 的 REST 端点封装。
 *
 * 端点与文档：
 *  - `GET    /user/keys`            列出 SSH 公钥
 *  - `DELETE /user/keys/{id}`       删除 SSH 公钥（幂等，删两次第二次 404）
 *  - `GET    /user/gpg_keys`        列出 GPG 公钥
 *  - `DELETE /user/gpg_keys/{id}`   删除 GPG 公钥
 *  - `GET    /user/installations`   列出当前用户已安装的 GitHub App
 */
class DevSettingsApi(
    private val api: GitHubApiClient,
) {
    suspend fun listSshKeys(): NetworkResult<List<SshKey>> =
        api.request(path = "/user/keys") { response ->
            GitHubJson
                .decode(
                    ListSerializer(SshKeyDto.serializer()),
                    response.bodyAsText(),
                ).map { it.toDomain() }
        }

    suspend fun deleteSshKey(keyId: Long): MutationResult<Unit> =
        api.mutate(
            spec = MutationSpec(action = "devsettings.ssh_key.delete", target = "/user/keys/$keyId", dangerous = true),
            method = HttpMethod.Delete,
            path = "/user/keys/$keyId",
        ) { }

    suspend fun listGpgKeys(): NetworkResult<List<GpgKey>> =
        api.request(path = "/user/gpg_keys") { response ->
            GitHubJson
                .decode(
                    ListSerializer(GpgKeyDto.serializer()),
                    response.bodyAsText(),
                ).map { it.toDomain() }
        }

    suspend fun deleteGpgKey(keyId: Long): MutationResult<Unit> =
        api.mutate(
            spec = MutationSpec(action = "devsettings.gpg_key.delete", target = "/user/gpg_keys/$keyId", dangerous = true),
            method = HttpMethod.Delete,
            path = "/user/gpg_keys/$keyId",
        ) { }

    suspend fun listInstallations(): NetworkResult<List<AppInstallation>> =
        api.request(path = "/user/installations") { response ->
            GitHubJson
                .decode(InstallationsDto.serializer(), response.bodyAsText())
                .installations
                .map { it.toDomain() }
        }
}

@Serializable
private data class SshKeyDto(
    val id: Long,
    val title: String = "",
    val key: String = "",
    @SerialName("created_at") val createdAt: String? = null,
) {
    fun toDomain() = SshKey(id = id, title = title, publicKey = key, createdAt = createdAt)
}

@Serializable
private data class GpgKeyDto(
    val id: Long,
    @SerialName("key_id") val keyId: String = "",
    val name: String? = null,
    val emails: List<GpgEmailDto> = emptyList(),
    @SerialName("created_at") val createdAt: String? = null,
) {
    fun toDomain() =
        GpgKey(
            id = id,
            keyId = keyId,
            name = name,
            emails = emails.mapNotNull { it.email },
            createdAt = createdAt,
        )
}

@Serializable
private data class GpgEmailDto(
    val email: String? = null,
)

@Serializable
private data class InstallationsDto(
    @SerialName("total_count") val totalCount: Int = 0,
    val installations: List<InstallationDto> = emptyList(),
)

@Serializable
private data class InstallationDto(
    val id: Long,
    @SerialName("app_slug") val appSlug: String = "",
    val account: AccountDto? = null,
    @SerialName("repository_selection") val repositorySelection: String = "all",
) {
    fun toDomain() =
        AppInstallation(
            id = id,
            appSlug = appSlug,
            accountLogin = account?.login.orEmpty(),
            repositorySelection = repositorySelection,
        )
}

@Serializable
private data class AccountDto(
    val login: String = "",
)
