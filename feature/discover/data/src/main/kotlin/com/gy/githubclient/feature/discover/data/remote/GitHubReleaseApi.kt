/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.data.remote

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.data.network.GitHubJson
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.core.mutation.MutationSpec
import com.gy.githubclient.feature.discover.domain.model.CreatedRelease
import com.gy.githubclient.feature.discover.domain.model.ReleaseAttachment
import com.gy.githubclient.feature.discover.domain.model.ReleaseInfo
import com.gy.githubclient.feature.discover.domain.model.TagInfo
import com.gy.githubclient.feature.discover.domain.model.UploadedAsset
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPath
import kotlinx.serialization.builtins.ListSerializer

/**
 * Release REST API：仅解析统一网络层返回的响应。
 * 认证、限流退避、错误映射全部由 [GitHubApiClient] 处理。
 */
class GitHubReleaseApi(
    private val client: GitHubApiClient,
) {
    /** 拉取某仓库最新稳定 Release；无 Release 时 GitHub 返回 404。 */
    suspend fun latestRelease(
        owner: String,
        name: String,
    ): NetworkResult<ReleaseInfo> =
        client.request(
            path = "/repos/${owner.encodeURLPath()}/${name.encodeURLPath()}/releases/latest",
            mapper = { response: HttpResponse ->
                GitHubJson.decode(ReleaseDto.serializer(), response.bodyAsText()).toDomain()
            },
        )

    /**
     * 拉取任意仓库的多版本 Release 列表（v0.8.0 M14）。
     * GET /repos/{owner}/{repo}/releases：按发布时间倒序，含 draft/prerelease 由调用方过滤。
     * 每页条数客户端固定，不解析 Link header（首屏足够，翻页由 UI 页码驱动）。
     */
    suspend fun listReleases(
        owner: String,
        name: String,
        page: Int,
        perPage: Int,
    ): NetworkResult<List<ReleaseInfo>> =
        client.request(
            path =
                "/repos/${owner.encodeURLPath()}/${name.encodeURLPath()}/releases" +
                    "?per_page=$perPage&page=$page",
            mapper = { response: HttpResponse ->
                GitHubJson
                    .decode(ListSerializer(ReleaseDto.serializer()), response.bodyAsText())
                    .map { it.toDomain() }
            },
        )

    /** 拉取任意仓库的 Git Tag 列表（v0.8.0 M14）。GET /repos/{owner}/{repo}/tags。 */
    suspend fun listTags(
        owner: String,
        name: String,
        perPage: Int,
    ): NetworkResult<List<TagInfo>> =
        client.request(
            path = "/repos/${owner.encodeURLPath()}/${name.encodeURLPath()}/tags?per_page=$perPage",
            mapper = { response: HttpResponse ->
                GitHubJson.decode(ListSerializer(TagDto.serializer()), response.bodyAsText()).map { it.toDomain() }
            },
        )

    /**
     * 创建 Release（3.3）。POST /repos/{o}/{r}/releases。
     *
     * 走 mutation 统一信封：不可幂等（失败不自动重试，避免重复发布）、非危险操作。
     * tag 必填；title / body / prerelease 可选。
     */
    @Suppress("LongParameterList")
    suspend fun createRelease(
        owner: String,
        name: String,
        tag: String,
        title: String?,
        body: String?,
        prerelease: Boolean,
    ): MutationResult<CreatedRelease> {
        val payload =
            buildString {
                append("{\"tag_name\":${tag.asJsonString()}}")
                title?.let { insert(length - 1, ",\"name\":${it.asJsonString()}") }
                body?.let { insert(length - 1, ",\"body\":${it.asJsonString()}") }
                if (prerelease) insert(length - 1, ",\"prerelease\":true")
            }
        return client.mutate(
            spec =
                MutationSpec(
                    action = "release.create",
                    target = "$owner/$name",
                    idempotent = false,
                    dangerous = false,
                ),
            method = HttpMethod.Post,
            path = "/repos/${owner.encodeURLPath()}/${name.encodeURLPath()}/releases",
            body = payload,
        ) { response -> response.createdRelease() }
    }

    /**
     * 给已创建的 Release 上传附件（B4）。POST /repos/{o}/{r}/releases/{id}/assets?name=…
     *
     * GitHub 的资产上传接口只接受**裸字节流**（不是 multipart），文件名走 query。
     * 同名资产重复上传会 422，因此不可幂等：失败不自动重试，避免重复占用带宽。
     */
    suspend fun uploadReleaseAsset(
        owner: String,
        name: String,
        releaseId: Long,
        attachment: ReleaseAttachment,
    ): MutationResult<UploadedAsset> =
        client.mutateBinary(
            spec =
                MutationSpec(
                    action = "release.upload_asset",
                    target = "$owner/$name",
                    idempotent = false,
                    dangerous = false,
                ),
            path =
                "/repos/${owner.encodeURLPath()}/${name.encodeURLPath()}/releases/$releaseId/assets" +
                    "?name=${attachment.fileName.encodeURLParameter()}",
            body = attachment.content,
            contentType = attachment.contentType.toUploadContentType(),
        ) { response -> response.uploadedAsset() }
}

/** 浏览器/系统给出的大小写混杂 MIME → Ktor ContentType；非法值回落二进制流。 */
internal fun String.toUploadContentType(): ContentType =
    runCatching { ContentType.parse(this) }
        .getOrElse { ContentType.Application.OctetStream }

/** 最小 JSON 字符串转义（只处理引号、反斜杠与控制字符）。 */
internal fun String.asJsonString(): String {
    val escaped =
        this
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    return "\"$escaped\""
}

/** 从响应体解析创建 Release 的结果（容错：字段缺失时给占位）。 */
private suspend fun HttpResponse.createdRelease(): CreatedRelease {
    val text = runCatching { bodyAsText() }.getOrDefault("")
    // id 从 upload_url 里取（…/releases/123/assets{?name,label}）：
    // 顶层 "id" 字段与 assets 数组里的 "id" 同名，按 upload_url 定位不会串。
    val id =
        Regex("/releases/(\\d+)/assets")
            .find(text)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull()
            ?: 0L
    val tagName =
        Regex("\"tag_name\"\\s*:\\s*\"([^\"]+)\"")
            .find(text)
            ?.groupValues
            ?.get(1)
            .orEmpty()
    val htmlUrl =
        Regex("\"html_url\"\\s*:\\s*\"([^\"]+)\"")
            .find(text)
            ?.groupValues
            ?.get(1)
            .orEmpty()
    val isPrerelease = Regex("\"prerelease\"\\s*:\\s*(true|false)").find(text)?.groupValues?.get(1) == "true"
    return CreatedRelease(id = id, tagName = tagName, htmlUrl = htmlUrl, isPrerelease = isPrerelease)
}

/** 从上传回执解析资产信息（容错：字段缺失时给占位）。 */
private suspend fun HttpResponse.uploadedAsset(): UploadedAsset {
    val text = runCatching { bodyAsText() }.getOrDefault("")
    val name =
        Regex("\"name\"\\s*:\\s*\"([^\"]*)\"")
            .find(text)
            ?.groupValues
            ?.get(1)
            .orEmpty()
    val size =
        Regex("\"size\"\\s*:\\s*(\\d+)")
            .find(text)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull()
            ?: 0L
    val url =
        Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]*)\"")
            .find(text)
            ?.groupValues
            ?.get(1)
            .orEmpty()
    return UploadedAsset(name = name, sizeBytes = size, downloadUrl = url)
}
