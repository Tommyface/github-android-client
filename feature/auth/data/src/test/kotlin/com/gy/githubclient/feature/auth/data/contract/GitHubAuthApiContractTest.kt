/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.data.contract

import com.gy.githubclient.core.data.network.GitHubJson
import com.gy.githubclient.feature.auth.data.remote.GitHubAuthApi
import com.gy.githubclient.feature.auth.data.remote.RemoteUserResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * GitHub REST 契约测试（user 域）：GET /user 的真实响应结构样本
 * （fixture 见 src/test/resources/contract/user_get.json，与线上字段全集一致，
 * 含大量本 App 未消费的字段）。反序列化结构变化时门禁变红。
 */
class GitHubAuthApiContractTest {
    private lateinit var server: MockWebServer
    private lateinit var api: GitHubAuthApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        // 与生产同构的客户端（OkHttp 真栈 + ContentNegotiation json，installJson 由调用方沿用旧配置）。
        val client =
            HttpClient(OkHttp) {
                // 与生产一致：非 2xx 不抛异常，交给 API 实现自行映射。
                expectSuccess = false
                install(ContentNegotiation) { json(GitHubJson.instance) }
            }
        api = GitHubAuthApi(client, baseUrl = server.url("/").toString().trimEnd('/'))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun userContract() =
        runTest {
            val body =
                javaClass.classLoader!!
                    .getResourceAsStream("contract/user_get.json")!!
                    .readBytes()
                    .decodeToString()
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(body),
            )

            val result = api.getCurrentUser("ghp_contract")

            assertTrue(result is RemoteUserResult.Success)
            val user = (result as RemoteUserResult.Success).user
            assertEquals("octocat", user.login)
            assertEquals("The Octocat", user.displayName)
            assertEquals("https://avatars.githubusercontent.com/u/583231?v=4", user.avatarUrl)
            assertEquals("https://github.com/octocat", user.htmlUrl)
        }
}
