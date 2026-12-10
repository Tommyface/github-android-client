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
 * 崩溃捕获：把崩溃记录写到诊断目录（应用私有目录，不上传）。
 *
 * v2（ACRA 整合）：
 *  - 每次崩溃一个文件 `crash-<时间戳>.txt`，保留最近 [MAX_CRASH_FILES] 条，供「导出崩溃日志」；
 *  - ACRA（[AcraCrashCapture]）负责采集，经本地 sender 映射为 [CrashRecord] 后复用本格式；
 *  - 崩溃处理器里**不做任何复杂操作**（不写网络、不加锁），写完即交回链路下一环。
 */
object CrashRecorder {
    /** 单条崩溃记录（ACRA 报告映射 / 自带处理器共用）。 */
    data class CrashRecord(
        val timeMillis: Long,
        val threadName: String,
        val exception: String,
        val message: String,
        val stackTrace: String,
        val deviceInfo: Map<String, String> = emptyMap(),
    )

    /**
     * 安装全局未捕获异常处理器。
     *
     * @param writeFallback ACRA 已接管采集时传 false（避免同一崩溃落两份）；
     *   仅当 ACRA 初始化失败时由自带处理器兜底写文件。
     */
    fun install(
        context: Context,
        logger: StructuredLogger,
        writeFallback: Boolean,
    ): Boolean =
        runCatching {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            // 设备信息在安装时算一次：崩溃处理器里不做多余的 PackageManager 调用。
            val deviceInfo = deviceInfo(context)
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    // 同时落一条结构化日志：崩溃摘要也能出现在导出的诊断报告里。
                    logger.error(
                        "crash",
                        mapOf(
                            "thread" to thread.name,
                            "exception" to throwable::class.java.name,
                            "message" to (throwable.message ?: ""),
                        ),
                    )
                    if (writeFallback) {
                        record(
                            context,
                            CrashRecord(
                                timeMillis = System.currentTimeMillis(),
                                threadName = thread.name,
                                exception = throwable::class.java.name,
                                message = throwable.message ?: "",
                                stackTrace = throwable.stackTraceToString(),
                                deviceInfo = deviceInfo,
                            ),
                        )
                    }
                }
                previous?.uncaughtException(thread, throwable)
            }
            true
        }.getOrDefault(false)

    /** 设备与版本信息（用于崩溃记录头部，尽量取、取不到就算了）。 */
    private fun deviceInfo(context: Context): Map<String, String> =
        runCatching {
            val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
            buildMap {
                put("model", Build.MODEL.orEmpty())
                put("brand", Build.BRAND.orEmpty())
                put("android", Build.VERSION.RELEASE.orEmpty())
                put("appVersion", pkg.versionName.orEmpty())
                put(
                    "versionCode",
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        pkg.longVersionCode.toString()
                    } else {
                        @Suppress("DEPRECATION")
                        pkg.versionCode.toString()
                    },
                )
            }.filterValues { it.isNotBlank() }
        }.getOrDefault(emptyMap())

    /** 写入一条崩溃记录（每崩溃一个文件，超量清理最旧的）。 */
    fun record(
        context: Context,
        record: CrashRecord,
    ): Boolean =
        runCatching {
            val dir = crashDir(context).apply { mkdirs() }
            File(dir, fileName(record.timeMillis)).writeText(formatCrashRecord(record))
            prune(dir)
            true
        }.getOrDefault(false)

    /** 全部崩溃记录文件（新 → 旧）。 */
    fun crashReports(context: Context): List<File> =
        crashDir(context)
            .listFiles { file -> file.name.startsWith(StructuredLogger.CRASH_PREFIX) && file.name.endsWith(StructuredLogger.LOG_SUFFIX) }
            ?.sortedByDescending { it.name }
            .orEmpty()

    /** 纯格式化：既有 crash.txt 字段（thread/time/exception/message/stack）+ 可选 device 行。 */
    fun formatCrashRecord(record: CrashRecord): String =
        buildString {
            append("thread: ").append(record.threadName).append('\n')
            append("time: ").append(record.timeMillis).append('\n')
            append("exception: ").append(record.exception).append('\n')
            append("message: ").append(record.message).append('\n')
            if (record.deviceInfo.isNotEmpty()) {
                append("device: ")
                record.deviceInfo.entries.joinTo(this, ", ") { (key, value) -> "$key=$value" }
                append('\n')
            }
            append("stack:\n").append(record.stackTrace).append('\n')
        }

    private fun crashDir(context: Context): File =
        File(File(context.filesDir, StructuredLogger.DIR_NAME), StructuredLogger.CRASH_DIR)

    private fun fileName(timeMillis: Long): String =
        StructuredLogger.CRASH_PREFIX + FILE_STAMP_FORMAT.format(Date(timeMillis)) + StructuredLogger.LOG_SUFFIX

    private fun prune(dir: File) {
        dir
            .listFiles { file -> file.name.startsWith(StructuredLogger.CRASH_PREFIX) }
            ?.sortedByDescending { it.name }
            ?.drop(MAX_CRASH_FILES)
            ?.forEach { it.delete() }
    }

    private val FILE_STAMP_FORMAT = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US)

    /** 本地保留的崩溃记录上限。 */
    const val MAX_CRASH_FILES = 10
}
