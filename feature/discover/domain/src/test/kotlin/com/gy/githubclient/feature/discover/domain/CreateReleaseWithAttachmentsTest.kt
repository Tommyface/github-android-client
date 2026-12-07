/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain

import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationError
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.discover.domain.model.CreateReleaseParams
import com.gy.githubclient.feature.discover.domain.model.CreatedRelease
import com.gy.githubclient.feature.discover.domain.model.DiscoverItem
import com.gy.githubclient.feature.discover.domain.model.FeaturedRepo
import com.gy.githubclient.feature.discover.domain.model.MirrorDownloadLink
import com.gy.githubclient.feature.discover.domain.model.ReleaseAttachment
import com.gy.githubclient.feature.discover.domain.model.ReleaseInfo
import com.gy.githubclient.feature.discover.domain.model.TagInfo
import com.gy.githubclient.feature.discover.domain.model.UploadedAsset
import com.gy.githubclient.feature.discover.domain.repository.DiscoverRepository
import com.gy.githubclient.feature.discover.domain.usecase.CreateReleaseUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B4：创建 Release 后逐个上传附件。
 *
 * 重点不是"能传上去"，而是**部分失败时的语义**：
 * Release 已经建好了，某一个文件传失败不能把整体报成失败，否则用户会再点一次创建、撞 422。
 */
class CreateReleaseWithAttachmentsTest {
    @Test
    fun withoutAttachmentsUploadsNothing() =
        runTest {
            val repo = FakeRepository()
            val result = CreateReleaseUseCase(repo)(OWNER, REPO, params())

            assertTrue(result is MutationResult.Success)
            val outcome = (result as MutationResult.Success).value
            assertEquals(0, repo.uploadedFiles.size)
            assertTrue(outcome.uploaded.isEmpty())
            assertTrue(outcome.failed.isEmpty())
        }

    @Test
    fun uploadsEveryAttachmentInOrder() =
        runTest {
            val repo = FakeRepository()
            val result =
                CreateReleaseUseCase(repo)(
                    OWNER,
                    REPO,
                    params(
                        ReleaseAttachment("a.apk", "application/vnd.android.package-archive", byteArrayOf(1)),
                        ReleaseAttachment("b.txt", "text/plain", byteArrayOf(2)),
                    ),
                )

            assertTrue(result is MutationResult.Success)
            val outcome = (result as MutationResult.Success).value
            assertEquals(listOf("a.apk", "b.txt"), repo.uploadedFiles)
            assertEquals(2, outcome.uploaded.size)
            assertTrue(outcome.failed.isEmpty())
            assertEquals("application/vnd.android.package-archive", repo.uploadedContentTypes.first())
            assertEquals(1L, repo.uploadReleaseIds.first())
        }

    @Test
    fun failedAttachmentDoesNotFailWholeCreation() =
        runTest {
            val repo = FakeRepository(failingFileNames = setOf("b.txt"))
            val result =
                CreateReleaseUseCase(repo)(
                    OWNER,
                    REPO,
                    params(
                        ReleaseAttachment("a.apk", "application/octet-stream", byteArrayOf(1)),
                        ReleaseAttachment("b.txt", "text/plain", byteArrayOf(2)),
                    ),
                )

            assertTrue("单个附件失败不能变成整体失败", result is MutationResult.Success)
            val outcome = (result as MutationResult.Success).value
            assertEquals(1, outcome.uploaded.size)
            assertEquals(1, outcome.failed.size)
            assertEquals("b.txt", outcome.failed.first().fileName)
            assertTrue(outcome.hasAttachmentFailures)
            // 失败后仍继续处理后面的文件：两个都尝试过。
            assertEquals(listOf("a.apk", "b.txt"), repo.uploadedFiles)
        }

    @Test
    fun createFailureSkipsUploads() =
        runTest {
            val repo = FakeRepository(createFails = true)
            val result =
                CreateReleaseUseCase(repo)(
                    OWNER,
                    REPO,
                    params(ReleaseAttachment("a.apk", "application/octet-stream", byteArrayOf(1))),
                )

            assertTrue(result is MutationResult.Failure)
            assertTrue(repo.uploadedFiles.isEmpty())
        }

    private fun params(vararg attachments: ReleaseAttachment) =
        CreateReleaseParams(
            tag = "v1.0.0",
            title = "Release",
            body = null,
            prerelease = false,
            attachments = attachments.toList(),
        )

    /** 只记录调用的假仓库：把不可幂等写替换成可断言的调用序列。 */
    private class FakeRepository(
        private val failingFileNames: Set<String> = emptySet(),
        private val createFails: Boolean = false,
    ) : DiscoverRepository {
        val uploadedFiles = mutableListOf<String>()
        val uploadedContentTypes = mutableListOf<String>()
        val uploadReleaseIds = mutableListOf<Long>()

        override fun featuredRepos(): List<FeaturedRepo> = emptyList()

        override fun observeItems(): Flow<List<DiscoverItem>> = flowOf(emptyList())

        override suspend fun refreshReleases(): NetworkResult<Int> = NetworkResult.Success(0)

        override suspend fun listReleases(
            owner: String,
            name: String,
            page: Int,
            perPage: Int,
            includePrerelease: Boolean,
        ): NetworkResult<List<ReleaseInfo>> = NetworkResult.Success(emptyList())

        override suspend fun listTags(
            owner: String,
            name: String,
            perPage: Int,
        ): NetworkResult<List<TagInfo>> = NetworkResult.Success(emptyList())

        override suspend fun createRelease(
            owner: String,
            name: String,
            params: CreateReleaseParams,
        ): MutationResult<CreatedRelease> =
            if (createFails) {
                MutationResult.Failure(MutationError.Validation(message = "tag_exists"))
            } else {
                MutationResult.Success(
                    CreatedRelease(
                        id = RELEASE_ID,
                        tagName = params.tag,
                        htmlUrl = "https://github.com/$owner/$name/releases/${params.tag}",
                        isPrerelease = params.prerelease,
                    ),
                )
            }

        override suspend fun uploadReleaseAsset(
            owner: String,
            name: String,
            releaseId: Long,
            attachment: ReleaseAttachment,
        ): MutationResult<UploadedAsset> {
            uploadedFiles += attachment.fileName
            uploadedContentTypes += attachment.contentType
            uploadReleaseIds += releaseId
            return if (attachment.fileName in failingFileNames) {
                MutationResult.Failure(MutationError.Unknown(message = "upload_failed"))
            } else {
                MutationResult.Success(
                    UploadedAsset(
                        name = attachment.fileName,
                        sizeBytes = attachment.sizeBytes,
                        downloadUrl = "https://x/${attachment.fileName}",
                    ),
                )
            }
        }

        override suspend fun recordRankSnapshots(
            repos: List<Pair<String, Int>>,
            today: String,
        ) = Unit

        override suspend fun rankStarDeltas(
            fullNames: List<String>,
            today: String,
            windowDays: Int,
        ): Map<String, Int> = emptyMap()

        override fun resolveDownloadLink(assetUrl: String): MirrorDownloadLink =
            MirrorDownloadLink(originalUrl = assetUrl, acceleratedUrl = null, mirrorName = null, isAccelerated = false)

        override fun buildShareText(item: DiscoverItem): String = ""
    }

    private companion object {
        const val OWNER = "Tommyface"
        const val REPO = "github-android-client"
        const val RELEASE_ID = 1L
    }
}
