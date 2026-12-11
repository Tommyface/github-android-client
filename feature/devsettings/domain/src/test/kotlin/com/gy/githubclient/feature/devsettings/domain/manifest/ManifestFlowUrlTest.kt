/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.manifest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * manifest flow 的纯逻辑部分：URL 拼接、base64url、手写 JSON。
 *
 * 这些一旦算错，表现是「浏览器打开后 GitHub 报 manifest 非法」，在设备上极难定位，
 * 所以必须在单测里钉死已知向量。
 */
class ManifestFlowUrlTest {
    @Test
    fun `base64url matches known vectors`() {
        assertEquals("", ManifestFlowUrl.base64Url(ByteArray(0)))
        // "f" -> 1 字节余数分支
        assertEquals("Zg", ManifestFlowUrl.base64Url("f".encodeToByteArray()))
        // "fo" -> 2 字节余数分支
        assertEquals("Zm8", ManifestFlowUrl.base64Url("fo".encodeToByteArray()))
        // "foo" / "hello" -> 整块分支，且无填充
        assertEquals("Zm9v", ManifestFlowUrl.base64Url("foo".encodeToByteArray()))
        assertEquals("aGVsbG8", ManifestFlowUrl.base64Url("hello".encodeToByteArray()))
    }

    @Test
    fun `base64url uses url safe alphabet`() {
        // 0xFB 0xFF 0xBF 在标准 base64 里会产出 '+' 与 '/'
        val encoded = ManifestFlowUrl.base64Url(byteArrayOf(0xFB.toByte(), 0xFF.toByte(), 0xBF.toByte()))
        assertTrue(encoded.none { it == '+' || it == '/' || it == '=' })
    }

    @Test
    fun `launch url carries state and base64 manifest in fragment`() {
        val manifest =
            AppManifest(
                name = "Probe",
                homepageUrl = ManifestFlowUrl.homepageUrl(),
                redirectUrl = ManifestFlowUrl.callbackUrl(8747),
            )
        val url = ManifestFlowUrl.launchUrl(state = "abc123", manifest = manifest)
        assertTrue(url.startsWith(ManifestFlowUrl.LAUNCH_PAGE))
        assertTrue(url.contains("#state=abc123&manifest="))
        assertTrue(url.substringAfter("manifest=").none { it == '+' || it == '/' })
    }

    @Test
    fun `callback url points at loopback with fixed path`() {
        assertEquals("http://127.0.0.1:8747/cb", ManifestFlowUrl.callbackUrl(8747))
        assertEquals("http://127.0.0.1:8749/cb", ManifestFlowUrl.callbackUrl(8749))
    }

    @Test
    fun `manifest json escapes quotes and keeps permissions`() {
        val manifest =
            AppManifest(
                name = "My \"App\"",
                homepageUrl = "https://example.com/",
                redirectUrl = "http://127.0.0.1:8747/cb",
                permissions = AppManifest.WRITE_PERMISSIONS,
            )
        val json = manifest.toJson()
        assertTrue(json.contains("\"name\":\"My \\\"App\\\"\""))
        assertTrue(json.contains("\"redirect_url\":\"http://127.0.0.1:8747/cb\""))
        assertTrue(json.contains("\"contents\":\"write\""))
        assertTrue(json.contains("\"metadata\":\"read\""))
        assertTrue(json.contains("\"default_events\":[]"))
        assertTrue(json.contains("\"public\":false"))
    }

    @Test
    fun `default permissions are read only`() {
        assertEquals("read", AppManifest.DEFAULT_PERMISSIONS["contents"])
        assertEquals("read", AppManifest.DEFAULT_PERMISSIONS["metadata"])
        assertEquals("write", AppManifest.WRITE_PERMISSIONS["contents"])
    }
}
