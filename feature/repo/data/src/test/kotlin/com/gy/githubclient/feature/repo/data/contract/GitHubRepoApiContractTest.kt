/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data.contract

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.data.network.GitHubHttpClientFactory
import com.gy.githubclient.core.data.network.NetworkConfig
import com.gy.githubclient.core.domain.network.ApiChannel
import com.gy.githubclient.core.domain.network.AuthTokenProvider
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.repo.data.remote.GitHubRepoApi
import com.gy.githubclient.feature.repo.data.remote.toDomain
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * GitHub REST 契约测试（repo / issue 两个核心域）：
 *
 * 样本来自 GitHub REST API 的**真实响应结构**（fixture 见 src/test/resources/contract/，
 * 与线上一致的字段全集，含大量本 App 未消费的额外字段）。当线上响应结构变化（字段改名 /
 * 必填变可空）导致反序列化失败时，这里变红，CI 门禁拦截。
 *
 * 走真实 HTTP 栈（OkHttp + ktor），MockWebServer 只当 GitHub 源站。
 */
class GitHubRepoApiContractTest {
    private lateinit var server: MockWebServer
    private lateinit var api: GitHubRepoApi

    private fun fixture(name: String): String =
        javaClass.classLoader!!
            .getResourceAsStream("contract/$name")!!
            .readBytes()
            .decodeToString()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val client =
            GitHubHttpClientFactory.create(
                // 与生产一致走 OkHttp 真栈；解析不依赖 ContentNegotiation（bodyAsText + 显式 serializer）。
                NetworkConfig(installJson = true),
            )
        val clientApi =
            GitHubApiClient(
                httpClient = client,
                tokenProvider =
                    object : AuthTokenProvider {
                        override suspend fun tokenFor(channel: ApiChannel): String = "token-contract-test"

                        override suspend fun onUnauthorized(channel: ApiChannel) = Unit
                    },
                baseUrl = server.url("/").toString().trimEnd('/'),
            )
        api = GitHubRepoApi(clientApi)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun repoDetailContract() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(fixture("repo_get.json")),
            )

            val result = api.getRepository("octocat", "Hello-World")

            assertTrue(result is NetworkResult.Success)
            val repo = (result as NetworkResult.Success).data
            assertEquals(1296269L, repo.id)
            assertEquals("octocat/Hello-World", repo.fullName)
            assertEquals("My first repository on GitHub!", repo.description)
            assertEquals("octocat", repo.owner.login)
            assertEquals(2400, repo.stargazersCount)
            assertEquals(1500, repo.forksCount)
            assertEquals(10, repo.openIssuesCount)
            assertEquals("main", repo.defaultBranch)
            assertEquals("Kotlin", repo.language)
            assertEquals(false, repo.isPrivate)
            assertEquals(false, repo.isFork)
            assertEquals(false, repo.isArchived)
            // 服务器返回了 temp_clone_token 等未知字段：反序列化必须容忍（ignoreUnknownKeys 契约）。
        }

    @Test
    fun issueListContract() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(fixture("issues_list.json")),
            )

            val result = api.listIssues("octocat", "Hello-World", state = "all")

            assertTrue(result is NetworkResult.Success)
            val page = (result as NetworkResult.Success).data
            assertEquals(2, page.items.size)
            assertEquals(false, page.truncated)

            val issue = page.items[0]
            assertEquals(1347, issue.number)
            assertEquals("Found a bug", issue.title)
            assertEquals("open", issue.state)
            assertEquals(false, issue.isPullRequest)
            assertEquals("octocat", issue.author)
            assertEquals(2, issue.commentCount)

            val pr = page.items[1]
            // pull_request 字段存在即为 PR（契约核心判据）。
            assertEquals(348, pr.number)
            assertEquals(true, pr.isPullRequest)
            assertEquals("closed", pr.state)
        }

    @Test
    fun issueDetailContract() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(fixture("issue_detail.json")),
            )

            val result = api.getIssueDetail("octocat", "Hello-World", 1347)

            assertTrue(result is NetworkResult.Success)
            val dto = (result as NetworkResult.Success).data
            assertEquals(1347, dto.number)
            assertEquals("Found a bug", dto.title)
            assertEquals("open", dto.state)
            assertEquals("octocat", dto.user?.login)
            assertEquals(true, dto.body!!.contains("Steps to reproduce"))
            assertEquals(false, dto.pullRequest != null)

            val detail = dto.toDomain(comments = emptyList())
            assertEquals(false, detail.isPullRequest)
            assertEquals("octocat", detail.author)
        }
}
