/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.network

import com.gy.githubclient.core.domain.model.mirror.TrafficKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Link 分页头解析与镜像 URL 重写规则。 */
class LinkHeaderAndMirrorRewriterTest {
    // ---------- LinkHeader ----------

    private val nextOnly = """<https://api.github.com/user/repos?page=2>; rel="next""""

    @Test
    fun linkNextExtracted() {
        assertEquals("https://api.github.com/user/repos?page=2", LinkHeader.next(nextOnly))
    }

    @Test
    fun linkRelPicksAmongMultiple() {
        val header =
            """<https://a?per_page=100,1&page=2>; rel="next",""" +
                """ <https://a?per_page=100,1&page=5>; rel="last""""
        assertEquals("https://a?per_page=100,1&page=2", LinkHeader.rel(header, "next"))
        assertEquals("https://a?per_page=100,1&page=5", LinkHeader.rel(header, "last"))
    }

    @Test
    fun linkRelIsCaseInsensitiveAndUnquoted() {
        val header = "<https://x/2>; rel=next"
        assertEquals("https://x/2", LinkHeader.rel(header, "NEXT"))
    }

    @Test
    fun linkMissingOrNullHeader() {
        assertNull(LinkHeader.next(null))
        assertNull(LinkHeader.next(""))
        assertNull(LinkHeader.next("   "))
        assertNull(LinkHeader.next("<https://x>; rel=\"prev\""))
        assertNull(LinkHeader.next("no angle brackets at all"))
        assertNull(LinkHeader.next("<https://x>; rel="))
    }

    // ---------- MirrorRewriter.shouldRewrite ----------

    @Test
    fun shouldRewriteKnownHostsOnly() {
        assertTrue(MirrorRewriter.shouldRewrite("https://github.com/o/r"))
        assertTrue(MirrorRewriter.shouldRewrite("https://raw.githubusercontent.com/o/r/main/README.md"))
        assertTrue(MirrorRewriter.shouldRewrite("https://objects.githubusercontent.com/x/y"))
        assertTrue(MirrorRewriter.shouldRewrite("https://GITHUB.COM/o/r"))
        assertFalse(MirrorRewriter.shouldRewrite("https://evil.com/github.com"))
        assertFalse(MirrorRewriter.shouldRewrite("::::not-a-url"))
    }

    // ---------- MirrorRewriter.classify ----------

    @Test
    fun classifyTrafficKinds() {
        assertEquals(TrafficKind.RELEASE_ASSET, MirrorRewriter.classify("https://objects.githubusercontent.com/a/b"))
        assertEquals(
            TrafficKind.RELEASE_ASSET,
            MirrorRewriter.classify("https://github.com/o/r/releases/download/v1/app.apk"),
        )
        assertEquals(TrafficKind.RAW_FILE, MirrorRewriter.classify("https://raw.githubusercontent.com/o/r/main/f.kt"))
        assertEquals(TrafficKind.RAW_FILE, MirrorRewriter.classify("https://github.com/o/raw/main/f.kt"))
        assertEquals(TrafficKind.RAW_FILE, MirrorRewriter.classify("https://github.com/o/blob/main/f.kt"))
        assertNull(MirrorRewriter.classify("https://github.com/o/r"))
        assertNull(MirrorRewriter.classify("::::bad"))
    }

    // ---------- MirrorRewriter.applyTemplate / probe ----------

    @Test
    fun fullProxyTemplateReplacesUrl() {
        assertEquals(
            "https://ghfast.top/https://github.com/o/r/releases/download/v1/a.apk",
            MirrorRewriter.applyTemplate(
                "https://ghfast.top/{url}",
                "https://github.com/o/r/releases/download/v1/a.apk",
            ),
        )
    }

    @Test
    fun decomposedTemplateRewritesRawUrl() {
        val template = "https://fastly.jsdelivr.net/gh/{owner}/{repo}@{ref}/{path}"
        assertEquals(
            "https://fastly.jsdelivr.net/gh/o/r@main/README.md",
            MirrorRewriter.applyTemplate(template, "https://raw.githubusercontent.com/o/r/main/README.md"),
        )
        assertEquals(
            "https://fastly.jsdelivr.net/gh/o/r@main/dir/README.md",
            MirrorRewriter.applyTemplate(template, "https://github.com/o/r/raw/main/dir/README.md"),
        )
        assertEquals(
            "https://fastly.jsdelivr.net/gh/o/r@main/a/b.kt",
            MirrorRewriter.applyTemplate(template, "https://github.com/o/r/blob/main/a/b.kt"),
        )
    }

    @Test
    fun decomposedTemplateRejectsBadUrls() {
        assertNull(MirrorRewriter.applyTemplate("https://m/gh/{owner}/{repo}@{ref}/{path}", "https://example.com/a"))
        assertNull(MirrorRewriter.applyTemplate("https://m/gh/{owner}/{repo}@{ref}/{path}", "https://github.com/o/blob/main"))
        assertNull(MirrorRewriter.applyTemplate("https://m/gh/{owner}/{repo}@{ref}/{path}", "https://github.com/o/r/main/dir/f"))
        assertNull(MirrorRewriter.applyTemplate("https://m/gh/{owner}/{repo}@{ref}/{path}", "https://github.com/o/actions/main/dir/f"))
        assertNull(MirrorRewriter.applyTemplate("https://m/gh/{owner}/{repo}@{ref}/{path}", "::::bad"))
    }

    @Test
    fun templateWithoutPlaceholdersReturnsNull() {
        assertNull(MirrorRewriter.applyTemplate("https://plain-mirror.example", "https://github.com/o/r"))
    }

    @Test
    fun probeUrlFromTemplateOrFallback() {
        assertEquals(
            "https://raw.githubusercontent.com/octocat/Hello-World/master/README",
            MirrorRewriter.mirrorProbeUrl(null),
        )
        assertEquals(
            "https://ghfast.top/https://raw.githubusercontent.com/octocat/Hello-World/master/README",
            MirrorRewriter.mirrorProbeUrl("https://ghfast.top/{url}"),
        )
        assertEquals(
            "https://fastly.jsdelivr.net/gh/octocat/Hello-World@master/README",
            MirrorRewriter.probeUrl("https://fastly.jsdelivr.net/gh/{owner}/{repo}@{ref}/{path}"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/octocat/Hello-World/master/README",
            MirrorRewriter.probeUrl(null),
        )
    }
}
