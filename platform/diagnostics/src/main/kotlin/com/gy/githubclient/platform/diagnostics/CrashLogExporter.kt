/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.platform.diagnostics

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 一键导出最近 N 条崩溃记录为单个文本文件（供设置页分享）。
 *
 * 文件内容包含：版本号 / versionCode / 设备信息 / 堆栈 / 线程，整体过 [Redactor] 脱敏；
 * 写入 cacheDir/exports（FileProvider 已授权该目录），只在本机生成，不上传。
 */
class CrashLogExporter(
    private val context: Context,
) {
    /**
     * 导出最近 [maxRecords] 条崩溃记录，返回生成的文件；无记录时返回 null。
     */
    @Suppress("DEPRECATION")
    fun export(maxRecords: Int = DEFAULT_MAX_RECORDS): File? {
        val records = CrashRecorder.crashReports(context).take(maxRecords)
        if (records.isEmpty()) return null
        val packageInfo =
            runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val versionName = packageInfo?.versionName.orEmpty()
        val versionCode = packageInfo?.versionCode?.toString().orEmpty()
        val text =
            buildString {
                append("=== GitHub Android Client 崩溃日志 ===\n")
                append("version: ")
                    .append(versionName)
                    .append(" (versionCode ")
                    .append(versionCode)
                    .append(")\n")
                append("device: ")
                    .append(Build.MANUFACTURER)
                    .append(' ')
                    .append(Build.MODEL)
                    .append('\n')
                append("os: Android ")
                    .append(Build.VERSION.RELEASE)
                    .append(" (API ")
                    .append(Build.VERSION.SDK_INT)
                    .append(")\n")
                append("exportedAt: ").append(STAMP_FORMAT.format(Date())).append('\n')
                append("recordCount: ").append(records.size).append('\n')
                records.forEachIndexed { index, file ->
                    append("\n--- record ")
                        .append(index + 1)
                        .append('/')
                        .append(records.size)
                        .append(" : ")
                        .append(file.name)
                        .append(" ---\n")
                    append(runCatching { file.readText() }.getOrDefault(""))
                }
            }
        val dir = File(context.cacheDir, EXPORT_DIR).apply { mkdirs() }
        val file = File(dir, "crash-log-${STAMP_FORMAT.format(Date())}.txt")
        return runCatching {
            file.writeText(Redactor.redact(text))
            file
        }.getOrNull()
    }

    companion object {
        const val DEFAULT_MAX_RECORDS = CrashRecorder.MAX_CRASH_FILES
        const val EXPORT_DIR = "exports"

        private val STAMP_FORMAT = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
    }
}
