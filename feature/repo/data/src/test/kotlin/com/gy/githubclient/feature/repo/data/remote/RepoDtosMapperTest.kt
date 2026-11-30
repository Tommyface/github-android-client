/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data.remote

import com.gy.githubclient.feature.repo.domain.model.RepoVisibility
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** RepositoryDto / BranchDto / ContentEntryDto 映射（v0.9 M17 等）。 */
class RepoDtosMapperTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun repoDtoJson(): String =
        """
        {
          "id": 9, "name": "r", "full_name": "o/r",
          "owner": {"login": "o", "avatar_url": "https://a", "html_url": "https://h"},
          "description": "d", "html_url": "https://u", "private": true,
          "fork": true, "archived": true, "default_branch": "dev", "language": "Kotlin",
          "stargazers_count": 5, "forks_count": 2, "open_issues_count": 3,
          "updated_at": "2026-01-01T00:00:00Z", "topics": ["t1"], "visibility": "internal",
          "license": {"key": "mit", "name": "MIT"},
          "permissions": {"admin": true, "maintain": false, "push": true, "triage": false, "pull": true},
          "starred": true, "unknown_field": 1
        }
        """.trimIndent()

    @Test
    fun repositoryDtoDecodesAndMaps() {
        val dto = json.decodeFromString<RepositoryDto>(repoDtoJson())
        val repo = dto.toDomain()

        assertEquals(9L, repo.id)
        assertEquals("o/r", repo.fullName)
        assertEquals("o", repo.owner.login)
        assertEquals("https://a", repo.owner.avatarUrl)
        assertEquals("d", repo.description)
        assertTrue(repo.isPrivate && repo.isFork && repo.isArchived && repo.isStarred)
        assertEquals("dev", repo.defaultBranch)
        assertEquals(5, repo.stargazersCount)
        assertEquals(listOf("t1"), repo.topics)
        assertEquals(RepoVisibility.INTERNAL, repo.visibility)
        assertEquals("mit", repo.license?.key)
        assertTrue(repo.permission!!.admin && repo.permission!!.push)
    }

    @Test
    fun visibilityFallsBackToPrivateFlag() {
        val dto = RepositoryDto(visibility = null, private = true)
        assertEquals(RepoVisibility.PRIVATE, dto.toDomain().visibility)
        val pub = RepositoryDto(visibility = null, private = false)
        assertEquals(RepoVisibility.PUBLIC, pub.toDomain().visibility)
        val unknown = RepositoryDto(visibility = "Weird", private = false)
        assertEquals(RepoVisibility.PUBLIC, unknown.toDomain().visibility)
    }

    @Test
    fun nullableLicenseAndPermissions() {
        val dto = RepositoryDto(license = null, permissions = null, starred = null)
        val repo = dto.toDomain()
        assertNull(repo.license)
        assertNull(repo.permission)
        assertFalse(repo.isStarred)
    }

    @Test
    fun branchDtoMaps() {
        val branch = BranchDto(name = "main", sha = "abc", protected = true).toDomain()
        assertEquals("main", branch.name)
        assertEquals("abc", branch.sha)
        assertTrue(branch.isProtected)
    }

    @Test
    fun issueItemDtoMapsPullRequestAndAuthor() {
        val pr =
            IssueItemDto(
                number = 3,
                title = "t",
                state = "open",
                user = OwnerDto(login = "a"),
                comments = 2,
                pullRequest = kotlinx.serialization.json.JsonPrimitive("x"),
            )
        val item = pr.toDomain()
        assertTrue(item.isPullRequest)
        assertEquals("a", item.author)
        assertEquals(2, item.commentCount)

        val issue = IssueItemDto(number = 4, user = null).toDomain()
        assertFalse(issue.isPullRequest)
        assertEquals("", issue.author)
    }

    @Test
    fun issueDetailAndCommentMap() {
        val detail =
            IssueDetailDto(number = 1, title = "T", state = "closed", user = OwnerDto(login = "u"), body = "B", pullRequest = null)
                .toDomain(listOf(IssueCommentDto(user = OwnerDto(login = "c"), body = "cb", createdAt = "d").toDomain()))
        assertEquals("B", detail.body)
        assertEquals("u", detail.author)
        assertEquals(1, detail.comments.size)
        assertEquals("cb", detail.comments.first().body)
        assertEquals("d", detail.comments.first().createdAt)

        val noBody = IssueCommentDto(user = null, body = null).toDomain()
        assertEquals("", noBody.author)
        assertEquals("", noBody.body)
    }

    @Test
    fun starHistoryWeeksMap() {
        val history =
            listOf(StarHistoryWeekDto(week = 100L, total = 3, days = listOf(1, 2, 0, 0, 0, 0, 0)))
                .toStarHistory()
        assertEquals(1, history.points.size)
        assertEquals(3, history.points.first().cumulativeStars)
        assertEquals(3, history.currentTotal)
    }

    @Test
    fun contentEntryMapsToFileEntry() {
        val entry =
            ContentEntryDto(name = "a.kt", path = "src/a.kt", type = "file", size = 10, sha = "s", downloadUrl = "https://d")
                .toFileEntry()
        assertEquals("src/a.kt", entry.path)
        assertEquals("https://d", entry.downloadUrl)
    }

    @Test
    fun fileContentDecodesBase64Text() {
        val encoded =
            java.util.Base64
                .getEncoder()
                .encodeToString("hello world".toByteArray())
        val content =
            ContentEntryDto(name = "a.txt", path = "a.txt", content = encoded, encoding = "base64", size = 5)
                .toFileContent()
        assertEquals("hello world", content.content)
        assertFalse(content.isTextUnavailable)
    }

    @Test
    fun fileContentHandlesWhitespaceAndGarbage() {
        val enc =
            java.util.Base64
                .getEncoder()
                .encodeToString("ok".toByteArray())
        // 换行包裹的 base64（GitHub 实际返回形态）。
        val wrapped = ContentEntryDto(content = "\n$enc\n", encoding = "base64").toFileContent()
        assertEquals("ok", wrapped.content)

        // 非 base64 编码 → 不可读。
        val noEncoding = ContentEntryDto(content = "plain", encoding = null).toFileContent()
        assertTrue(noEncoding.isTextUnavailable)
        assertEquals("", noEncoding.content)

        // 空 content → 不可读。
        assertTrue(ContentEntryDto(content = null, encoding = "base64").toFileContent().isTextUnavailable)
        assertTrue(ContentEntryDto(content = "   ", encoding = "base64").toFileContent().isTextUnavailable)

        // 非法 base64 → 不可读。
        assertTrue(ContentEntryDto(content = "!!!not-base64!!!", encoding = "base64").toFileContent().isTextUnavailable)

        // 含 NUL → 二进制，不可读。
        val withNul =
            java.util.Base64
                .getEncoder()
                .encodeToString("a\u0000b".toByteArray())
        assertTrue(ContentEntryDto(content = withNul, encoding = "base64").toFileContent().isTextUnavailable)
    }

    @Test
    fun readmeDtoRejectsNonBase64Encoding() {
        // encoding != base64 直接返回 null（不触发解码）。
        assertNull(ReadmeDto(name = "r.md", content = "x", encoding = "plain").toDomain())
        // base64 字段缺失/非法 → runCatching 兜底返回 null。
        assertNull(ReadmeDto(name = "", path = "docs/r.md", content = "!!!", encoding = "base64").toDomain())
    }
}
