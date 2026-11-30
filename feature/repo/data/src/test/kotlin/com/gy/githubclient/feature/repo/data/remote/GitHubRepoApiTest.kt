/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data.remote

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.domain.network.ApiChannel
import com.gy.githubclient.core.domain.network.AuthTokenProvider
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.repo.domain.model.RepoFilter
import com.gy.githubclient.feature.repo.domain.model.RepoSort
import com.gy.githubclient.feature.repo.domain.model.RepoType
import com.gy.githubclient.feature.repo.domain.model.SortDirection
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

private class FixedToken : AuthTokenProvider {
    override suspend fun tokenFor(channel: ApiChannel): String? = "t"

    override suspend fun onUnauthorized(channel: ApiChannel) = Unit
}

/** 仓库 API 端点分派：路径/查询串/方法与响应映射（MockEngine 全离线）。 */
class GitHubRepoApiTest {
    private var lastPath: String = ""
    private var lastMethod: HttpMethod = HttpMethod.Get

    private fun client(
        status: HttpStatusCode = HttpStatusCode.OK,
        body: String = "{}",
    ): GitHubApiClient =
        GitHubApiClient(
            HttpClient(
                MockEngine { request ->
                    lastPath = request.url.encodedPath + if (request.url.encodedQuery.isNotEmpty()) "?${request.url.encodedQuery}" else ""
                    lastMethod = request.method
                    respond(body, status, headersOf(HttpHeaders.ContentType to listOf("application/json")))
                },
            ) {
                expectSuccess = false
            },
            FixedToken(),
            maxRetries = 0,
        )

    @Test
    fun listRepositoriesBuildsQueryFromFilter() =
        runTest {
            val result =
                GitHubRepoApi(client(body = "[]")).listRepositories(
                    RepoFilter(type = RepoType.OWNER, sort = RepoSort.PUSHED, direction = SortDirection.ASC, page = 3, perPage = 10),
                    etag = null,
                )
            assertTrue(result is NetworkResult.Success)
            assertEquals("/user/repos?type=owner&sort=pushed&direction=asc&page=3&per_page=10", lastPath)
        }

    @Test
    fun getRepositoryAndBranches() =
        runTest {
            val repo =
                GitHubRepoApi(
                    client(body = """{"id":1,"name":"r","full_name":"o/r","owner":{"login":"o"},"html_url":"https://h"}"""),
                ).getRepository("o", "r")
            assertEquals("o/r", (repo as NetworkResult.Success).data.fullName)
            assertEquals("/repos/o/r", lastPath)

            val branches = GitHubRepoApi(client(body = """[{"name":"main","sha":"s","protected":true}]""")).listBranches("o", "r")
            assertEquals(1, (branches as NetworkResult.Success).data.size)
            assertEquals("/repos/o/r/branches?per_page=100", lastPath)
        }

    @Test
    fun starUnstarMethods() =
        runTest {
            val api = GitHubRepoApi(client())
            api.setStarred("o", "r", starred = true)
            assertEquals(HttpMethod.Put, lastMethod)
            assertEquals("/user/starred/o/r", lastPath)
            api.setStarred("o", "r", starred = false)
            assertEquals(HttpMethod.Delete, lastMethod)
        }

    @Test
    fun starStatusMappedByRepositoryLayerOn404() =
        runTest {
            // 200 → true；404 由仓库层翻译为 false（这里验证 200 路径 + 404 失败透传）。
            assertEquals(true, (GitHubRepoApi(client()).starStatus("o", "r") as NetworkResult.Success).data)
            assertTrue(GitHubRepoApi(client(status = HttpStatusCode.NotFound)).starStatus("o", "r") is NetworkResult.Failure)
        }

    @Test
    fun forkUsesPost() =
        runTest {
            val api =
                GitHubRepoApi(
                    client(body = """{"id":2,"name":"r","full_name":"me/r","owner":{"login":"me"},"html_url":"https://h"}"""),
                )
            val result = api.fork("o", "r")
            assertEquals("me/r", (result as NetworkResult.Success).data.fullName)
            assertEquals(HttpMethod.Post, lastMethod)
            assertEquals("/repos/o/r/forks", lastPath)
        }

    @Test
    fun starHistoryListResponse() =
        runTest {
            val history =
                GitHubRepoApi(client(body = """[{"week":100,"total":3,"days":[1,2,0,0,0,0,0]}]"""))
                    .getStarHistory("o", "r")
            assertEquals(1, (history as NetworkResult.Success).data.points.size)
            assertEquals("/repos/o/r/stargazers/history?per_page=30", lastPath)
        }

    @Test
    fun issuesDetailCommentsPaths() =
        runTest {
            GitHubRepoApi(client(body = "[]")).listIssues("o", "r", state = "closed")
            assertEquals("/repos/o/r/issues?state=closed&per_page=30", lastPath)

            GitHubRepoApi(client(body = """{"number":1,"title":"t"}""")).getIssueDetail("o", "r", 1)
            assertEquals("/repos/o/r/issues/1", lastPath)

            GitHubRepoApi(client(body = "[]")).listIssueComments("o", "r", 1)
            assertEquals("/repos/o/r/issues/1/comments?per_page=30", lastPath)
        }

    @Test
    fun contentsAndFileContentPaths() =
        runTest {
            GitHubRepoApi(client(body = "[]")).listContents("o", "r", "src/main", "main")
            assertEquals("/repos/o/r/contents/src/main?ref=main", lastPath)

            GitHubRepoApi(client(body = """{"name":"a.txt","path":"a.txt","content":"","encoding":"base64"}"""))
                .getFileContent("o", "r", "a.txt", "dev")
            assertEquals("/repos/o/r/contents/a.txt?ref=dev", lastPath)
        }

    @Test
    fun commitsAndActionsPaths() =
        runTest {
            GitHubRepoApi(client(body = "[]")).listCommits("o", "r", page = 2, perPage = 30)
            assertEquals("/repos/o/r/commits?page=2&per_page=30", lastPath)

            GitHubRepoApi(client(body = "[]")).listFileCommits("o", "r", "src/a.kt", "main")
            assertEquals("/repos/o/r/commits?path=src/a.kt&ref=main&per_page=30", lastPath)

            GitHubRepoApi(client(body = "[]")).listWorkflowRuns("o", "r", page = 1, perPage = 20)
            assertEquals("/repos/o/r/actions/runs?page=1&per_page=20", lastPath)

            GitHubRepoApi(client(body = "[]")).listRunJobs("o", "r", runId = 9, page = 1, perPage = 50)
            assertEquals("/repos/o/r/actions/runs/9/jobs?page=1&per_page=50", lastPath)

            val log = GitHubRepoApi(client(body = "LOG token=ghp_abcdefghijklmnopqrst")).getJobLog("o", "r", 9)
            assertTrue((log as NetworkResult.Success).data.content.contains("ghp_"))
            assertEquals("/repos/o/r/actions/jobs/9/logs", lastPath)
        }

    @Test
    fun miscReadEndpoints() =
        runTest {
            GitHubRepoApi(client(body = """{"sha":"root","tree":[],"truncated":false}""")).getTree("o", "r", "abc")
            assertEquals("/repos/o/r/git/trees/abc?recursive=1", lastPath)

            GitHubRepoApi(client(body = """{"Kotlin":10}""")).getLanguages("o", "r")
            assertEquals("/repos/o/r/languages", lastPath)

            GitHubRepoApi(client(body = "[]")).listContributors("o", "r")
            assertEquals("/repos/o/r/contributors?per_page=100", lastPath)

            GitHubRepoApi(client(body = "[]")).listLabels("o", "r")
            assertEquals("/repos/o/r/labels?per_page=100", lastPath)

            GitHubRepoApi(client(body = "[]")).listMilestones("o", "r")
            assertEquals("/repos/o/r/milestones?state=all&per_page=100", lastPath)

            GitHubRepoApi(client(body = "[]")).listForks("o", "r")
            assertEquals("/repos/o/r/forks?per_page=100", lastPath)

            GitHubRepoApi(client(body = """{"state":"success","statuses":[]}""")).getCombinedStatus("o", "r", "sha1")
            assertEquals("/repos/o/r/commits/sha1/status", lastPath)

            GitHubRepoApi(client(body = """{"total_count":0,"check_runs":[]}""")).listCheckRuns("o", "r", "sha1")
            assertEquals("/repos/o/r/commits/sha1/check-runs?per_page=30", lastPath)
        }

    @Test
    fun readmeFallsBackToNullOnBadEncoding() =
        runTest {
            val readme =
                GitHubRepoApi(
                    client(body = """{"name":"r.md","path":"r.md","content":"!!!","encoding":"base64"}"""),
                ).getReadme("o", "r")
            // android.util.Base64 在 JVM 为 stub，解码失败 → null（不崩溃）。
            assertTrue(readme is NetworkResult.Success)
            assertEquals(null, (readme as NetworkResult.Success).data)
        }

    @Test
    fun failurePropagation() =
        runTest {
            val result = GitHubRepoApi(client(status = HttpStatusCode.Unauthorized)).getRepository("o", "r")
            assertTrue(result is NetworkResult.Failure)
        }
}
