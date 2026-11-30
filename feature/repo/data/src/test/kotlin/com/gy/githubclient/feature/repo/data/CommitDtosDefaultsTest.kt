/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data

import com.gy.githubclient.feature.repo.data.remote.CommitDetailDto
import com.gy.githubclient.feature.repo.data.remote.CommitFileDto
import com.gy.githubclient.feature.repo.data.remote.CommitItemDto
import com.gy.githubclient.feature.repo.data.remote.GitAuthorDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 提交 DTO 缺省值构造与 JSON 反序列化（覆盖默认参数分支）。 */
class CommitDtosDefaultsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `CommitItemDto 空对象取全部默认值`() {
        val dto = json.decodeFromString<CommitItemDto>("{}")
        assertEquals("", dto.sha)
        assertEquals("", dto.htmlUrl)
        assertEquals("", dto.commit.message)
        assertNull(dto.commit.author?.name)
    }

    @Test
    fun `GitAuthorDto 两种构造路径`() {
        val empty = json.decodeFromString<GitAuthorDto>("{}")
        assertNull(empty.name)
        assertNull(empty.date)
        val full = GitAuthorDto(name = "octo", date = "2026-01-01")
        assertEquals("octo", full.name)
    }

    @Test
    fun `CommitFileDto 与 CommitDetailDto 缺省值`() {
        val file = json.decodeFromString<CommitFileDto>("{}")
        assertEquals("", file.filename)
        assertNull(file.patch)
        assertEquals(0, file.additions)
        val detail = json.decodeFromString<CommitDetailDto>("{}")
        assertTrue(detail.files.isEmpty())
        val withFiles =
            json.decodeFromString<CommitDetailDto>(
                """{"files":[{"filename":"a.kt","status":"modified","additions":2,"deletions":1}]}""",
            )
        assertEquals("a.kt", withFiles.files.single().filename)
    }
}
