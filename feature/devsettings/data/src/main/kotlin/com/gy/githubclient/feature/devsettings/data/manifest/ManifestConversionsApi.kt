/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.data.manifest

import com.gy.githubclient.feature.devsettings.domain.manifest.CreatedApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** conversions 端点的原始结果：成功时带私钥与 client_secret，失败时带 HTTP 状态码便于区分网络与拒绝。 */
internal data class ConversionsResult(
    val httpStatus: Int,
    val app: CreatedApp? = null,
    val clientSecret: String? = null,
    val privateKeyPem: String? = null,
    val errorMessage: String? = null,
)

/**
 * `POST /app-manifests/{code}/conversions`：唯一不需要任何认证的 GitHub 写端点。
 *
 * 没有复用 `GitHubApiClient`——那个 client 强制带 token 与 ETag 语义，
 * 而这个请求恰恰必须匿名（code 本身就是凭据），用裸 [HttpURLConnection] 更不容易出错。
 */
internal class ManifestConversionsApi {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun convert(code: String): ConversionsResult =
        withContext(Dispatchers.IO) {
            val connection =
                runCatching {
                    (URL("$ENDPOINT_PREFIX/$code/conversions").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = CONNECT_TIMEOUT_MILLIS
                        readTimeout = READ_TIMEOUT_MILLIS
                        doOutput = true
                        setRequestProperty("Accept", "application/vnd.github+json")
                        setRequestProperty("User-Agent", USER_AGENT)
                    }
                }.getOrNull() ?: return@withContext ConversionsResult(httpStatus = 0, errorMessage = "connect failed")

            try {
                // conversions 不读请求体，但仍要显式进入 output 模式并关闭流，否则会退化成 GET。
                runCatching { connection.outputStream.close() }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    ConversionsResult(httpStatus = status, errorMessage = errorMessageOf(body))
                } else {
                    parse(status, body)
                }
            } catch (failure: IOException) {
                ConversionsResult(httpStatus = 0, errorMessage = failure.message)
            } finally {
                runCatching { connection.disconnect() }
            }
        }

    private fun parse(
        status: Int,
        body: String,
    ): ConversionsResult {
        val element =
            runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: return ConversionsResult(httpStatus = status, errorMessage = "malformed response")
        val id = element["id"]?.jsonPrimitive?.content?.toLongOrNull()
        val slug = element["slug"]?.jsonPrimitive?.content
        if (id == null || slug.isNullOrEmpty()) {
            return ConversionsResult(httpStatus = status, errorMessage = "missing id/slug")
        }
        val app =
            CreatedApp(
                id = id,
                slug = slug,
                htmlUrl = element["html_url"]?.jsonPrimitive?.content.orEmpty(),
                clientId = element["client_id"]?.jsonPrimitive?.content.orEmpty(),
                createdAt = element["created_at"]?.jsonPrimitive?.content,
            )
        return ConversionsResult(
            httpStatus = status,
            app = app,
            clientSecret = element["client_secret"]?.jsonPrimitive?.content,
            // GitHub 把 PEM 放在 pem 字段；早期文档示例里叫 private_key，两个都兜一下。
            privateKeyPem = element["pem"]?.jsonPrimitive?.content ?: element["private_key"]?.jsonPrimitive?.content,
        )
    }

    private fun errorMessageOf(body: String): String? =
        runCatching {
            val element = json.parseToJsonElement(body) as? JsonObject
            element?.get("message")?.jsonPrimitive?.content
        }.getOrNull()

    private companion object {
        const val ENDPOINT_PREFIX = "https://api.github.com/app-manifests"
        const val USER_AGENT = "GitHub-Workbench-Android"
        const val CONNECT_TIMEOUT_MILLIS = 15_000
        const val READ_TIMEOUT_MILLIS = 20_000
    }
}
