/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.platform.diagnostics

import android.content.Context
import org.acra.ACRA
import org.acra.ReportField
import org.acra.config.CoreConfigurationBuilder
import org.acra.data.StringFormat
import org.acra.plugins.SimplePluginLoader
import org.acra.sender.ReportSender
import org.acra.sender.ReportSenderFactory

/**
 * ACRA 本地留痕接入（不引入 acra-http 等任何网络上报 sender）。
 *
 * 与 [CrashRecorder] 的整合方式：
 *  - ACRA 负责**采集**（堆栈、线程、设备与版本字段），进程内零上传；
 *  - 自定义 [LocalCrashReportSender] 把 ACRA 报告**映射**为 [CrashRecorder.CrashRecord]，
 *    复用 CrashRecorder 既有的落盘格式与目录，不另建第二套留痕；
 *  - 初始化失败一律静默（返回 false），不影响主流程。
 *
 * 必须在 `attachBaseContext` 里调用（早于其他初始化），让 ACRA 先装好
 * 默认异常处理器，随后 `CrashRecorder.install` 再包一层。
 */
object AcraCrashCapture {
    /**
     * 初始化 ACRA（仅采集 + 本地 sender），返回是否成功。
     */
    fun install(app: android.app.Application): Boolean =
        runCatching {
            val config =
                CoreConfigurationBuilder()
                    .withReportFormat(StringFormat.KEY_VALUE_LIST)
                    // 本地留痕：不发送到任何服务端；sender 也只有本地映射这一个。
                    .withSendReportsInDevMode(false)
                    .withAlsoReportToAndroidFramework(false)
                    // 只采集导出所需的字段，少收集少留痕（不含 SharedPreferences/Logcat 等）。
                    .withReportContent(
                        listOf(
                            ReportField.STACK_TRACE,
                            ReportField.THREAD_DETAILS,
                            ReportField.PHONE_MODEL,
                            ReportField.BRAND,
                            ReportField.PRODUCT,
                            ReportField.ANDROID_VERSION,
                            ReportField.APP_VERSION_NAME,
                            ReportField.APP_VERSION_CODE,
                            ReportField.USER_CRASH_DATE,
                        ),
                    )
                    // 显式指定插件加载器：除本地映射 sender 外不加载任何其他 sender。
                    .withPluginLoader(SimplePluginLoader(LocalCrashReportSenderFactory::class.java))
            ACRA.init(app, config, false)
            true
        }.getOrDefault(false)
}

/** ACRA 本地映射 sender 工厂。 */
class LocalCrashReportSenderFactory : ReportSenderFactory {
    override fun create(
        context: Context,
        config: org.acra.config.CoreConfiguration,
    ): ReportSender = LocalCrashReportSender()
}

/**
 * 把 ACRA 报告落地为 [CrashRecorder] 的本地崩溃记录（写应用私有目录，不上传）。
 */
class LocalCrashReportSender : ReportSender {
    override fun send(
        context: Context,
        errorContent: org.acra.data.CrashReportData,
    ) {
        runCatching {
            // v0.21.11：此前这里直接取 STACK_TRACE，恒为空——配置用了 KEY_VALUE_LIST，
            // ACRA 在交给 sender 之前已把整份报告格式化成一段文本，单字段就取不到了。
            // 结果是导出的崩溃记录十条全是空壳，等于诊断能力为零。
            // 现在取不到就退回整份报告文本：宁多不漏，至少要能看见。
            val rawStack =
                runCatching { errorContent.getString(ReportField.STACK_TRACE) }
                    .getOrNull()
                    .orEmpty()
            val stack =
                rawStack.ifBlank {
                    runCatching { errorContent.toJsonString() }.getOrDefault("")
                }
            val firstLine = if (rawStack.isNotBlank()) rawStack.lineSequence().firstOrNull().orEmpty() else ""
            val device =
                buildMap {
                    put("model", errorContent.getString(ReportField.PHONE_MODEL).orEmpty())
                    put("brand", errorContent.getString(ReportField.BRAND).orEmpty())
                    put("android", errorContent.getString(ReportField.ANDROID_VERSION).orEmpty())
                    put("appVersion", errorContent.getString(ReportField.APP_VERSION_NAME).orEmpty())
                    put("versionCode", errorContent.getString(ReportField.APP_VERSION_CODE).orEmpty())
                }.filterValues { it.isNotBlank() }
            CrashRecorder.record(
                context,
                CrashRecorder.CrashRecord(
                    timeMillis = System.currentTimeMillis(),
                    threadName = parseThreadName(errorContent.getString(ReportField.THREAD_DETAILS)),
                    exception = parseExceptionName(firstLine),
                    message = parseExceptionMessage(firstLine),
                    stackTrace = stack,
                    deviceInfo = device,
                ),
            )
        }
    }

    /** THREAD_DETAILS 是 `{"id":..,"name":"main",...}` 的 JSON 串。 */
    private fun parseThreadName(details: String?): String =
        runCatching { org.json.JSONObject(details ?: "").optString("name") }.getOrDefault("")

    /** 堆栈首行形如 `java.lang.RuntimeException: boom`。 */
    private fun parseExceptionName(firstLine: String): String = firstLine.substringBefore(": ").trim()

    private fun parseExceptionMessage(firstLine: String): String =
        firstLine.substringAfter(": ", "").trim()
}
