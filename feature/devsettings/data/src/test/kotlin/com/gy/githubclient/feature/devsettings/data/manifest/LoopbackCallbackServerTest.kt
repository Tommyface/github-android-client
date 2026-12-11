/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.data.manifest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回调请求行解析。
 *
 * 这里出错的后果最隐蔽：收到 code 却解析成空串，表现为「浏览器显示成功、App 一直等」，
 * 所以单独把纯函数拆出来测，不依赖真的起 socket。
 */
class LoopbackCallbackServerTest {
    @Test
    fun `parses code and state from callback target`() {
        val query = parseQuery("/cb?code=abc123&state=deadbeef")
        assertEquals("abc123", query["code"])
        assertEquals("deadbeef", query["state"])
    }

    @Test
    fun `parses error callback from user cancellation`() {
        val query = parseQuery("/cb?error=access_denied&state=abc")
        assertEquals("access_denied", query["error"])
    }

    @Test
    fun `returns empty map when no query string`() {
        assertTrue(parseQuery("/cb").isEmpty())
        assertTrue(parseQuery("/favicon.ico").isEmpty())
    }

    @Test
    fun `ignores malformed pairs`() {
        val query = parseQuery("/cb?flag&code=x")
        assertEquals("x", query["code"])
        assertEquals(1, query.size)
    }

    @Test
    fun `keeps empty value instead of dropping key`() {
        val query = parseQuery("/cb?code=&state=s1")
        assertEquals("", query["code"])
        assertEquals("s1", query["state"])
    }
}
