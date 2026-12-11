/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.manifest

/**
 * 提交给 GitHub 的 GitHub App manifest。
 *
 * 只暴露本应用真正会写进 manifest 的字段：GitHub 接受的是一个 JSON blob（表单字段名 `manifest`），
 * 其余能力（webhook、post_install 等）都可以在网页端事后补，没必要在这里铺开。
 *
 * `metadata:read` 是 GitHub 的强制项，无论选什么权限都必须带上，所以写在默认值里而不是给用户勾。
 */
data class AppManifest(
    val name: String,
    val homepageUrl: String,
    val redirectUrl: String,
    val public: Boolean = false,
    val permissions: Map<String, String> = DEFAULT_PERMISSIONS,
) {
    /**
     * 手写 JSON：域层不引 kotlinx.serialization，字段固定且少，多一个依赖不划算。
     * 值来自用户输入的 App 名称，必须转义，否则会让整段 manifest 变成非法 JSON。
     */
    fun toJson(): String {
        val permissionsJson = permissions.entries.joinToString(",") { (key, level) -> "${quote(key)}:${quote(level)}" }
        return buildString {
            append('{')
            append("\"name\":").append(quote(name))
            append(",\"url\":").append(quote(homepageUrl))
            append(",\"redirect_url\":").append(quote(redirectUrl))
            append(",\"public\":").append(public)
            append(",\"default_permissions\":{").append(permissionsJson).append('}')
            append(",\"default_events\":[]")
            append('}')
        }
    }

    companion object {
        /** 只读配方：能读仓库内容与元数据，不改任何东西。 */
        val DEFAULT_PERMISSIONS: Map<String, String> = mapOf("contents" to "read", "metadata" to "read")

        /** 需要写仓库时把 contents 提到 write，metadata 仍是必带的 read。 */
        val WRITE_PERMISSIONS: Map<String, String> = mapOf("contents" to "write", "metadata" to "read")
    }
}

/** 最小 JSON 字符串转义：只处理会破坏结构的 `\` 与 `"`，以及控制字符。 */
internal fun quote(value: String): String =
    buildString {
        append('"')
        value.forEach { ch ->
            when {
                ch == '"' -> append("\\\"")
                ch == '\\' -> append("\\\\")
                ch == '\n' -> append("\\n")
                ch == '\r' -> append("\\r")
                ch == '\t' -> append("\\t")
                ch < ' ' -> append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                else -> append(ch)
            }
        }
        append('"')
    }
