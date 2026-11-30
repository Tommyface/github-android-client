/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.domain.network.ApiChannel
import com.gy.githubclient.core.domain.network.AuthTokenProvider
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.repo.data.remote.GitHubWriteApi
import com.gy.githubclient.feature.repo.domain.model.MergeMethod
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2：PR 合并（PUT /pulls/{n}/merge）的请求形状、幂等重试与失败态映射。 */
class GitHubPullRequestMergeApiTest {
    @Test
    fun mergePullRequestSendsPutWithMergeMethod() =
        runTest {
            var capturedMethod: String? = null
            var capturedUrl: String? = null
            var capturedBody: String? = null
            val engine =
                MockEngine { request ->
                    capturedMethod = request.method.value
                    capturedUrl = request.url.encodedPath
                    capturedBody = (request.body as? io.ktor.http.content.TextContent)?.text
                    respond(
                        """{"sha":"abc123def4567890abcdef1234567890abcdef12","merged":true,"message":"merged"}""",
                        HttpStatusCode.OK,
                        headersOf(),
                    )
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.mergePullRequest("o", "r", 7, MergeMethod.SQUASH)

            assertTrue(result is MutationResult.Success)
            assertTrue((result as MutationResult.Success).value.merged)
            assertEquals("abc123def4567890abcdef1234567890abcdef12", result.value.sha)
            assertEquals("PUT", capturedMethod)
            assertEquals("/repos/o/r/pulls/7/merge", capturedUrl)
            assertTrue("body 应含 merge_method：$capturedBody", capturedBody?.contains("\"merge_method\":\"squash\"") == true)
        }

    @Test
    fun mergePullRequestDefaultsToMergeMethod() =
        runTest {
            var capturedBody: String? = null
            val engine =
                MockEngine { request ->
                    capturedBody = (request.body as? io.ktor.http.content.TextContent)?.text
                    respond("""{"merged":true}""", HttpStatusCode.OK, headersOf())
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.mergePullRequest("o", "r", 1, MergeMethod.MERGE)

            assertTrue(result is MutationResult.Success)
            assertTrue("body 应为 merge：$capturedBody", capturedBody?.contains("\"merge_method\":\"merge\"") == true)
        }

    @Test
    fun mergePullRequestIsIdempotentAndRetriedOnServerError() =
        runTest {
            var attempts = 0
            val engine =
                MockEngine { _ ->
                    attempts++
                    if (attempts == 1) {
                        respond("""{"message":"boom"}""", HttpStatusCode.InternalServerError, headersOf())
                    } else {
                        respond("""{"merged":true}""", HttpStatusCode.OK, headersOf())
                    }
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.mergePullRequest("o", "r", 7, MergeMethod.MERGE)

            assertTrue(result is MutationResult.Success)
            assertEquals("合并幂等，网络抖动应自动重试", 2, attempts)
        }

    @Test
    fun mergePullRequestMapsNotMergeable405() =
        runTest {
            val engine =
                MockEngine {
                    respond(
                        """{"message":"Pull Request is not mergeable","documentation_url":"https://docs.github.com"}""",
                        HttpStatusCode(405, "Method Not Allowed"),
                        headersOf(),
                    )
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.mergePullRequest("o", "r", 7, MergeMethod.MERGE)

            assertTrue("405 应映射为失败态（未合并）", result is MutationResult.Failure)
        }

    @Test
    fun mergePullRequestMapsConflict409() =
        runTest {
            val engine =
                MockEngine {
                    respond("""{"message":"Head branch was modified"}""", HttpStatusCode.Conflict, headersOf())
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.mergePullRequest("o", "r", 7, MergeMethod.MERGE)

            assertTrue(result is MutationResult.Failure)
        }

    @Test
    fun mergePullRequestMapsForbidden() =
        runTest {
            val engine =
                MockEngine {
                    respond("""{"message":"Must have write access"}""", HttpStatusCode.Forbidden, headersOf())
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.mergePullRequest("o", "r", 7, MergeMethod.MERGE)

            assertTrue("无权限应映射为失败态", result is MutationResult.Failure)
        }

    private fun buildClient(engine: MockEngine): GitHubApiClient =
        GitHubApiClient(
            httpClient = HttpClient(engine) { expectSuccess = false },
            tokenProvider =
                object : AuthTokenProvider {
                    override suspend fun tokenFor(channel: ApiChannel): String = "ghp_test"

                    override suspend fun onUnauthorized(channel: ApiChannel) = Unit
                },
        )
}
