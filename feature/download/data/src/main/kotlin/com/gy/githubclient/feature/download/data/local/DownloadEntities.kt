/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.gy.githubclient.feature.download.domain.model.DownloadRequest
import com.gy.githubclient.feature.download.domain.model.DownloadStatus
import com.gy.githubclient.feature.download.domain.model.DownloadTask

@Suppress("LongParameterList")
@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val id: String,
    val url: String,
    val fileName: String,
    val suggestedFileName: String?,
    val repoOwner: String?,
    val repoName: String?,
    val releaseTag: String?,
    val assetId: Long,
    val totalBytes: Long,
    val useMirror: Boolean,
    val status: String,
    val bytesDownloaded: Long,
    val totalBytesActual: Long?,
    val percent: Int?,
    val filePath: String?,
    val error: String?,
    val createdAt: String,
    val updatedAt: String,
    val mirrorName: String?,
    val expectedSha256: String? = null,
    /**
     * 该任务是否要求「签名必须等于本 App 证书」。
     *
     * 只有自更新包为 true；旧版本升级上来的行一律 0（false），
     * 语义是"不按本 App 指纹拦第三方 APK"——这正是修复前缺的那一维。
     */
    @ColumnInfo(defaultValue = "0")
    val requireOwnSignature: Boolean = false,
)

fun DownloadTask.toEntity(): DownloadTaskEntity =
    DownloadTaskEntity(
        id = id,
        url = request.url,
        fileName = request.fileName,
        suggestedFileName = request.suggestedFileName,
        repoOwner = request.repoOwner,
        repoName = request.repoName,
        releaseTag = request.releaseTag,
        assetId = request.assetId,
        totalBytes = request.totalBytes,
        useMirror = request.useMirror,
        expectedSha256 = request.expectedSha256,
        requireOwnSignature = request.requireOwnSignature,
        status = status.name,
        bytesDownloaded = bytesDownloaded,
        totalBytesActual = totalBytes,
        percent = percent,
        filePath = filePath,
        error = error,
        createdAt = createdAt,
        updatedAt = updatedAt,
        mirrorName = mirrorName,
    )

fun DownloadTaskEntity.toDomain(): DownloadTask =
    DownloadTask(
        id = id,
        request =
            DownloadRequest(
                url = url,
                fileName = fileName,
                suggestedFileName = suggestedFileName,
                repoOwner = repoOwner,
                repoName = repoName,
                releaseTag = releaseTag,
                assetId = assetId,
                totalBytes = totalBytes,
                useMirror = useMirror,
                expectedSha256 = expectedSha256,
                requireOwnSignature = requireOwnSignature,
            ),
        status = DownloadStatus.fromWire(status),
        bytesDownloaded = bytesDownloaded,
        totalBytes = totalBytesActual,
        percent = percent,
        filePath = filePath,
        error = error,
        createdAt = createdAt,
        updatedAt = updatedAt,
        mirrorName = mirrorName,
    )
