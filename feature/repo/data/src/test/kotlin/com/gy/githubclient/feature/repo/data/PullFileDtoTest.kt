/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data

import com.gy.githubclient.feature.repo.data.remote.PullFileDto
import com.gy.githubclient.feature.repo.data.remote.toDomain
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PR 变更文件 DTO（v0.20.0 M19）。
 *
 * 重点覆盖三种真实返回形态：
 * 1. 普通文本文件（有 patch）；
 * 2. 二进制文件（GitHub 不返回 patch 字段）——必须识别为"无文本差异"而不是解析失败；
 * 3. 字段整体缺失（向后兼容：服务端裁剪字段时不能崩）。
 */
class PullFileDtoTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `文本文件解析出 patch 与增删行数`() {
        val raw =
            """
            {
              "filename": "app/src/main/kotlin/Main.kt",
              "status": "modified",
              "additions": 12,
              "deletions": 3,
              "patch": "@@ -1,3 +1,4 @@\n-old\n+new\n+added"
            }
            """.trimIndent()

        val file = json.decodeFromString<PullFileDto>(raw).toDomain()

        assertEquals("app/src/main/kotlin/Main.kt", file.filename)
        assertEquals("modified", file.status)
        assertEquals(12, file.additions)
        assertEquals(3, file.deletions)
        assertTrue(file.hasTextDiff)
    }

    @Test
    fun `二进制文件没有 patch 时判定为无文本差异`() {
        val raw =
            """
            {
              "filename": "assets/icon.png",
              "status": "added",
              "additions": 0,
              "deletions": 0
            }
            """.trimIndent()

        val file = json.decodeFromString<PullFileDto>(raw).toDomain()

        assertNull(file.patch)
        assertFalse(file.hasTextDiff)
    }

    @Test
    fun `空对象回落到默认值且不视为有文本差异`() {
        val file = json.decodeFromString<PullFileDto>("{}").toDomain()

        assertEquals("", file.filename)
        assertEquals("modified", file.status)
        assertEquals(0, file.additions)
        assertEquals(0, file.deletions)
        assertFalse(file.hasTextDiff)
    }

    @Test
    fun `空白 patch 视为无文本差异`() {
        val raw = """{"filename":"a.txt","patch":"   "}"""
        val file = json.decodeFromString<PullFileDto>(raw).toDomain()

        // 只有空白字符的 patch 在界面上没有可读内容，按"无文本差异"处理。
        assertFalse(file.hasTextDiff)
    }
}
