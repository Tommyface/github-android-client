/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.translate

/**
 * 翻译动作判定与目标语言解析（纯函数，可单测）。
 * ViewModel 依据这里的结论决定「直接翻译 / 提示下载模型 / 提示无需翻译」。
 */
object TranslationDecider {
    /**
     * 目标语言支持范围：离线翻译可选语言（中 / 英优先，附常用语种）。
     * 语言码与 ML Kit 语言码一致（BCP-47 主子标签）。
     */
    val supportedLanguages: List<String> =
        listOf("zh", "en", "ja", "ko", "fr", "de", "es", "ru")

    /** 检测到语言后的动作。[modelAvailable] 为目标语言模型是否已下载。 */
    fun decide(
        detected: String?,
        target: String,
        modelAvailable: Boolean,
    ): TranslateAction =
        when {
            detected == null -> TranslateAction.UNDETECTED
            detected == target -> TranslateAction.SAME_LANGUAGE
            !modelAvailable -> TranslateAction.NEEDS_DOWNLOAD
            else -> TranslateAction.TRANSLATE
        }

    /**
     * 目标语言解析：设置项优先（且必须是受支持语种），否则跟随系统语言；
     * 系统语言不受支持时回退英文。
     */
    fun resolveTargetCode(
        stored: String?,
        systemLanguage: String,
    ): String =
        when {
            stored != null && stored in supportedLanguages -> stored
            systemLanguage in supportedLanguages -> systemLanguage
            else -> "en"
        }
}

/** 翻译决策结果（语义化，不含文案）。 */
enum class TranslateAction {
    /** 直接翻译。 */
    TRANSLATE,

    /** 模型未下载，需先经用户二次确认再下载。 */
    NEEDS_DOWNLOAD,

    /** 正文已是目标语言，无需翻译。 */
    SAME_LANGUAGE,

    /** 无法识别正文语言。 */
    UNDETECTED,
}

/** 用户设置的翻译目标语言偏好（null = 跟随系统语言）。 */
interface TranslationPreferences {
    val targetLanguageCode: kotlinx.coroutines.flow.Flow<String?>

    /** 写入目标语言；传 null 表示恢复「跟随系统」。 */
    suspend fun setTargetLanguageCode(code: String?)
}
