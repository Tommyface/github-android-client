/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.pat

import java.net.URLEncoder

/**
 * 一条细粒度 PAT 权限：URL 参数名 + 展示名 + 级别（read / write / admin）。
 *
 * 参数名必须与 GitHub 官方文档一致——每个权限在创建页上是**独立**的 query 参数
 * （`&contents=read&actions=read`），不是打包成一个 `permissions=` 列表。
 */
data class PatPermission(
    val param: String,
    val label: String,
    val level: String,
)

/**
 * 细粒度 PAT 创建模板。
 *
 * GitHub 2025-08 起支持在创建页用 query 参数预填名称、描述、有效期与权限，
 * 这是「不开放创建 API」前提下唯一能降低用户配置成本的路径：
 * 真正的创建动作仍然在网页完成，本应用只负责把参数拼对、把用户送过去。
 *
 * 参考：GitHub Docs · Pre-filling fine-grained personal access token details using URL parameters
 */
data class PatTemplate(
    val id: String,
    /** 预填到 Token name，英文短名，避免中文在 URL 里被反复转义。 */
    val tokenName: String,
    /** 预填到描述。 */
    val description: String,
    val expiresInDays: Int,
    val permissions: List<PatPermission>,
) {
    /** 拼出创建页链接；参数顺序与文档示例一致，便于对照排查。 */
    fun toUrl(): String =
        buildString {
            append(PatTemplateCatalog.CREATE_URL)
            append("?name=").append(encode(tokenName))
            append("&description=").append(encode(description))
            append("&expires_in=").append(expiresInDays)
            permissions.forEach { permission ->
                append('&').append(permission.param).append('=').append(permission.level)
            }
        }

    /** 手动勾选时对照的纯文本清单（复制到剪贴板 / 分享用）。 */
    fun toChecklist(): String =
        buildString {
            appendLine("Token: $tokenName")
            appendLine("Expires in: $expiresInDays days")
            appendLine("Permissions:")
            permissions.forEach { permission ->
                appendLine("- ${permission.param}: ${permission.level} (${permission.label})")
            }
        }
}

/**
 * 内置模板。顺序即页面顺序：从权限最小到最大，符合「先给最小可用」的习惯。
 *
 * 没有放 "notifications" 类配方：GitHub 的 fine-grained token 不支持通知端点，
 * 通知必须用 classic PAT（App 里已有这条独立路径）。
 */
object PatTemplateCatalog {
    const val CREATE_URL: String = "https://github.com/settings/personal-access-tokens/new"

    /** 只读：看代码、看 Issue、看 Actions 日志。 */
    private val READ_ONLY =
        PatTemplate(
            id = "readonly",
            tokenName = "GHC read-only",
            description = "Read repository contents and Actions logs for GitHub Workbench",
            expiresInDays = 30,
            permissions =
                listOf(
                    PatPermission(param = "contents", label = "Contents", level = "read"),
                    PatPermission(param = "actions", label = "Actions", level = "read"),
                ),
        )

    /** 日常开发：推代码、开 PR、提 Issue。 */
    private val DEVELOPER =
        PatTemplate(
            id = "developer",
            tokenName = "GHC developer",
            description = "Push code, open pull requests and issues for GitHub Workbench",
            expiresInDays = 30,
            permissions =
                listOf(
                    PatPermission(param = "contents", label = "Contents", level = "write"),
                    PatPermission(param = "pull_requests", label = "Pull requests", level = "write"),
                    PatPermission(param = "issues", label = "Issues", level = "write"),
                    PatPermission(param = "actions", label = "Actions", level = "read"),
                ),
        )

    /**
     * 全套：在开发权限之外，补上仓库设置读取与密钥管理。
     *
     * `keys` / `gpg_keys` 是**账户级**权限，只在 resource owner 选本人时可用；
     * 本应用的「开发者设置」页正是调这两个端点。
     */
    private val WORKBENCH =
        PatTemplate(
            id = "workbench",
            tokenName = "GHC workbench",
            description = "Full set for GitHub Workbench, including SSH and GPG key management",
            expiresInDays = 30,
            permissions =
                listOf(
                    PatPermission(param = "contents", label = "Contents", level = "write"),
                    PatPermission(param = "pull_requests", label = "Pull requests", level = "write"),
                    PatPermission(param = "issues", label = "Issues", level = "write"),
                    PatPermission(param = "actions", label = "Actions", level = "read"),
                    PatPermission(param = "administration", label = "Administration", level = "read"),
                    PatPermission(param = "keys", label = "Git SSH keys", level = "write"),
                    PatPermission(param = "gpg_keys", label = "GPG keys", level = "write"),
                ),
        )

    /** 必须放在最后：object 属性按文本顺序初始化，提前引用会拿到 null。 */
    val all: List<PatTemplate> = listOf(READ_ONLY, DEVELOPER, WORKBENCH)
}

/** 空格编码成 `+` 与文档示例一致；中文按 UTF-8 转义，创建页能正确还原。 */
private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
