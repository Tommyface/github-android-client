/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.data.manifest

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.gy.githubclient.feature.devsettings.domain.manifest.CreatedApp
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * 本机创建的 GitHub App 凭据。
 *
 * **这类凭据一旦泄露等于 App 身份被冒用**，所以和登录 token 一样走 Keystore 主密钥加密的偏好文件，
 * 明文不落磁盘；只读出一份 [CreatedApp] 给 UI，私钥与 client_secret 不出本类。
 */
@Serializable
internal data class StoredAppCredentials(
    val id: Long,
    val slug: String,
    val htmlUrl: String,
    val clientId: String,
    val clientSecret: String,
    val privateKeyPem: String,
    val createdAt: String? = null,
)

internal class AppCredentialVault(
    context: Context,
) {
    private val appContext: Context = context.applicationContext ?: context

    /**
     * 加密 prefs 打开失败（换机恢复、ROM 差异导致主密钥失效）时降级为 null：
     * 页面显示「本机没有已创建的 App」，用户重新走一次 manifest flow 即可，绝不因此崩溃。
     */
    private val prefs: SharedPreferences? =
        runCatching {
            val masterKey =
                MasterKey
                    .Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
            EncryptedSharedPreferences.create(
                appContext,
                PREF_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }.getOrNull()

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    private val serializer = ListSerializer(StoredAppCredentials.serializer())

    fun save(
        app: CreatedApp,
        clientSecret: String,
        privateKeyPem: String,
    ) {
        val storage = prefs ?: return
        val credentials =
            StoredAppCredentials(
                id = app.id,
                slug = app.slug,
                htmlUrl = app.htmlUrl,
                clientId = app.clientId,
                clientSecret = clientSecret,
                privateKeyPem = privateKeyPem,
                createdAt = app.createdAt,
            )
        val current = loadAll().filterNot { it.id == credentials.id }
        storage.edit().putString(KEY_APPS, json.encodeToString(serializer, current + credentials)).apply()
    }

    fun summaries(): List<CreatedApp> =
        loadAll().map { stored ->
            CreatedApp(
                id = stored.id,
                slug = stored.slug,
                htmlUrl = stored.htmlUrl,
                clientId = stored.clientId,
                createdAt = stored.createdAt,
            )
        }

    fun delete(appId: Long) {
        val storage = prefs ?: return
        val remaining = loadAll().filterNot { it.id == appId }
        storage.edit().putString(KEY_APPS, json.encodeToString(serializer, remaining)).apply()
    }

    private fun loadAll(): List<StoredAppCredentials> {
        val storage = prefs ?: return emptyList()
        val raw = storage.getString(KEY_APPS, null)?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
    }

    private companion object {
        const val PREF_NAME = "app_credentials_prefs"
        const val KEY_APPS = "created_apps_json"
    }
}
