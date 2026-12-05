/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.translate

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * [MlKitDelegate] 的 ML Kit 实现。
 * 所有模型与推理都在本机（on-device）；译文与正文不经任何网络服务，
 * ML Kit 模型下载是唯一一次联网动作（经用户二次确认后进行）。
 */
class MlKitDelegateImpl(
    private val ioContext: CoroutineContext = Dispatchers.IO,
) : MlKitDelegate {
    private val identifier = LanguageIdentification.getClient()
    private val modelManager: RemoteModelManager = RemoteModelManager.getInstance()

    override suspend fun detectLanguage(text: String): String? =
        identifier.identifyLanguage(text).await().takeIf { it != "und" }

    override suspend fun isModelDownloaded(languageCode: String): Boolean =
        modelManager
            .getDownloadedModels(TranslateRemoteModel::class.java)
            .await()
            .any { it.language == toMlKitLanguage(languageCode) }

    override suspend fun downloadModel(languageCode: String) {
        // 下载也要给全 source + target：TranslatorOptions 缺源语言时 downloadModelIfNeeded
        // 同样会失败（表现为"下载模型闪一下就报错"）。源语言取一个必然不同的常用语种。
        val options =
            TranslatorOptions
                .Builder()
                .setSourceLanguage(
                    if (toMlKitLanguage(languageCode) ==
                        TranslateLanguage.ENGLISH
                    ) {
                        TranslateLanguage.CHINESE
                    } else {
                        TranslateLanguage.ENGLISH
                    },
                ).setTargetLanguage(toMlKitLanguage(languageCode))
                .build()
        val translator = Translation.getClient(options)
        try {
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        } finally {
            translator.close()
        }
    }

    override fun supportsLanguage(languageCode: String): Boolean =
        TranslateLanguage.fromLanguageTag(languageCode) != null

    override suspend fun translate(
        text: String,
        sourceCode: String,
        targetCode: String,
    ): String =
        withContext(ioContext) {
            // 源语言与目标语言都必须显式给出：ML Kit 缺一个就在 getClient 抛异常，
            // 上层只会看到一个笼统的 FAILED——这就是"点翻译毫无反应"的成因之一。
            val options =
                TranslatorOptions
                    .Builder()
                    .setSourceLanguage(toMlKitLanguage(sourceCode))
                    .setTargetLanguage(toMlKitLanguage(targetCode))
                    .build()
            val translator = Translation.getClient(options)
            try {
                translator.translate(text).await()
            } finally {
                translator.close()
            }
        }

    /** 语言码 → ML Kit 常量；不支持时抛 IllegalArgumentException（引擎映射为 FAILED）。 */
    private fun toMlKitLanguage(code: String): String =
        TranslateLanguage.fromLanguageTag(code)
            ?: throw IllegalArgumentException("Unsupported translate language: $code")
}
