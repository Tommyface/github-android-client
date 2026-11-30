/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data.remote

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.core.mutation.MutationSpec
import com.gy.githubclient.feature.repo.domain.model.CreatedIssue
import com.gy.githubclient.feature.repo.domain.model.CreatedRepository
import com.gy.githubclient.feature.repo.domain.model.MergeMethod
import com.gy.githubclient.feature.repo.domain.model.MergePullRequestResult
import com.gy.githubclient.feature.repo.domain.model.UploadTarget
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod

/**
 * 仓库写操作 API（M2-05 / M2-07 / M2-08）。
 *
 * 全部走 [GitHubApiClient.mutate] 统一信封：错误分类、幂等重试、审计留痕。
 * 危险操作（改可见性、归档、删除）标记 `dangerous = true`，由 UI 决定是否二次确认。
 */
class GitHubWriteApi(
    private val client: GitHubApiClient,
) {
    /**
     * 修改仓库设置（简介 / 可见性 / 归档）。
     *
     * 只传需要变更的字段（GitHub 的 PATCH 语义）。
     */
    suspend fun updateRepository(
        owner: String,
        name: String,
        description: String? = null,
        private: Boolean? = null,
        archived: Boolean? = null,
    ): MutationResult<Unit> {
        val body =
            buildString {
                append("{")
                description?.let { append("\"description\":${it.asJsonString()},") }
                private?.let { append("\"private\":$it,") }
                archived?.let { append("\"archived\":$it,") }
                if (isNotEmpty() && last() == ',') setLength(length - 1)
                append("}")
            }
        val dangerous = private != null || archived != null
        return client.mutate(
            spec =
                MutationSpec(
                    action = "repo.update",
                    target = "$owner/$name",
                    idempotent = true,
                    dangerous = dangerous,
                ),
            method = HttpMethod.Patch,
            path = "/repos/$owner/$name",
            body = body,
        ) { _: HttpResponse -> Unit }
    }

    /** 删除仓库（不可撤销；UI 必须二次确认并要求输入仓库名）。 */
    suspend fun deleteRepository(
        owner: String,
        name: String,
    ): MutationResult<Unit> =
        client.mutate(
            spec =
                MutationSpec(
                    action = "repo.delete",
                    target = "$owner/$name",
                    idempotent = true,
                    dangerous = true,
                ),
            method = HttpMethod.Delete,
            path = "/repos/$owner/$name",
        ) { _: HttpResponse -> Unit }

    /** 创建仓库（不可幂等：失败时不自动重试，避免重复建库）。 */
    suspend fun createRepository(
        name: String,
        description: String?,
        private: Boolean,
    ): MutationResult<CreatedRepository> {
        val body =
            buildString {
                append("{\"name\":${name.asJsonString()}")
                description?.let { append(",\"description\":${it.asJsonString()}") }
                append(",\"private\":$private")
                append("}")
            }
        return client.mutate(
            spec =
                MutationSpec(
                    action = "repo.create",
                    target = name,
                    idempotent = false,
                    dangerous = false,
                ),
            method = HttpMethod.Post,
            path = "/user/repos",
            body = body,
        ) { response -> response.createdRepository() }
    }

    /**
     * 上传文件到仓库指定路径（Contents API）。
     *
     * @param contentBase64 文件内容的 base64（GitHub Contents API 要求）
     * @param message 提交信息
     * @param branch 目标分支；为空时用仓库默认分支
     */
    suspend fun uploadFile(
        target: UploadTarget,
        contentBase64: String,
        message: String,
    ): MutationResult<Unit> {
        val owner = target.owner
        val name = target.repository
        val path = target.path
        val branch = target.branch
        val body =
            buildString {
                append("{\"message\":${message.asJsonString()}")
                append(",\"content\":${contentBase64.asJsonString()}")
                branch?.let { append(",\"branch\":${it.asJsonString()}") }
                append("}")
            }
        return client.mutate(
            spec =
                MutationSpec(
                    action = "repo.upload_file",
                    target = "$owner/$name:$path",
                    idempotent = false,
                    dangerous = false,
                ),
            method = HttpMethod.Put,
            path = "/repos/$owner/$name/contents/$path",
            body = body,
        ) { _: HttpResponse -> Unit }
    }

    /** 创建 Issue（不可幂等：失败不自动重试，避免重复建单；3.1）。 */
    suspend fun createIssue(
        owner: String,
        name: String,
        title: String,
        body: String?,
    ): MutationResult<CreatedIssue> {
        val payload =
            buildString {
                append("{\"title\":${title.asJsonString()}")
                if (!body.isNullOrBlank()) append(",\"body\":${body.asJsonString()}")
                append("}")
            }
        return client.mutate(
            spec =
                MutationSpec(
                    action = "issue.create",
                    target = "$owner/$name",
                    idempotent = false,
                    dangerous = false,
                ),
            method = HttpMethod.Post,
            path = "/repos/$owner/$name/issues",
            body = payload,
        ) { response -> response.createdIssue() }
    }

    /** 发表 Issue / PR 评论（不可幂等：失败不自动重试，避免重复发布；3.1）。 */
    suspend fun addIssueComment(
        owner: String,
        name: String,
        number: Int,
        body: String,
    ): MutationResult<Unit> =
        client.mutate(
            spec =
                MutationSpec(
                    action = "issue.comment.create",
                    target = "$owner/$name#$number",
                    idempotent = false,
                    dangerous = false,
                ),
            method = HttpMethod.Post,
            path = "/repos/$owner/$name/issues/$number/comments",
            body = "{\"body\":${body.asJsonString()}}",
        ) { _: HttpResponse -> Unit }

    /**
     * 合并 PR（3.2）。
     *
     * PUT /repos/{o}/{r}/pulls/{n}/merge。合并是**危险操作**（dangerous = true，
     * UI 必须经 DangerConfirmSheet 二次确认），但**幂等**（idempotent = true）：
     * 重复合并同一 PR 不会产生第二次合并，网络抖动可安全自动重试。
     * 失败态（405 不可合并 / 409 分支漂移 / 403 无权限）由统一错误层归类，
     * 界面层映射为可行动提示。
     */
    suspend fun mergePullRequest(
        owner: String,
        name: String,
        number: Int,
        mergeMethod: MergeMethod,
    ): MutationResult<MergePullRequestResult> =
        client.mutate(
            spec =
                MutationSpec(
                    action = "pr.merge",
                    target = "$owner/$name#$number",
                    idempotent = true,
                    dangerous = true,
                ),
            method = HttpMethod.Put,
            path = "/repos/$owner/$name/pulls/$number/merge",
            body = "{\"merge_method\":${mergeMethod.apiValue.asJsonString()}}",
        ) { response -> response.mergedPullRequest() }

    /**
     * 关闭 / 重开 Issue / PR（3.1）。
     *
     * REST issues 端点同时覆盖 Issue 与 PR。关闭是可逆但敏感的操作：
     * 标记 `dangerous = true`，UI 必须经 DangerConfirmSheet 二次确认。
     */
    suspend fun setIssueState(
        owner: String,
        name: String,
        number: Int,
        close: Boolean,
    ): MutationResult<Unit> =
        client.mutate(
            spec =
                MutationSpec(
                    action = if (close) "issue.close" else "issue.reopen",
                    target = "$owner/$name#$number",
                    idempotent = true,
                    dangerous = close,
                ),
            method = HttpMethod.Patch,
            path = "/repos/$owner/$name/issues/$number",
            body = "{\"state\":\"${if (close) "closed" else "open"}\"}",
        ) { _: HttpResponse -> Unit }
}

/** 从响应体解析创建 Issue 的结果（容错：字段缺失时给可读占位）。 */
private suspend fun HttpResponse.createdIssue(): CreatedIssue {
    val text = bodyAsTextOrEmpty()
    val number =
        Regex("\"number\"\\s*:\\s*(\\d+)")
            .find(text)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull() ?: 0
    val htmlUrl =
        Regex("\"html_url\"\\s*:\\s*\"([^\"]+)\"")
            .find(text)
            ?.groupValues
            ?.get(1)
            .orEmpty()
    return CreatedIssue(number = number, htmlUrl = htmlUrl)
}

/** 从响应体解析创建结果（容错：字段缺失时给出可读占位）。 */
private suspend fun HttpResponse.createdRepository(): CreatedRepository {
    val text = bodyAsTextOrEmpty()
    val fullName =
        Regex("\"full_name\"\\s*:\\s*\"([^\"]+)\"")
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
    val isPrivate = Regex("\"private\"\\s*:\\s*(true|false)").find(text)?.groupValues?.get(1) == "true"
    return CreatedRepository(fullName = fullName, htmlUrl = htmlUrl, private = isPrivate)
}

/** 从响应体解析合并 PR 的结果（容错：字段缺失时给占位）。 */
private suspend fun HttpResponse.mergedPullRequest(): MergePullRequestResult {
    val text = bodyAsTextOrEmpty()
    val merged = Regex("\"merged\"\\s*:\\s*(true|false)").find(text)?.groupValues?.get(1) == "true"
    val sha =
        Regex("\"sha\"\\s*:\\s*\"([0-9a-f]+)\"")
            .find(text)
            ?.groupValues
            ?.get(1)
    val htmlUrl =
        Regex("\"html_url\"\\s*:\\s*\"([^\"]+)\"")
            .find(text)
            ?.groupValues
            ?.get(1)
    return MergePullRequestResult(merged = merged, sha = sha, htmlUrl = htmlUrl)
}

private suspend fun HttpResponse.bodyAsTextOrEmpty(): String =
    runCatching { bodyAsText() }.getOrDefault("")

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
