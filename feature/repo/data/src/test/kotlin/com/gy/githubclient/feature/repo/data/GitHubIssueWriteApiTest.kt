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
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.1：Issue / PR 写操作（创建、评论、关闭）的请求形状与错误映射。 */
class GitHubIssueWriteApiTest {
    @Test
    fun createIssueSendsPostWithTitleAndOptionalBody() =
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
                        """{"number":7,"html_url":"https://github.com/o/r/issues/7"}""",
                        HttpStatusCode.Created,
                        headersOf(),
                    )
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.createIssue("o", "r", title = "Bug: crash", body = "steps...")

            assertTrue(result is MutationResult.Success)
            assertEquals(7, (result as MutationResult.Success).value.number)
            assertEquals("POST", capturedMethod)
            assertEquals("/repos/o/r/issues", capturedUrl)
            assertTrue("body 应含 title：$capturedBody", capturedBody?.contains("\"title\":\"Bug: crash\"") == true)
            assertTrue("body 应含正文：$capturedBody", capturedBody?.contains("\"body\":\"steps...\"") == true)
        }

    @Test
    fun createIssueOmitsBodyWhenBlankAndIsNotRetriedOnFailure() =
        runTest {
            var capturedBody: String? = null
            var attempts = 0
            val engine =
                MockEngine { request ->
                    attempts++
                    capturedBody = request.body.toString()
                    respond("{}", HttpStatusCode.UnprocessableEntity, headersOf())
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.createIssue("o", "r", title = "t", body = "  ")

            assertTrue(result is MutationResult.Failure)
            assertEquals("建单不可幂等，失败不应重试", 1, attempts)
            assertTrue("空正文不应出现：$capturedBody", capturedBody?.contains("\"body\"") != true)
        }

    @Test
    fun addIssueCommentPostsToCommentsEndpoint() =
        runTest {
            var capturedMethod: String? = null
            var capturedUrl: String? = null
            var capturedBody: String? = null
            val engine =
                MockEngine { request ->
                    capturedMethod = request.method.value
                    capturedUrl = request.url.encodedPath
                    capturedBody = request.body.toString()
                    respond("""{"id":1}""", HttpStatusCode.Created, headersOf())
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.addIssueComment("o", "r", 7, "looks good")

            assertTrue(result is MutationResult.Success)
            assertEquals("POST", capturedMethod)
            assertEquals("/repos/o/r/issues/7/comments", capturedUrl)
            assertTrue("body 应含评论内容：$capturedBody", capturedBody?.contains("\"body\":\"looks good\"") == true)
        }

    @Test
    fun setIssueStateCloseSendsPatchWithClosedAndIsRetriable() =
        runTest {
            var capturedMethod: String? = null
            var capturedUrl: String? = null
            var capturedBody: String? = null
            val engine =
                MockEngine { request ->
                    capturedMethod = request.method.value
                    capturedUrl = request.url.encodedPath
                    capturedBody = request.body.toString()
                    respond("""{"state":"closed"}""", HttpStatusCode.OK, headersOf())
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.setIssueState("o", "r", 7, close = true)

            assertTrue(result is MutationResult.Success)
            assertEquals("PATCH", capturedMethod)
            assertEquals("/repos/o/r/issues/7", capturedUrl)
            assertTrue("body 应为 closed：$capturedBody", capturedBody?.contains("\"state\":\"closed\"") == true)
        }

    @Test
    fun setIssueStateReopenSendsPatchWithOpen() =
        runTest {
            var capturedBody: String? = null
            val engine =
                MockEngine { request ->
                    capturedBody = request.body.toString()
                    respond("""{"state":"open"}""", HttpStatusCode.OK, headersOf())
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.setIssueState("o", "r", 7, close = false)

            assertTrue(result is MutationResult.Success)
            assertTrue("body 应为 open：$capturedBody", capturedBody?.contains("\"state\":\"open\"") == true)
        }

    @Test
    fun setIssueStateMapsForbidden() =
        runTest {
            val engine =
                MockEngine {
                    respond("""{"message":"Must have write access"}""", HttpStatusCode.Forbidden, headersOf())
                }
            val api = GitHubWriteApi(buildClient(engine))

            val result = api.setIssueState("o", "r", 7, close = true)

            assertTrue(result is MutationResult.Failure)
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
