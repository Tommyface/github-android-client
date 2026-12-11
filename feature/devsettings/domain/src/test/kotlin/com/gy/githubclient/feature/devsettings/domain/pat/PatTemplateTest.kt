/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.pat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 细粒度 PAT 模板的链接拼装测试。
 *
 * 这条链路唯一的出错点就是「参数名写错」和「编码不对」——两者都会让用户在 GitHub
 * 创建页看到一个空的、或权限缺项的表格，而服务端不会报错。所以逐项断言。
 */
class PatTemplateTest {
    @Test
    fun urlPrefillsNameDescriptionAndExpiry() {
        val url = PatTemplateCatalog.all.first { it.id == "readonly" }.toUrl()
        assertTrue(url.startsWith(PatTemplateCatalog.CREATE_URL + "?"))
        assertTrue(url.contains("name=GHC+read-only"))
        assertTrue(url.contains("description="))
        assertTrue(url.contains("expires_in=30"))
    }

    @Test
    fun urlEmitsOneParameterPerPermission() {
        val template = PatTemplateCatalog.all.first { it.id == "developer" }
        val url = template.toUrl()
        for (permission in template.permissions) {
            assertTrue(
                "缺少权限参数 ${permission.param}",
                url.contains("&${permission.param}=${permission.level}"),
            )
        }
        // 权限必须逐项给出，不能被打包成 permissions= 这种形式。
        assertFalse(url.contains("permissions="))
    }

    @Test
    fun urlEncodesSpacesAndNonAscii() {
        val template =
            PatTemplate(
                id = "probe",
                tokenName = "有 空格",
                description = "a b",
                expiresInDays = 7,
                permissions = emptyList(),
            )
        val url = template.toUrl()
        assertTrue(url.contains("name=%E6%9C%89+%E7%A9%BA%E6%A0%BC"))
        assertTrue(url.contains("description=a+b"))
    }

    @Test
    fun checklistListsEveryPermission() {
        val template = PatTemplateCatalog.all.first { it.id == "workbench" }
        val text = template.toChecklist()
        assertTrue(text.contains("Token: ${template.tokenName}"))
        for (permission in template.permissions) {
            assertTrue(text.contains("- ${permission.param}: ${permission.level}"))
        }
    }

    @Test
    fun catalogHasThreeDistinctTemplates() {
        val ids = PatTemplateCatalog.all.map { it.id }
        assertEquals(3, ids.size)
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun workbenchTemplateCoversKeyManagement() {
        val params =
            PatTemplateCatalog.all
                .first { it.id == "workbench" }
                .permissions
                .map { it.param }
                .toSet()
        assertTrue(params.containsAll(setOf("keys", "gpg_keys")))
        assertTrue(params.contains("contents"))
    }

    @Test
    fun everyLevelIsOneGitHubAccepts() {
        val allowed = setOf("read", "write", "admin")
        for (permission in PatTemplateCatalog.all.flatMap { it.permissions }) {
            assertTrue("非法级别 ${permission.level}", permission.level in allowed)
        }
    }
}
