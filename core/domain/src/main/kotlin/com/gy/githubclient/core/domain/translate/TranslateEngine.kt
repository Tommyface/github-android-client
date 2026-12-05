/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.translate

/**
 * 离线翻译引擎抽象（默认离线纪律）：
 * 实现必须完全在本机完成（ML Kit on-device），禁止引入云翻译 API。
 * 接口只依赖字符串语言码（BCP-47 主子标签，如 "zh" / "en"），不含 Android 类型。
 */
interface TranslateEngine {
    /** 识别正文主语言；无法识别（"und"）返回 null。 */
    suspend fun detectLanguage(text: String): String?

    /** 目标语言离线模型是否已下载。 */
    suspend fun isModelDownloaded(languageCode: String): Boolean

    /** 下载目标语言离线模型（大流量操作，调用前必须经用户二次确认）。 */
    suspend fun downloadModel(languageCode: String)

    /**
     * 翻译正文到目标语言；失败抛 [TranslationException]。
     *
     * [sourceLanguageCode] 是上一步 [detectLanguage] 的结论。**必须传**：
     * ML Kit 的 TranslatorOptions 要求同时指定源语言与目标语言，缺源语言时
     * getClient 直接抛异常——这正是"点了翻译什么都没发生"的来源之一。
     * 传 null 的实现应自行兜底（当前回退 en），而不是静默失败。
     */
    suspend fun translate(
        text: String,
        targetLanguageCode: String,
        sourceLanguageCode: String? = null,
    ): String
}

/** 翻译失败类别（语义化，界面层映射文案）。 */
enum class TranslationFailure {
    /** 模型下载失败（离线 / 网络中断）。 */
    MODEL_DOWNLOAD_FAILED,

    /** 网络不可用（模型未就绪时无法补齐）。 */
    NETWORK,

    /** 正文语言无法识别。 */
    UNDETECTED,

    /** 正文已是目标语言。 */
    SAME_LANGUAGE,

    /** 其他未分类失败。 */
    FAILED,

    /** 当前构建未内置离线翻译引擎（ghcDisableTranslate 构建）。 */
    UNAVAILABLE,

    /** 待翻译正文为空（README 还没加载出来 / 只有图片）。 */
    EMPTY_SOURCE,
}

/** 翻译环节失败（携带语义化类别，不携带文案）。 */
class TranslationException(
    val failure: TranslationFailure,
    cause: Throwable? = null,
) : Exception(failure.name, cause)
