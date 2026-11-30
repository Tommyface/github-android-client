/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.data.remote

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Profile 数据层 DTO 反序列化与映射（User / Org / Event / Gist / Notification）。 */
class ProfileDtosMapperTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun userDtoDecodesAndMaps() {
        val user =
            json
                .decodeFromString<UserDto>(
                    """
                    {"id":1,"login":"o","name":"Name","avatar_url":"https://a","html_url":"https://h",
                     "bio":"b","company":"c","location":"l","blog":"https://blog","email":"e@x",
                     "public_repos":3,"public_gists":4,"followers":5,"following":6,
                     "created_at":"2026-01-01","ignored":1}
                    """.trimIndent(),
                ).toDomain()
        assertEquals("o", user.login)
        assertEquals("https://a", user.avatarUrl)
        assertEquals(3, user.publicRepos)
        assertEquals(6, user.following)

        // 全缺省 → 全部回退默认值。
        val empty = json.decodeFromString<UserDto>("{}").toDomain()
        assertEquals("", empty.login)
        assertNull(empty.name)
        assertNull(empty.bio)
        assertNull(empty.createdAt)
    }

    @Test
    fun orgDtoAndMemberMap() {
        val org =
            json
                .decodeFromString<OrgDto>(
                    """{"login":"acme","name":"Acme","description":"d","avatar_url":"https://a","html_url":"https://h",
                    "public_repos":9,"followers":10,"location":"Shanghai","blog":"https://b","created_at":"2026-01-01"}""",
                ).toDomain()
        assertEquals("acme", org.login)
        assertEquals(9, org.publicRepos)
        assertEquals("Shanghai", org.location)

        val emptyOrg = json.decodeFromString<OrgDto>("{}").toDomain()
        assertNull(emptyOrg.name)
        assertNull(emptyOrg.description)

        val member = json.decodeFromString<OrgMemberDto>("""{"login":"m","avatar_url":"https://a","html_url":"https://h"}""").toDomain()
        assertEquals("m", member.login)
        assertEquals("https://h", member.htmlUrl)
    }

    @Test
    fun eventDtoMapsPayloadDefaults() {
        val event =
            json
                .decodeFromString<EventDto>(
                    """{"id":"1","type":"PushEvent","repo":{"name":"o/r"},"created_at":"2026-01-01",
                    "payload":{"ref":"refs/heads/main","head":"abc"}}""",
                ).toDomain()
        assertEquals("PushEvent", event.type)
        assertEquals("o/r", event.repoFullName)
        assertEquals("refs/heads/main", event.ref)
        assertEquals("abc", event.head)

        // payload 缺失 → ref/head 为空串而非崩溃。
        val bare = json.decodeFromString<EventDto>("""{"id":"2","type":"WatchEvent"}""").toDomain()
        assertEquals("", bare.ref)
        assertEquals("", bare.head)
    }

    @Test
    fun gistDtoMapsFilesAndDefaults() {
        val gist =
            json
                .decodeFromString<GistDto>(
                    """
                    {"id":"g1","description":"d","html_url":"https://g","public":false,
                     "owner":{"login":"o"},"created_at":"2026-01-01","updated_at":"2026-01-02",
                     "files":{"a.kt":{"filename":"a.kt","language":"Kotlin","type":"text/x-kotlin","size":10,
                                         "content":"val x=1","raw_url":"https://raw","truncated":false},
                              "b.md":{"filename":"b.md"}}}
                    """.trimIndent(),
                ).toDomain()
        assertEquals("g1", gist.id)
        assertTrue(!gist.isPublic)
        assertEquals("o", gist.ownerLogin)
        assertEquals(2, gist.files.size)
        val file = gist.files.first { it.filename == "a.kt" }
        assertEquals("Kotlin", file.language)
        assertEquals("val x=1", file.content)
        assertEquals("https://raw", file.rawUrl)

        // 无 owner / 无文件。
        val bare = json.decodeFromString<GistDto>("""{"id":"g2","html_url":"https://h"}""").toDomain()
        assertEquals("", bare.ownerLogin)
        assertTrue(bare.files.isEmpty())
        assertTrue(bare.isPublic)
    }

    @Test
    fun notificationDtoMapsThreadIdAndDomain() {
        val n =
            json.decodeFromString<NotificationDto>(
                """
                {"id":"123456","unread":false,"reason":"mention",
                 "subject":{"title":"PR #1","type":"PullRequest","url":"https://api"},
                 "repository":{"full_name":"o/r","html_url":"https://h"},
                 "updated_at":"2026-01-01"}
                """.trimIndent(),
            )
        assertEquals(123456L, n.toThreadId())
        val domain = n.toDomain()
        assertTrue(!domain.unread)
        assertEquals("mention", domain.reason)
        assertEquals("PR #1", domain.subject.title)
        assertEquals("o/r", domain.repoFullName)

        // 非数字 id → threadId 0。
        val bad = json.decodeFromString<NotificationDto>("""{"id":"x","unread":true,"reason":"ci_activity"}""")
        assertEquals(0L, bad.toThreadId())
        assertTrue(bad.toDomain().unread)
    }
}
