/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data

import com.gy.githubclient.feature.repo.data.remote.RepoUserDto
import com.gy.githubclient.feature.repo.data.remote.TagDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 社区页 DTO 映射（M21）：tag 的 sha 藏在 commit 里、用户字段缺省时不崩。 */
class CommunityDtoTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `tag 的 sha 取自 commit 而不是顶层`() {
        val dto = json.decodeFromString(TagDto.serializer(), """{"name":"v0.19.13","commit":{"sha":"9e1ad2c7b6c29d1e"}}""")
        val tag = dto.toDomain()
        assertEquals("v0.19.13", tag.name)
        assertEquals("9e1ad2c", tag.shortSha)
    }

    @Test
    fun `tag 缺 commit 时 sha 为空且短 sha 不崩`() {
        val dto = json.decodeFromString(TagDto.serializer(), """{"name":"v1"}""")
        assertEquals("", dto.toDomain().sha)
        assertEquals("", dto.toDomain().shortSha)
    }

    @Test
    fun `用户 DTO 缺 html_url 时用空串而非 null`() {
        val dto = json.decodeFromString(RepoUserDto.serializer(), """{"login":"octocat","avatar_url":null}""")
        val user = dto.toDomain()
        assertEquals("octocat", user.login)
        assertNull(user.avatarUrl)
        assertEquals("", user.htmlUrl)
    }

    @Test
    fun `用户 DTO 多出未声明字段不报错`() {
        val dto =
            json.decodeFromString(
                RepoUserDto.serializer(),
                """{"login":"a","html_url":"https://github.com/a","site_admin":true,"starred_at":"2026-01-01T00:00:00Z"}""",
            )
        assertTrue(dto.toDomain().htmlUrl.endsWith("/a"))
    }
}
