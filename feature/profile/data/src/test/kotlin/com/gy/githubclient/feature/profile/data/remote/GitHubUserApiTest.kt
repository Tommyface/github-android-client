/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.data.remote

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.domain.network.ApiChannel
import com.gy.githubclient.core.domain.network.AuthTokenProvider
import com.gy.githubclient.core.domain.network.NetworkResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FixedToken(
    private val token: String?,
) : AuthTokenProvider {
    override suspend fun tokenFor(channel: ApiChannel): String? = token

    override suspend fun onUnauthorized(channel: ApiChannel) = Unit
}

/** 用户 API 端点分派：路径/方法/查询串与响应映射（MockEngine 全离线）。 */
class GitHubUserApiTest {
    private var lastPath: String = ""
    private var lastMethod: HttpMethod = HttpMethod.Get
    private var lastBody: String = ""

    private fun client(
        status: HttpStatusCode = HttpStatusCode.OK,
        body: String = "{}",
    ): GitHubApiClient =
        GitHubApiClient(
            HttpClient(
                MockEngine { request ->
                    lastPath = request.url.encodedPath + if (request.url.encodedQuery.isNotEmpty()) "?${request.url.encodedQuery}" else ""
                    lastMethod = request.method
                    lastBody = ""
                    respond(body, status, headersOf(HttpHeaders.ContentType to listOf("application/json")))
                },
            ) {
                expectSuccess = false
            },
            FixedToken("t"),
            maxRetries = 0,
        )

    @Test
    fun currentUserParsesProfile() =
        runTest {
            val api = GitHubUserApi(client(body = """{"id":1,"login":"o","public_repos":3}"""))
            val result = api.getCurrentUser()
            assertTrue(result is NetworkResult.Success)
            assertEquals("o", (result as NetworkResult.Success).data.login)
            assertEquals("/user", lastPath)
        }

    @Test
    fun notificationsQueryTogglesAll() =
        runTest {
            val api = GitHubUserApi(client(body = "[]"))
            api.listNotifications(all = false)
            assertEquals("/notifications?per_page=50", lastPath)
            api.listNotifications(all = true)
            assertEquals("/notifications?per_page=50&all=true", lastPath)
        }

    @Test
    fun markThreadReadUsesPatch() =
        runTest {
            val api = GitHubUserApi(client())
            api.markThreadRead(42L)
            assertEquals(HttpMethod.Patch, lastMethod)
            assertEquals("/notifications/threads/42", lastPath)
        }

    @Test
    fun markAllReadUsesPut() =
        runTest {
            GitHubUserApi(client()).markAllNotificationsRead()
            assertEquals(HttpMethod.Put, lastMethod)
            assertEquals("/notifications", lastPath)
        }

    @Test
    fun isFollowingTrueOn204() =
        runTest {
            val api = GitHubUserApi(client(status = HttpStatusCode.NoContent))
            val result = api.isFollowing("octocat")
            assertTrue(result is NetworkResult.Success)
            assertEquals(true, (result as NetworkResult.Success).data)
            assertEquals("/user/following/octocat", lastPath)
        }

    @Test
    fun followUnfollowMethodsDiffer() =
        runTest {
            val api = GitHubUserApi(client())
            api.setFollowing("octocat", following = true)
            assertEquals(HttpMethod.Put, lastMethod)
            api.setFollowing("octocat", following = false)
            assertEquals(HttpMethod.Delete, lastMethod)
        }

    @Test
    fun threadSubscriptionIgnoredBodyOnlyWhenIgnoring() =
        runTest {
            val api = GitHubUserApi(client())
            api.setThreadSubscription(7L, ignored = true)
            assertEquals("/notifications/threads/7/subscription", lastPath)
            api.setThreadSubscription(7L, ignored = false)
            assertEquals(HttpMethod.Delete, lastMethod)
        }

    @Test
    fun orgMembersEventsGistsListParsing() =
        runTest {
            val api = GitHubUserApi(client(body = """[{"login":"m1"},{"login":"m2"}]"""))
            val members = api.listOrgMembers("acme")
            assertTrue((members as NetworkResult.Success).data.size == 2)
            assertEquals("/orgs/acme/members?per_page=100", lastPath)

            val events =
                GitHubUserApi(client(body = """[{"id":"1","type":"PushEvent","repo":{"name":"o/r"}}]"""))
                    .listUserEvents("o")
            assertEquals(1, (events as NetworkResult.Success).data.size)
            assertEquals("/users/o/events/public?per_page=20", lastPath)

            val gists =
                GitHubUserApi(client(body = """[{"id":"g1","html_url":"https://g"}]"""))
                    .listUserGists("o")
            assertEquals(1, (gists as NetworkResult.Success).data.size)
            assertEquals("/users/o/gists?per_page=50", lastPath)

            val org = GitHubUserApi(client(body = """{"login":"acme","public_repos":2}""")).getOrg("acme")
            assertEquals(2, (org as NetworkResult.Success).data.publicRepos)

            val gist = GitHubUserApi(client(body = """{"id":"g9"}""")).getGist("g9")
            assertEquals("g9", (gist as NetworkResult.Success).data.id)
        }

    @Test
    fun notFoundMapsToFailure() =
        runTest {
            val result = GitHubUserApi(client(status = HttpStatusCode.NotFound)).getGist("missing")
            assertTrue(result is NetworkResult.Failure)
        }
}
