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
import com.gy.githubclient.feature.devsettings.domain.model.InstalledRepo
import com.gy.githubclient.feature.devsettings.domain.model.RepoCandidate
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

    /** 新增 SSH 公钥：同一把公钥重复添加会 422，因此标记为非幂等，不自动重试。 */
    suspend fun addSshKey(
        title: String,
        key: String,
    ): MutationResult<SshKey> {
        val request = AddSshKeyRequest(title = title, key = key)
        return api.mutate(
            spec = MutationSpec(action = "devsettings.ssh_key.add", target = "/user/keys", idempotent = false),
            method = HttpMethod.Post,
            path = "/user/keys",
            body = GitHubJson.instance.encodeToString(AddSshKeyRequest.serializer(), request),
        ) { response ->
            GitHubJson.decode(SshKeyDto.serializer(), response.bodyAsText()).toDomain()
        }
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

    /** 新增 GPG 公钥：body 是 armored 文本，重复添加同样 422，非幂等。 */
    suspend fun addGpgKey(armoredPublicKey: String): MutationResult<GpgKey> {
        val request = AddGpgKeyRequest(armoredPublicKey = armoredPublicKey)
        return api.mutate(
            spec = MutationSpec(action = "devsettings.gpg_key.add", target = "/user/gpg_keys", idempotent = false),
            method = HttpMethod.Post,
            path = "/user/gpg_keys",
            body = GitHubJson.instance.encodeToString(AddGpgKeyRequest.serializer(), request),
        ) { response ->
            GitHubJson.decode(GpgKeyDto.serializer(), response.bodyAsText()).toDomain()
        }
    }

    suspend fun deleteGpgKey(keyId: Long): MutationResult<Unit> =
        api.mutate(
            spec = MutationSpec(action = "devsettings.gpg_key.delete", target = "/user/gpg_keys/$keyId", dangerous = true),
            method = HttpMethod.Delete,
            path = "/user/gpg_keys/$keyId",
        ) { }

    /** 某个安装可访问的仓库。文档要求 Metadata(read)，安装列表本身自带的权限已覆盖。 */
    suspend fun listInstallationRepos(installationId: Long): NetworkResult<List<InstalledRepo>> =
        api.request(path = "/user/installations/$installationId/repositories") { response ->
            GitHubJson
                .decode(InstallationReposDto.serializer(), response.bodyAsText())
                .repositories
                .map { it.toDomain() }
        }

    /**
     * 把单个仓库从安装中移除。
     *
     * 仅对 `repository_selection=selected` 的安装有效，`all` 会返回 422——
     * 这个错误由服务端判定，客户端不做二次猜测。
     */
    suspend fun removeInstallationRepo(
        installationId: Long,
        repoId: Long,
    ): MutationResult<Unit> =
        api.mutate(
            spec =
                MutationSpec(
                    action = "devsettings.installation.repo.remove",
                    target = "/user/installations/$installationId/repositories/$repoId",
                    dangerous = true,
                ),
            method = HttpMethod.Delete,
            path = "/user/installations/$installationId/repositories/$repoId",
        ) { }

    /**
     * 把仓库加回安装（`PUT /user/installations/{id}/repositories/{repoId}`，成功 204）。
     *
     * fine-grained PAT 需要「GitHub App installation repository access: write」这个仓库权限，
     * 缺权限时 GitHub 返回 403，错误由服务端判定。
     */
    suspend fun addInstallationRepo(
        installationId: Long,
        repoId: Long,
    ): MutationResult<Unit> =
        api.mutate(
            spec =
                MutationSpec(
                    action = "devsettings.installation.repo.add",
                    target = "/user/installations/$installationId/repositories/$repoId",
                ),
            method = HttpMethod.Put,
            path = "/user/installations/$installationId/repositories/$repoId",
        ) { }

    /**
     * 用户可见的仓库（`GET /user/repos`）。
     *
     * GitHub 没有「未授权仓库」端点，只能拉全量再和已授权列表做差集；
     * 最多取 3 页（300 个），自用账号足够，避免一次点开仓库选择器打几十个请求。
     */
    suspend fun listUserRepos(): NetworkResult<List<RepoCandidate>> =
        when (
            val result =
                api.requestAllPages(path = "/user/repos?per_page=100&sort=updated", maxPages = 3) { response ->
                    GitHubJson
                        .decode(ListSerializer(UserRepoDto.serializer()), response.bodyAsText())
                        .map { it.toDomain() }
                }
        ) {
            is NetworkResult.Success -> NetworkResult.Success(result.data.items)
            is NetworkResult.Failure -> result
        }

    suspend fun listInstallations(): NetworkResult<List<AppInstallation>> =
        api.request(path = "/user/installations") { response ->
            GitHubJson
                .decode(InstallationsDto.serializer(), response.bodyAsText())
                .installations
                .map { it.toDomain() }
        }
}

@Serializable
private data class AddSshKeyRequest(
    val title: String,
    val key: String,
)

@Serializable
private data class AddGpgKeyRequest(
    @SerialName("armored_public_key") val armoredPublicKey: String,
)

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
    val permissions: Map<String, String> = emptyMap(),
) {
    fun toDomain() =
        AppInstallation(
            id = id,
            appSlug = appSlug,
            accountLogin = account?.login.orEmpty(),
            repositorySelection = repositorySelection,
            permissions = permissions,
        )
}

@Serializable
private data class InstallationReposDto(
    @SerialName("total_count") val totalCount: Int = 0,
    val repositories: List<InstallationRepoDto> = emptyList(),
)

@Serializable
private data class InstallationRepoDto(
    val id: Long,
    @SerialName("full_name") val fullName: String = "",
    @SerialName("private") val isPrivate: Boolean = false,
) {
    fun toDomain() = InstalledRepo(id = id, fullName = fullName, isPrivate = isPrivate)
}

@Serializable
private data class UserRepoDto(
    val id: Long,
    @SerialName("full_name") val fullName: String = "",
    @SerialName("private") val isPrivate: Boolean = false,
) {
    fun toDomain() = RepoCandidate(id = id, fullName = fullName, isPrivate = isPrivate)
}

@Serializable
private data class AccountDto(
    val login: String = "",
)
