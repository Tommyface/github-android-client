/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data

import com.gy.githubclient.feature.repo.data.remote.BranchDto
import com.gy.githubclient.feature.repo.data.remote.toDomain
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DTO 缺省值构造与 JSON 反序列化：覆盖默认参数分支（全参构造不会走 mask 默认路径），
 * 同时验证「字段缺失时回落到 Kotlin 默认值」这一向后兼容契约。
 */
class RepoDtosDefaultsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `RepositoryDto 空对象取全部 Kotlin 默认值`() {
        val dto = json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.RepositoryDto>("{}")
        assertEquals(0L, dto.id)
        assertEquals("", dto.name)
        assertEquals("main", dto.defaultBranch)
        assertFalse(dto.private)
        assertFalse(dto.fork)
        assertFalse(dto.archived)
        assertNull(dto.description)
        assertNull(dto.visibility)
        assertNull(dto.license)
        assertNull(dto.permissions)
        assertNull(dto.starred)
        assertEquals(0, dto.stargazersCount)
        assertTrue(dto.topics.isEmpty())
        // 默认 visibility 映射回落：非 private → PUBLIC。
        val domain = dto.toDomain()
        assertEquals(com.gy.githubclient.feature.repo.domain.model.RepoVisibility.PUBLIC, domain.visibility)
        assertNull(domain.license)
        assertNull(domain.permission)
        assertFalse(domain.isStarred)
    }

    @Test
    fun `RepositoryDto private 回落与 visibility 字段覆盖`() {
        val dto =
            json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.RepositoryDto>(
                """{"private":true,"visibility":"internal","license":{"key":"mit","name":"MIT"},
                    "permissions":{"admin":true,"maintain":false,"push":true,"triage":false,"pull":true},
                    "starred":true}""",
            )
        assertEquals(com.gy.githubclient.feature.repo.domain.model.RepoVisibility.INTERNAL, dto.toDomain().visibility)
        val fallback =
            json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.RepositoryDto>(
                """{"private":true,"visibility":"weird"}""",
            )
        assertEquals(com.gy.githubclient.feature.repo.domain.model.RepoVisibility.PRIVATE, fallback.toDomain().visibility)
        val licensed = dto.toDomain()
        assertEquals("mit", licensed.license?.key)
        assertTrue(licensed.permission?.admin == true)
        assertTrue(licensed.isStarred)
    }

    @Test
    fun `OwnerDto 与 PermissionsDto 默认值`() {
        val owner = json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.OwnerDto>("{}")
        assertEquals("", owner.login)
        assertNull(owner.avatarUrl)
        val perms = json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.PermissionsDto>("{}")
        assertFalse(perms.admin)
        assertFalse(perms.maintain)
        assertFalse(perms.push)
        assertFalse(perms.triage)
        assertFalse(perms.pull)
    }

    @Test
    fun `LicenseDto 两种构造路径`() {
        val empty = json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.LicenseDto>("{}")
        assertNull(empty.key)
        assertNull(empty.name)
        val full =
            com.gy.githubclient.feature.repo.data.remote
                .LicenseDto(key = "apache-2.0", name = "Apache")
        assertEquals("apache-2.0", full.key)
    }

    @Test
    fun `BranchDto 默认值与映射`() {
        val dto = json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.BranchDto>("{}")
        assertEquals("", dto.name)
        val domain = dto.toDomain()
        assertEquals("", domain.name)
        assertFalse(domain.isProtected)
    }

    @Test
    fun `IssueItemDto 缺省与 PR 判定`() {
        val dto = json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.IssueItemDto>("{}")
        assertEquals(0, dto.number)
        assertNull(dto.user)
        val domain = dto.toDomain()
        assertFalse(domain.isPullRequest)
        assertEquals("", domain.author)
        val pr =
            json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.IssueItemDto>(
                """{"pull_request":{"merged_at":null}}""",
            )
        assertTrue(pr.toDomain().isPullRequest)
    }

    @Test
    fun `IssueDetailDto 与 IssueCommentDto 缺省`() {
        val dto = json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.IssueDetailDto>("{}")
        val domain = dto.toDomain(emptyList())
        assertFalse(domain.isPullRequest)
        assertNull(domain.body)
        assertTrue(domain.comments.isEmpty())
        val comment = json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.IssueCommentDto>("{}")
        assertEquals("", comment.toDomain().body)
        assertEquals("", comment.toDomain().author)
    }

    @Test
    fun `ContentEntryDto 缺省值`() {
        val dto = json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.ContentEntryDto>("{}")
        assertEquals("", dto.name)
        assertNull(dto.downloadUrl)
        assertNull(dto.content)
        assertNull(dto.encoding)
        assertEquals(0L, dto.size)
    }

    @Test
    fun `StarHistoryWeekDto 缺省值`() {
        val dto = json.decodeFromString<com.gy.githubclient.feature.repo.data.remote.StarHistoryWeekDto>("{}")
        assertEquals(0L, dto.week)
        assertEquals(0, dto.total)
        assertTrue(dto.days.isEmpty())
    }
}
