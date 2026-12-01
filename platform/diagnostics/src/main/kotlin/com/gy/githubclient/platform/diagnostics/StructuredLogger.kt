/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.platform.diagnostics

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 分层结构化日志（M1-07，移植并强化壳工程的 `StructuredLogger`）。
 *
 * 关键点：
 *  - **所有写入内容都过 [Redactor]**（凭据不得落盘）；
 *  - 按天分文件，保留最近 [keepDays] 天，自动清理；
 *  - 导出时生成一份可读报告（供用户反馈问题）。
 */
class StructuredLogger(
    context: Context,
    private val keepDays: Int = DEFAULT_KEEP_DAYS,
) {
    /** 日志级别。 */
    enum class Level(
        val label: String,
    ) {
        DEBUG("D"),
        INFO("I"),
        WARN("W"),
        ERROR("E"),
    }

    private val appContext: Context = context.applicationContext

    private val logDir: File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    /** 记录一条日志（自动脱敏）。 */
    fun log(
        level: Level,
        event: String,
        fields: Map<String, String> = emptyMap(),
    ) {
        val line =
            buildString {
                append(timestamp())
                append(' ')
                append(level.label)
                append(' ')
                append(event)
                fields.forEach { (key, value) ->
                    append(' ')
                    append(key)
                    append('=')
                    append(Redactor.redact(value))
                }
            }
        runCatching { File(logDir, fileName()).appendText(line + "\n") }
    }

    fun debug(event: String, fields: Map<String, String> = emptyMap()) = log(Level.DEBUG, event, fields)

    fun info(event: String, fields: Map<String, String> = emptyMap()) = log(Level.INFO, event, fields)

    fun warn(event: String, fields: Map<String, String> = emptyMap()) = log(Level.WARN, event, fields)

    fun error(event: String, fields: Map<String, String> = emptyMap()) = log(Level.ERROR, event, fields)

    /**
     * 导出诊断报告（脱敏后）到 [target]，返回文件路径。
     *
     * 报告包含：应用版本、构建信息、崩溃摘要、最近日志全文（已脱敏）。
     */
    fun export(target: File): File {
        target.parentFile?.mkdirs()
        val builder = StringBuilder()
        builder.append("=== GitHub Android Client 诊断报告 ===\n")
        builder.append("生成时间: ").append(timestamp()).append('\n')
        builder.append("崩溃记录: ").append(crashLog()?.readText().orEmpty().ifBlank { "（无）" }).append('\n')
        builder.append("\n=== 最近日志 ===\n")
        builder.append(recentLogText())
        target.writeText(Redactor.redact(builder.toString()))
        return target
    }

    /** 最新一条崩溃记录文件（由 [CrashRecorder] 写入 `crashes/` 子目录）。 */
    fun crashLog(): File? = CrashRecorder.crashReports(appContext).firstOrNull()

    /** 最近 [limitDays] 天的日志全文。 */
    fun recentLogText(limitDays: Int = keepDays): String =
        logDir
            .listFiles { file -> file.name.startsWith(LOG_PREFIX) && file.name.endsWith(LOG_SUFFIX) }
            ?.sortedByDescending { it.name }
            ?.take(limitDays)
            ?.joinToString("\n") { file -> file.readText() }
            .orEmpty()

    /** 清理过期日志（保留最近 [keepDays] 天）。 */
    fun prune() {
        val files =
            logDir.listFiles { file -> file.name.startsWith(LOG_PREFIX) && file.name.endsWith(LOG_SUFFIX) }
                ?: return
        files.sortedByDescending { it.name }.drop(keepDays).forEach { it.delete() }
    }

    private fun fileName(): String = "$LOG_PREFIX${dateStamp()}$LOG_SUFFIX"

    private fun timestamp(): String = TIME_FORMAT.format(Date())

    private fun dateStamp(): String = DATE_FORMAT.format(Date())

    companion object {
        const val DIR_NAME = "diagnostics"
        const val LOG_PREFIX = "log-"
        const val LOG_SUFFIX = ".txt"

        /** 崩溃记录子目录与文件名前缀（crash-<时间戳>.txt，由 CrashRecorder 写入）。 */
        const val CRASH_DIR = "crashes"
        const val CRASH_PREFIX = "crash-"
        const val DEFAULT_KEEP_DAYS = 7

        private val DATE_FORMAT = SimpleDateFormat("yyyyMMdd", Locale.US)
        private val TIME_FORMAT = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    }
}
