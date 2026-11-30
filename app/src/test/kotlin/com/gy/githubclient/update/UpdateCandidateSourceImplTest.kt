/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.update

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 双通道候选来源：MockWebServer 同时注入 Releases API 与 version.json，验证合并与静默降级。 */
class UpdateCandidateSourceImplTest {
    private lateinit var server: MockWebServer

    private fun releaseJson(tag: String = "v0.20.0") =
        """
        {"tag_name":"$tag","name":"R","published_at":"2026-01-01","html_url":"https://r","body":"versionCode: 25",
         "prerelease":false,"draft":false,"assets":[
           {"id":1,"name":"app.apk","size":2048,"browser_download_url":"https://d/app.apk",
            "content_type":"application/vnd.android.package-archive","download_count":1,
            "digest":"sha256:ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789"}]}
        """.trimIndent()

    private val sha = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun source() =
        UpdateCandidateSourceImpl(
            repoOwner = "octo",
            repoName = "client",
            baseUrl = server.url("/").toString().trimEnd('/'),
            versionJsonUrl = server.url("/version.json").toString(),
        )

    /** 按路径路由：两通道并行请求，MockWebServer 按路径分发避免队列顺序竞态。 */
    private fun route(
        release: MockResponse,
        version: MockResponse,
    ) {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    when {
                        request.path?.endsWith("/releases/latest") == true -> release
                        request.path?.endsWith("/version.json") == true -> version
                        else -> MockResponse().setResponseCode(404)
                    }
            }
    }

    private fun releaseResponse(code: Int = 200, body: String = releaseJson()) =
        MockResponse().setResponseCode(code).setBody(body)

    private fun versionResponse(body: String) = MockResponse().setResponseCode(200).setBody(body)

    @Test
    fun releaseChannelPrimaryWinsWhenBothSucceed() =
        runTest {
            route(releaseResponse(), versionResponse("""{"version":"0.19.9","versionCode":24}"""))
            val src = source()
            val candidate = src.fetch()!!
            assertEquals("0.20.0", candidate.version)
            assertEquals(25, candidate.versionCode)
            assertEquals("https://d/app.apk", candidate.downloadUrl)
            assertEquals(2048L, candidate.assetSize)
            assertEquals(sha, candidate.fingerprint)
            // 主通道命中 Releases API（并行请求，到达顺序不定，按路径集合断言）。
            val paths =
                buildList {
                    add(server.takeRequest().path)
                    add(server.takeRequest().path)
                }
            assertTrue(paths.any { it?.endsWith("/releases/latest") == true })
        }

    @Test
    fun versionJsonFillsFingerprintWhenReleaseLacksDigest() =
        runTest {
            val noDigest =
                releaseJson().replace(
                    "\"digest\":\"sha256:ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789\"",
                    "\"digest\":\"\"",
                )
            route(
                releaseResponse(body = noDigest),
                versionResponse("""{"version":"0.19.9","versionCode":24,"sha256":"$sha"}"""),
            )
            val src = source()
            val candidate = src.fetch()!!
            assertEquals("0.20.0", candidate.version)
            assertEquals(sha, candidate.fingerprint)
        }

    @Test
    fun versionJsonFallbackWhenReleaseChannelFails() =
        runTest {
            route(
                releaseResponse(code = 500),
                versionResponse("""{"version":"0.19.9","versionCode":24,"fingerprint":"$sha","size":1024}"""),
            )
            val src = source()
            val candidate = src.fetch()!!
            assertEquals("0.19.9", candidate.version)
            assertEquals(24, candidate.versionCode)
            assertEquals(1024L, candidate.assetSize)
        }

    @Test
    fun bothChannelsFailReturnsNullSilently() =
        runTest {
            route(
                releaseResponse(code = 404),
                versionResponse("""{"version":"0.19.9"}"""),
            )
            val src = source()
            // 兜底响应体也是非法 version（空版本号）→ 两通道均无候选。
            route(releaseResponse(code = 404), versionResponse("""{"version":""}"""))
            assertNull(src.fetch())
        }

    @Test
    fun parseReleaseListOnEmptyArrayAndMalformedInput() {
        assertEquals(emptyList<ReleaseLatestDto>(), parseReleaseList("[]"))
        try {
            parseReleaseList("not-json")
            throw AssertionError("应抛出")
        } catch (_: Exception) {
        }
    }
}
