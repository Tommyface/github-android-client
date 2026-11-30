/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.data

import android.content.ContextWrapper
import com.gy.githubclient.core.data.download.PartialIdentity
import com.gy.githubclient.core.domain.model.mirror.MirrorConfig
import com.gy.githubclient.core.domain.model.mirror.MirrorPreference
import com.gy.githubclient.core.domain.model.mirror.MirrorRemoved
import com.gy.githubclient.core.domain.network.AssetIdentity
import com.gy.githubclient.core.domain.network.MirrorLatencyProbe
import com.gy.githubclient.core.domain.repository.MirrorRepository
import com.gy.githubclient.feature.download.data.download.DownloadFileStore
import com.gy.githubclient.feature.download.data.download.OkHttpDownloader
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** 下载引擎端到端（MockWebServer + 临时目录）：直连下载、断点续传、Range 重启。 */
class OkHttpDownloaderTest {
    private lateinit var server: MockWebServer
    private lateinit var store: DownloadFileStore
    private lateinit var downloader: OkHttpDownloader
    private val fullBody = "0123456789ABCDEF"

    private inner class RangeAwareDispatcher : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val range = request.getHeader("Range")
            return if (range == null) {
                MockResponse().setResponseCode(200).setBody(fullBody)
            } else {
                // bytes=<offset>- → 返回从该偏移起的剩余内容（Content-Range 与之匹配）。
                val offset = range.removePrefix("bytes=").removeSuffix("-").toLong()
                MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes $offset-${fullBody.length - 1}/${fullBody.length}")
                    .setBody(fullBody.substring(offset.toInt()))
            }
        }
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = RangeAwareDispatcher()
        server.start()
        val tmp = File(System.getProperty("java.io.tmpdir"), "okhttp-downloader-test-${System.nanoTime()}")
        val context =
            object : ContextWrapper(null) {
                override fun getFilesDir(): File = tmp
            }
        store = DownloadFileStore(context)
        downloader =
            OkHttpDownloader(
                OkHttpClient(),
                store,
                FakeMirrorPrefs(),
            )
    }

    @After
    fun tearDown() {
        server.shutdown()
        store.listFiles().forEach { it.delete() }
    }

    private fun url() = server.url("/file.bin").toString()

    @Test
    fun fullDownloadEmitsProgressAndFinalizes() =
        runTest {
            val progress = downloader.download(url(), "app.apk").toList()
            val last = progress.last()
            assertEquals(100, last.percent)
            assertEquals(fullBody.length.toLong(), last.bytesDownloaded)
            val path = store.getDownloadedPath("app.apk")
            assertNotNull(path)
            assertEquals(fullBody, File(path!!).readText())
            // 完成后 .part/.meta 已清理。
            assertTrue(store.listFiles().none { it.name.endsWith(".part") })
        }

    @Test
    fun resumeAppendsFromPartOffset() =
        runTest {
            // 预置 5 字节 .part + 一致的 .meta。
            store.partFile("app.apk").writeText(fullBody.substring(0, 5))
            store.writeMeta(
                "app.apk",
                PartialIdentity(assetId = 1, digest = null, size = fullBody.length.toLong()),
            )

            val progress =
                downloader
                    .download(
                        url(),
                        "app.apk",
                        identity = AssetIdentity(assetId = 1, size = fullBody.length.toLong()),
                    ).toList()

            assertTrue(progress.isNotEmpty())
            val path = store.getDownloadedPath("app.apk")!!
            assertEquals(fullBody, File(path).readText())
        }

    @Test
    fun mismatchedPartRestartsFromScratch() =
        runTest {
            // .part 与 .meta 归属不一致（assetId 不同）→ 丢弃旧 .part 从头下载。
            store.partFile("app.apk").writeText(fullBody.substring(0, 5))
            store.writeMeta("app.apk", PartialIdentity(assetId = 999, digest = null, size = 5))

            downloader.download(url(), "app.apk", identity = AssetIdentity(assetId = 1, size = fullBody.length.toLong())).first()

            assertEquals(fullBody, File(store.getDownloadedPath("app.apk")!!).readText())
        }

    @Test
    fun saveToFileReturnsPath() =
        runTest {
            val path = downloader.saveToFile(url(), "direct.bin")
            assertEquals(fullBody, File(path).readText())
            assertEquals(path, store.getDownloadedPath("direct.bin"))
        }

    @Test
    fun discardPartialAndReclaimOrphans() =
        runTest {
            store.partFile("a.bin").writeText("xx")
            store.writeMeta("a.bin", PartialIdentity(1, null, 2))
            assertTrue(downloader.discardPartial("a.bin"))
            assertNull(store.readMeta("a.bin"))
            assertEquals(0L, store.partLength("a.bin"))

            // 孤儿清理：未被占用的 .part 被删，被占用（claimed）的保留。
            store.partFile("orphan.bin").writeText("xx")
            store.partFile("claimed.bin").writeText("xx")
            val removed = downloader.reclaimOrphanedPartials(claimedNames = setOf("claimed.bin"))
            assertEquals(1, removed)
            assertTrue(store.partFile("orphan.bin").exists().not())
            assertTrue(store.partFile("claimed.bin").exists())
        }

    @Test
    fun safeNameNeutralisesTraversal() {
        val dest = store.destination("../evil.bin")
        assertTrue(!dest.path.contains(".."))
        assertTrue(store.destination("a/b.bin").path.contains("a_b.bin"))
        assertEquals("download.bin", File(store.destination(" ").path).name)
    }

    @Test
    fun metaRoundTripThroughStore() {
        store.partFile("m.bin").writeText("123")
        store.writeMeta("m.bin", PartialIdentity(assetId = 3, digest = "d", size = 3))
        assertEquals(PartialIdentity(3, "d", 3), store.readMeta("m.bin"))
        assertEquals(3L, store.partLength("m.bin"))
        store.deletePartAndMeta("m.bin")
        assertEquals(0L, store.partLength("m.bin"))
        assertNull(store.readMeta("m.bin"))
    }

    @Test
    fun toIdentityFallsBackToPartLength() {
        store.partFile("p.bin").writeText("12345")
        assertEquals(
            PartialIdentity(7, "d", 5L),
            store.toIdentity("p.bin", AssetIdentity(assetId = 7, digest = "d", size = -1)),
        )
        assertEquals(
            PartialIdentity(7, "d", 42L),
            store.toIdentity("p.bin", AssetIdentity(assetId = 7, digest = "d", size = 42)),
        )
    }
}

/** 直连偏好 + 空 DataStore 的最小镜像仓库替身。 */
private class FakeMirrorPrefs : MirrorRepository {
    override fun observeCatalog(): Flow<List<MirrorConfig>> = flowOf(emptyList())

    override suspend fun refreshCatalog(): Result<Unit> = Result.success(Unit)

    override fun observePreference(): Flow<MirrorPreference> = flowOf(MirrorPreference.Direct)

    override suspend fun setPreference(pref: MirrorPreference) = Unit

    override fun observeMeasuredLatencies(): Flow<Map<String, Int>> = flowOf(emptyMap())

    override suspend fun measureLatencies(): Result<Map<String, Int>> = Result.success(emptyMap())

    override fun observeRemovedNotices(): Flow<MirrorRemoved> = flowOf()
}

private object NoOpProbe : MirrorLatencyProbe {
    override suspend fun probe(mirrors: List<MirrorConfig>): Map<String, Int> = emptyMap()
}
