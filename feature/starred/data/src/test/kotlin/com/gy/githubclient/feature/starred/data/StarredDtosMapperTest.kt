/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.starred.data

import com.gy.githubclient.core.domain.model.repo.RepoVisibility
import com.gy.githubclient.core.domain.model.repo.Repository
import com.gy.githubclient.feature.starred.data.local.toDomain
import com.gy.githubclient.feature.starred.data.local.toEntity
import com.gy.githubclient.feature.starred.data.remote.StarredRepoDto
import com.gy.githubclient.feature.starred.data.remote.toDomain
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Starred 数据层映射：DTO ↔ 领域 ↔ 实体。 */
class StarredDtosMapperTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun starredRepoDtoDecodesAndMaps() {
        val repo =
            json
                .decodeFromString<StarredRepoDto>(
                    """
                    {"id":1,"name":"r","full_name":"o/r","owner":{"login":"o","avatar_url":"https://a","html_url":"https://h"},
                     "description":"d","html_url":"https://u","private":true,"fork":true,"archived":true,
                     "default_branch":"dev","language":"Kotlin","stargazers_count":3,"forks_count":1,
                     "open_issues_count":2,"updated_at":"2026-01-01","topics":["t"],"visibility":"internal"}
                    """.trimIndent(),
                ).toDomain()
        assertEquals("o/r", repo.fullName)
        assertEquals(RepoVisibility.INTERNAL, repo.visibility)
        assertTrue(repo.isStarred)
        assertTrue(repo.isPrivate && repo.isFork && repo.isArchived)

        // visibility 缺省 → 回退 private 标志；starred 缺省 → true。
        val bare = StarredRepoDto(id = 2, name = "x", private = false).toDomain()
        assertEquals(RepoVisibility.PUBLIC, bare.visibility)
        assertTrue(bare.isStarred)
        assertNull(bare.description)
    }

    private fun repository(): Repository =
        StarredRepoDto(
            id = 7,
            name = "r",
            fullName = "o/r",
            description = "d",
            topics = listOf("a", "b"),
            language = "Kotlin",
            stargazersCount = 5,
            visibility = "private",
            private = true,
        ).toDomain()

    @Test
    fun entityRoundTripPreservesFields() {
        val entity = repository().toEntity(bucket = "stars-desc", page = 3)
        assertEquals("stars-desc", entity.sortBucket)
        assertEquals(3, entity.page)
        assertEquals("a,b", entity.topicsCsv)
        assertEquals("PRIVATE", entity.visibility)

        val restored = entity.toDomain()
        assertEquals(repository(), restored)
        assertTrue(restored.isStarred)
    }

    @Test
    fun entityWithUnknownVisibilityAndBlankTopics() {
        val entity = repository().toEntity(bucket = "b", page = 1).copy(visibility = "NOT_A_VALUE", topicsCsv = "  ")
        val restored = entity.toDomain()
        assertEquals(RepoVisibility.PUBLIC, restored.visibility)
        assertTrue(restored.topics.isEmpty())
    }
}
