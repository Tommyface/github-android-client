/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data

import com.gy.githubclient.feature.repo.data.remote.RunArtifactsResponseDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CI 产物 DTO（M20）。
 *
 * 两个必须成立的点：
 * 1. `expired=true` 要能读到 —— 界面据此禁用下载；
 * 2. `size_in_bytes` 缺失时回落 0，不能让整个响应解析失败（产物列表是附加入口，
 *    解析崩了会连带 Actions 页面报错）。
 */
class RunArtifactDtoTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `解析正常产物并映射为领域模型`() {
        val raw =
            """
            {
              "total_count": 1,
              "artifacts": [{
                "id": 9527,
                "name": "app-debug",
                "size_in_bytes": 18874368,
                "expired": false,
                "archive_download_url": "https://api.github.com/repos/o/r/actions/artifacts/9527/zip"
              }]
            }
            """.trimIndent()

        val artifact =
            json
                .decodeFromString<RunArtifactsResponseDto>(raw)
                .artifacts
                .single()
                .toDomain()

        assertEquals(9527L, artifact.id)
        assertEquals("app-debug", artifact.name)
        assertEquals(18874368L, artifact.sizeInBytes)
        assertFalse(artifact.expired)
        assertTrue(artifact.archiveDownloadUrl.endsWith("/zip"))
    }

    @Test
    fun `过期产物必须带 expired 标记`() {
        val raw = """{"artifacts":[{"id":1,"name":"old","expired":true}]}"""
        val artifact =
            json
                .decodeFromString<RunArtifactsResponseDto>(raw)
                .artifacts
                .single()
                .toDomain()

        assertTrue(artifact.expired)
        assertEquals(0L, artifact.sizeInBytes)
    }

    @Test
    fun `体积可读化按 MB 与 KB 分档`() {
        val raw =
            """
            {"artifacts":[
              {"id":1,"name":"a","size_in_bytes":18874368},
              {"id":2,"name":"b","size_in_bytes":2048}
            ]}
            """.trimIndent()

        val list = json.decodeFromString<RunArtifactsResponseDto>(raw).artifacts.map { it.toDomain() }

        assertEquals("18.0 MB", list[0].readableSize)
        assertEquals("2 KB", list[1].readableSize)
    }
}
