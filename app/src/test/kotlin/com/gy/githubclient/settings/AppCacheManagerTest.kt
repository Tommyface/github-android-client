/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** 缓存体积格式化（M22）：边界不能出现 "0.0 B" 这种让用户困惑的显示。 */
class AppCacheManagerTest {
    @Test
    fun `小于 1KB 显示 0 KB`() {
        assertEquals("0 KB", AppCacheManager.formatSize(0))
        assertEquals("0 KB", AppCacheManager.formatSize(1023))
    }

    @Test
    fun `KB 级别不带小数`() {
        assertEquals("1 KB", AppCacheManager.formatSize(1024))
        assertEquals("512 KB", AppCacheManager.formatSize(1024L * 512))
    }

    @Test
    fun `MB 保留一位小数`() {
        assertEquals("1.5 MB", AppCacheManager.formatSize((1024L * 1024 * 3) / 2))
    }

    @Test
    fun `GB 保留两位小数`() {
        assertEquals("2.00 GB", AppCacheManager.formatSize(1024L * 1024 * 1024 * 2))
    }
}
