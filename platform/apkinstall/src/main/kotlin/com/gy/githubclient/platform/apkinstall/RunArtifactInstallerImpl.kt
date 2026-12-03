/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.platform.apkinstall

import android.content.Context
import com.gy.githubclient.core.domain.download.ArtifactInstallResult
import com.gy.githubclient.core.domain.download.RunArtifactInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile

/**
 * CI 产物安装器（M20）：下载 artifact zip → 解出 APK → 拉起系统安装器。
 *
 * 关键约束：
 * - artifact 下载**必须带 token**，且 GitHub 会 302 到签名 URL（该 URL 不要带 token）；
 * - 解压目标必须在 FileProvider 白名单内（`cacheDir/exports/`），否则系统安装器读不到文件；
 * - 下载先写 `.part` 再 rename，避免半截文件被当成完整包安装；
 * - 单个产物超过 [MAX_ZIP_BYTES] 直接拒绝，防止把 cache 撑爆（常见 APK 产物 20–80 MB）。
 */
class RunArtifactInstallerImpl(
    private val context: Context,
    private val tokenProvider: suspend () -> String?,
) : RunArtifactInstaller {
    override suspend fun install(zipUrl: String): ArtifactInstallResult =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, EXPORT_DIR).apply { mkdirs() }
            val zip = File(dir, "artifact-${System.currentTimeMillis()}.zip")

            // token 只在挂起上下文里取一次，下载函数本身保持非挂起（走阻塞 IO + Dispatchers.IO）。
            val token = tokenProvider()
            val downloadError =
                runCatching { download(zipUrl, zip, token) }
                    .getOrElse { it.message ?: "产物下载失败" }
            if (downloadError != null) {
                zip.delete()
                return@withContext ArtifactInstallResult.Failed(
                    ArtifactInstallResult.Failed.Code.DOWNLOAD_FAILED,
                    downloadError,
                )
            }

            val apk =
                runCatching { extractFirstApk(zip, dir) }
                    .getOrNull()
            zip.delete()
            if (apk == null) {
                return@withContext ArtifactInstallResult.Failed(
                    ArtifactInstallResult.Failed.Code.NO_APK_IN_ZIP,
                    "这个产物里没有 APK（可能只是日志或测试报告）",
                )
            }

            when (val verdict = InstallGuard(context).checkAny(apk.absolutePath)) {
                is InstallGuard.Result.Allowed -> {
                    context.startActivity(InstallGuard(context).installIntent(apk.absolutePath))
                    ArtifactInstallResult.Launched(apk.absolutePath)
                }
                is InstallGuard.Result.Rejected -> {
                    val code =
                        if (verdict.action == InstallGuard.Result.Action.GRANT_UNKNOWN_APPS) {
                            ArtifactInstallResult.Failed.Code.NEED_PERMISSION
                        } else {
                            ArtifactInstallResult.Failed.Code.INSTALL_REJECTED
                        }
                    ArtifactInstallResult.Failed(code, verdict.message)
                }
            }
        }

    /**
     * HTTP 下载；GitHub 的 artifact 端点需要 Bearer，重定向到签名 URL 后不再需要。
     *
     * 返回**错误文案**而不是抛异常：HTTP 非 2xx、产物过大、产物为空、写盘失败
     * 都是可预期的业务失败，调用方要原样展示给用户；真正的编程错误（如 URL 非法）
     * 仍会以异常抛出，由上层 runCatching 兜住。
     */
    private fun download(
        url: String,
        dest: File,
        token: String?,
    ): String? {
        val part = File(dest.parentFile, "${dest.name}.part")
        part.delete()
        val connection =
            (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                token?.takeIf { it.isNotBlank() }?.let {
                    setRequestProperty("Authorization", "Bearer $it")
                }
            }
        try {
            val code = connection.responseCode
            if (code !in 200..299) return "HTTP $code：产物可能已过期或没有权限"
            val length = connection.contentLengthLong
            if (length > MAX_ZIP_BYTES) return "产物过大（${length / 1024 / 1024} MB），已跳过"
            connection.inputStream.use { input ->
                part.outputStream().use { output -> input.copyTo(output, DEFAULT_BUFFER_SIZE) }
            }
            if (part.length() <= 0L) return "产物为空"
            if (!part.renameTo(dest)) return "无法写入临时文件"
            return null
        } finally {
            connection.disconnect()
            part.delete()
        }
    }

    /** 解出 zip 里第一个 .apk；同名文件先清理，避免装到上一次的旧包。 */
    private fun extractFirstApk(zip: File, dir: File): File? {
        ZipFile(zip).use { archive ->
            val entry =
                archive.entries().asSequence().firstOrNull {
                    !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true)
                } ?: return null
            val name = entry.name.substringAfterLast('/').ifBlank { "artifact.apk" }
            val out = File(dir, name)
            if (out.exists()) out.delete()
            archive.getInputStream(entry).use { input ->
                out.outputStream().use { output -> input.copyTo(output, DEFAULT_BUFFER_SIZE) }
            }
            return out.takeIf { it.length() > 0L }
        }
    }

    private companion object {
        const val EXPORT_DIR = "exports"
        const val MAX_ZIP_BYTES = 512L * 1024 * 1024
    }
}
