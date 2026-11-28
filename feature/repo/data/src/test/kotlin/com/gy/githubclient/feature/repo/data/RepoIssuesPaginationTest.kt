/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.domain.network.ApiChannel
import com.gy.githubclient.core.domain.network.AuthTokenProvider
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.repo.data.remote.GitHubRepoApi
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 与 `GitHubApiClient` 的 `DEFAULT_MAX_PAGES` 保持一致：那条常量在 private companion 里，
 * 测试无法直接引用（CI 已因此红过一次），所以在此以字面量钉住；改上限时必须同步这里。
 */
private const val MAX_PAGES_EXPECTED = 5

/**
 * T1b 数据层回归：`listIssues` 接上 `requestAllPages` 后必须如实给出 `truncated`。
 *
 * 覆盖两类容易写错的地方：
 *  - 跟随 `Link` 头的 `rel="next"` 把多页**扁平拼接**（不是 List<List<..>>）；
 *  - 撞上 `DEFAULT_MAX_PAGES` 时必须 `truncated=true` 且带出 `nextPath`，不能静默当"已取完"。
 */
class RepoIssuesPaginationTest {
    @Test
    fun listIssuesFollowsLinkHeaderAndMergesPages() =
        runTest {
            var page = 0
            val engine =
                MockEngine {
                    page++
                    if (page == 1) {
                        respond(
                            issuePage(number = 1, title = "first"),
                            HttpStatusCode.OK,
                            headersOf(
                                HttpHeaders.ContentType to listOf("application/json"),
                                HttpHeaders.Link to
                                    listOf("""<https://api.github.com/repos/o/r/issues?state=all&per_page=30&page=2>; rel="next""""),
                            ),
                        )
                    } else {
                        respond(issuePage(number = 2, title = "second"), HttpStatusCode.OK)
                    }
                }
            val api = buildApi(engine)

            val result = api.listIssues("o", "r")

            assertTrue(result is NetworkResult.Success)
            val pageResult = (result as NetworkResult.Success).data
            assertEquals(2, pageResult.items.size)
            assertEquals(listOf(1, 2), pageResult.items.map { it.number })
            assertFalse(pageResult.truncated)
            assertEquals(null, pageResult.nextPath)
            assertEquals(2, page)
        }

    @Test
    fun listIssuesReportsTruncationWhenPageLimitHit() =
        runTest {
            // 每页都带 rel="next"：引擎会一直给"还有下一页"，只能靠 maxPages 停下。
            var requests = 0
            val engine =
                MockEngine {
                    requests++
                    respond(
                        issuePage(number = requests, title = "page$requests"),
                        HttpStatusCode.OK,
                        headersOf(
                            HttpHeaders.Link,
                            """<https://api.github.com/repos/o/r/issues?state=all&per_page=30&page=${requests + 1}>; rel="next"""",
                        ),
                    )
                }
            val api = buildApi(engine)

            val result = api.listIssues("o", "r")

            assertTrue(result is NetworkResult.Success)
            val pageResult = (result as NetworkResult.Success).data
            assertEquals(MAX_PAGES_EXPECTED, requests)
            assertEquals(MAX_PAGES_EXPECTED, pageResult.items.size)
            assertTrue(pageResult.truncated)
            assertNotNull(pageResult.nextPath)
            assertTrue(pageResult.nextPath!!.contains("page=${MAX_PAGES_EXPECTED + 1}"))
        }

    /** 单条 Issue 的合法 JSON：DTO 字段全部有默认值，只给本用例关心的项。 */
    private fun issuePage(
        number: Int,
        title: String,
    ): String = """[{"number":$number,"title":"$title","state":"open"}]"""

    private fun buildApi(engine: MockEngine): GitHubRepoApi =
        GitHubRepoApi(
            GitHubApiClient(
                HttpClient(engine) {
                    expectSuccess = false
                    install(ContentNegotiation) { json() }
                },
                FakeTokenProvider("t"),
            ),
        )

    private class FakeTokenProvider(
        private val primary: String?,
    ) : AuthTokenProvider {
        override suspend fun tokenFor(channel: ApiChannel): String? = if (channel == ApiChannel.PRIMARY) primary else null

        override suspend fun onUnauthorized(channel: ApiChannel) = Unit
    }
}
