/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.data

import com.gy.githubclient.core.domain.library.TrackedAppRecorder
import com.gy.githubclient.feature.library.data.local.LibraryDao
import com.gy.githubclient.feature.library.data.local.TrackedAppEntity
import kotlinx.datetime.Clock

/**
 * 下载完成后把版本号登记进应用库。
 *
 * 之前台账里的 `installedVersion` 全靠用户在添加表单手填，装完不更新，
 * 于是「可更新 / 已是最新」的判断建立在一个人工输入的数字上——填错一次就永远不准。
 * 这里改为从已下载的 APK 里读包内 versionName：那是产物自带的事实，不需要用户参与。
 *
 * 版本读取以函数注入，判定逻辑因此不依赖 Android 框架，可在 JVM 单测里穷举；
 * 平台耦合只留在 DI 装配处（`ApkInspector.inspectApk`）。
 */
class TrackedAppRecorderImpl(
    private val dao: LibraryDao,
    private val apkFactsOf: suspend (apkPath: String) -> ApkSnapshot,
) : TrackedAppRecorder {
    override suspend fun recordDownloadedApk(
        owner: String,
        name: String,
        apkPath: String,
    ) {
        if (owner.isBlank() || name.isBlank() || apkPath.isBlank()) return

        val facts = apkFactsOf(apkPath)
        val version = facts.versionName?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val packageName = facts.packageName?.trim().orEmpty()

        val fullName = "$owner/$name"
        val existing = dao.byFullName(fullName)
        val entity =
            existing
                ?.copy(
                    installedVersion = version,
                    // 老记录可能没有包名，这里顺手补上；已经有就不覆盖（避免写进一个异常值）。
                    packageName = existing.packageName.ifBlank { packageName },
                )
                ?: TrackedAppEntity(
                    fullName = fullName,
                    owner = owner,
                    name = name,
                    displayName = name,
                    installedVersion = version,
                    abi = abiFromApkPath(apkPath),
                    addedAt = Clock.System.now().toString(),
                    packageName = packageName,
                )
        dao.upsert(entity)
    }
}

/** 从一个下载好的 APK 里读出的事实（只保留台账需要的那两个）。 */
data class ApkSnapshot(
    val packageName: String?,
    val versionName: String?,
)

/**
 * 从产物文件名推断 ABI（Release 资产名形如 `xxx-arm64-v8a.apk`）。
 * 推断不出就留空——空表示「不限 ABI」，比猜一个错的偏好更安全。
 *
 * `x86_64` 必须排在 `x86` 前面，否则会被子串匹配截胡。
 */
internal fun abiFromApkPath(path: String): String =
    listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86").firstOrNull { path.contains(it) } ?: ""
