/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.update

import android.content.ContextWrapper
import android.content.SharedPreferences
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.TreeMap

/**
 * 进程内 SharedPreferences（内存 Map），配合 ContextWrapper 注入临时目录。
 * 仅实现更新检查用到的能力：字符串读写与 edit()。
 */
private class InMemoryPrefs : SharedPreferences {
    val data = mutableMapOf<String, String>()

    override fun getAll(): MutableMap<String, *> = TreeMap(data)

    override fun getString(key: String, defValue: String?): String? = data[key] ?: defValue

    override fun getStringSet(key: String, defValues: MutableSet<String>?) = defValues

    override fun getInt(key: String, defValue: Int) = defValue

    override fun getLong(key: String, defValue: Long) = defValue

    override fun getFloat(key: String, defValue: Float) = defValue

    override fun getBoolean(key: String, defValue: Boolean) = defValue

    override fun contains(key: String) = data.containsKey(key)

    override fun edit(): SharedPreferences.Editor =
        object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, String>()

            override fun putString(key: String, value: String?): SharedPreferences.Editor {
                if (value != null) pending[key] = value
                return this
            }

            override fun putStringSet(key: String, values: MutableSet<String>?) = this

            override fun putInt(key: String, value: Int) = this

            override fun putLong(key: String, value: Long) = this

            override fun putFloat(key: String, value: Float) = this

            override fun putBoolean(key: String, value: Boolean) = this

            override fun remove(key: String) = this

            override fun clear() = this

            override fun apply() {
                data.putAll(pending)
            }

            override fun commit() = apply().let { true }
        }

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
}

private class PrefsContext(
    private val prefs: InMemoryPrefs,
) : ContextWrapper(null) {
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
}

/** 更新检查端到端：MockWebServer 注入 base URL；304/断言 ETag/预发布/弱网静默。 */
class UpdateCheckerEndToEndTest {
    private lateinit var server: MockWebServer
    private lateinit var prefs: InMemoryPrefs

    private fun releaseJson(tag: String, code: Int, assetName: String = "app.apk") =
        """
        {"tag_name":"$tag","name":"R","published_at":"2026-01-01","html_url":"https://r","body":"versionCode: $code\nnotes",
         "prerelease":false,"draft":false,"assets":[
           {"id":1,"name":"$assetName","size":2048,"browser_download_url":"https://d/$assetName",
            "content_type":"application/vnd.android.package-archive","download_count":1,
            "digest":"sha256:ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789"}]}
        """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        prefs = InMemoryPrefs()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun checker() = UpdateChecker(PrefsContext(prefs), baseUrl = server.url("/").toString().trimEnd('/'))

    @Test
    fun newerReleaseWithVersionCodeMarkerReturnsUpdateInfo() =
        runTest {
            // 语义版本 v99.0.0 + versionCode: 999 均高于本地（0.19.3 / 24）。
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("ETag", "\"etag-1\"")
                    .setBody(releaseJson("v99.0.0", 999)),
            )

            val info = checker().check()

            assertNotNull(info)
            assertEquals("v99.0.0", info!!.tagName)
            assertEquals("https://d/app.apk", info.downloadUrl)
            assertEquals(2048L, info.assetSize)
            assertEquals(
                "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
                info.sha256,
            )
            // ETag 已写回偏好。
            assertEquals("\"etag-1\"", prefs.data["etag"])
        }

    @Test
    fun notNewerVersionReturnsNull() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson("v0.19.3", 24)))
            assertNull(checker().check())
        }

    @Test
    fun serverErrorIsSilentlyIgnored() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(500))
            assertNull(checker().check())
        }

    @Test
    fun requestCarriesApiVersionHeader() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson("v99.0.0", 999)))
            checker().check()
            val recorded = server.takeRequest()
            assertEquals("2026-03-10", recorded.getHeader("X-GitHub-Api-Version"))
            assertEquals("application/vnd.github+json", recorded.getHeader("Accept"))
        }

    @Test
    fun noInstallableAssetStillReportsTagOnly() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson("v99.0.0", 999, assetName = "sources.jar")))
            val info = checker().check()
            assertNotNull(info)
            assertEquals("v99.0.0", info!!.tagName)
            assertNull(info.downloadUrl)
            assertNull(info.sha256)
            assertEquals(-1L, info.assetSize)
        }

    @Test
    fun etagFromPrefsIsSentAnd304ReturnsNull() =
        runTest {
            prefs.data["etag"] = "\"W/abc\""
            server.enqueue(MockResponse().setResponseCode(304))
            assertNull(checker().check())
            val recorded = server.takeRequest()
            assertEquals("\"W/abc\"", recorded.getHeader("If-None-Match"))
        }

    @Test
    fun prereleaseScanUsesListEndpointAndPicksHighestVersionCode() =
        runTest {
            // versionCode 必须稳定排在 BuildConfig.VERSION_CODE 之上：
            // 旧值 30/40 会在发版到 versionCode ≥ 40 后全部被判「不是更新」，测试随之误红。
            val list =
                """
                [${releaseJson("v1.0.100", 90_030)},${releaseJson("v2.0.0-rc1", 90_040, assetName = "app.apk")},
                 {"tag_name":"v3.0.0","name":"R3","published_at":"2026-02-01","html_url":"https://r",
                  "body":null,"prerelease":true,"draft":false,"assets":[]}]
                """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(list))

            val info = checker().check(includePrerelease = true)

            assertEquals("/repos/Tommyface/github-android-client/releases?per_page=15", server.takeRequest().path)
            assertNotNull(info)
            assertEquals("v2.0.0-rc1", info!!.tagName)
        }

    @Test
    fun failedRequestsAreSwallowed() =
        runTest {
            server.shutdown()
            assertNull(checker().check())
        }
}
