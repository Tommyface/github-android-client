/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.search.data.remote

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 搜索 DTO 反序列化与 toHit 映射分支。 */
class SearchDtosMapperTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun repoSearchItemMapsAllBranches() {
        val full =
            json
                .decodeFromString<RepoSearchItemDto>(
                    """
                    {"id":1,"name":"a","full_name":"o/a","owner":{"login":"o","avatar_url":"https://a"},
                     "description":"d","html_url":"https://u","private":true,"language":"Kotlin",
                     "stargazers_count":3,"forks_count":1,"updated_at":"2026-01-01","topics":["x","y"]}
                    """.trimIndent(),
                ).toHit()
        assertEquals("o/a", full.title)
        assertTrue(full.isPrivate)
        assertEquals(listOf("x", "y"), full.topics)
        assertEquals("https://a", full.ownerAvatarUrl)

        // fullName 为空 → 回退 name；描述/语言缺失。
        val fallback =
            RepoSearchItemDto(id = 2, name = "b", fullName = "").toHit()
        assertEquals("b", fallback.title)
        assertNull(fallback.description)
        assertNull(fallback.language)
        assertFalse(fallback.isPrivate)
    }

    @Test
    fun codeSearchItemMaps() {
        val hit =
            json
                .decodeFromString<CodeSearchItemDto>(
                    """{"name":"Main.kt","path":"src/Main.kt","sha":"abc","html_url":"https://h","repository":{"full_name":"o/r","html_url":"https://r"}}""",
                ).toHit()
        assertEquals("abc", hit.id)
        assertEquals("src/Main.kt", hit.path)
        assertEquals("o/r", hit.repositoryFullName)

        // sha 为空 → 回退 htmlUrl 作为 id。
        val fallback = CodeSearchItemDto(name = "x", path = "p", sha = "", htmlUrl = "https://u").toHit()
        assertEquals("https://u", fallback.id)
    }

    @Test
    fun issueSearchItemMaps() {
        val pr =
            json
                .decodeFromString<IssueSearchItemDto>(
                    """{"id":1,"number":3,"title":"t","state":"open","html_url":"https://h","comments":2,
                    "updated_at":"2026-01-01","pull_request":{"html_url":"https://p"},"repository_url":"https://api.github.com/repos/o/r"}""",
                ).toHit()
        assertTrue(pr.isPullRequest)
        assertEquals("r", pr.repositoryFullName)
        assertEquals(2, pr.comments)

        val issue = IssueSearchItemDto(id = 2, number = 4, title = "i", state = "closed").toHit()
        assertFalse(issue.isPullRequest)
        assertEquals("", issue.repositoryFullName)
        assertNull(issue.updatedAt)
    }

    @Test
    fun userSearchItemMaps() {
        val user =
            json
                .decodeFromString<UserSearchItemDto>(
                    """{"id":9,"login":"o","avatar_url":"https://a","html_url":"https://h","type":"Organization"}""",
                ).toHit()
        assertEquals("o", user.login)
        assertEquals("Organization", user.accountType)
        assertEquals("https://a", user.avatarUrl)
    }

    @Test
    fun commitSearchItemMapsTitleFallback() {
        val commit =
            json
                .decodeFromString<CommitSearchItemDto>(
                    """{"sha":"abcdefghij","html_url":"https://c","commit":{"message":"feat: x\n\nbody","author":{"name":"A"}},
                    "repository":{"full_name":"o/r","html_url":"https://r"}}""",
                ).toHit()
        assertEquals("feat: x", commit.title)
        assertEquals("abcdefghij", commit.sha)
        assertEquals("A", commit.authorName)
        assertEquals("o/r", commit.repositoryFullName)

        // message 为空 → 标题回退为短 sha。
        val blank = CommitSearchItemDto(sha = "1234567890", htmlUrl = "", commit = CommitDetailDto(message = "")).toHit()
        assertEquals("1234567", blank.title)

        // message 只有空白行 → 仍回退短 sha。
        val ws = CommitSearchItemDto(sha = "abcdef1234", htmlUrl = "", commit = CommitDetailDto(message = "\n")).toHit()
        assertEquals("abcdef1", ws.title)
    }

    @Test
    fun searchResponseWrapperDecodes() {
        val resp =
            json.decodeFromString<SearchResponseDto<RepoSearchItemDto>>(
                """{"total_count":1,"incomplete_results":true,"items":[{"id":1,"name":"a"}]}""",
            )
        assertEquals(1, resp.totalCount)
        assertTrue(resp.incompleteResults)
        assertEquals(1, resp.items.size)

        // 缺省字段走默认值。
        val empty = json.decodeFromString<SearchResponseDto<RepoSearchItemDto>>("{}")
        assertEquals(0, empty.totalCount)
        assertFalse(empty.incompleteResults)
        assertTrue(empty.items.isEmpty())
    }
}
