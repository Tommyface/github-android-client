/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.gy.githubclient.feature.library.domain.model.TrackedApp

@Entity(tableName = "tracked_apps")
data class TrackedAppEntity(
    @PrimaryKey val fullName: String,
    val owner: String,
    val name: String,
    val displayName: String,
    val installedVersion: String,
    val abi: String,
    val addedAt: String,
    /**
     * 本机包名（如 `com.gy.githubclient`）。
     *
     * 空表示未知——早期记录没有这个信息，对账时跳过，不做「已卸载」的误判。
     * 下载时由 `ApkInspector` 从 APK 里读出并写入。
     */
    val packageName: String = "",
)

fun TrackedApp.toEntity(): TrackedAppEntity =
    TrackedAppEntity(
        fullName = fullName,
        owner = owner,
        name = name,
        displayName = displayName,
        installedVersion = installedVersion,
        abi = abi,
        addedAt = addedAt,
        packageName = packageName,
    )

fun TrackedAppEntity.toDomain(): TrackedApp =
    TrackedApp(
        owner = owner,
        name = name,
        displayName = displayName,
        installedVersion = installedVersion,
        abi = abi,
        addedAt = addedAt,
        packageName = packageName,
    )
