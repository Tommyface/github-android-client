/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gy.githubclient.feature.auth.domain.model.TokenChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * SecureTokenStore 损坏兜底回归（v0.19.6 启动闪退修复）：
 * Robolectric 下 AndroidKeyStore 不可用，EncryptedSharedPreferences/MasterKey 构造必然失败
 * ——这恰好复现了真机上 Keystore 密钥失效/密文损坏（AEADBadTagException）的路径：
 * 断言构造不抛异常、读到未登录空态、CrashRecorder 留痕、兜底存储可写可读可清。
 */
@RunWith(RobolectricTestRunner::class)
class SecureTokenStoreCorruptionFallbackTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun crashDir(): File = File(File(context.filesDir, "diagnostics"), "crashes")

    @Test
    fun `corrupt encrypted prefs degrade to signed-out empty state instead of crashing`() {
        val store = SecureTokenStore(context)

        assertNull(store.getToken(TokenChannel.PRIMARY))
        assertNull(store.getToken(TokenChannel.NOTIFICATION))
        assertNull(store.getAuthMethod())
        assertNull(store.getTotpSecret())
        assertNull(store.loadActiveLogin())
        assertEquals(emptyList<Any>(), store.loadAccounts())
        assertEquals(0, store.getTotpAttemptState().consecutiveFailures)
    }

    @Test
    fun `corruption is recorded via CrashRecorder`() {
        crashDir().listFiles()?.forEach { it.delete() }
        val store = SecureTokenStore(context)

        assertTrue(crashDir().listFiles().orEmpty().isNotEmpty())
        val text =
            crashDir()
                .listFiles()
                .orEmpty()
                .maxBy { it.name }
                .readText()
        assertTrue(text.contains("secure-token-store corrupt"))
        assertTrue(text.contains("AEADBadTag") || text.contains("Exception"))
        store.getToken(TokenChannel.PRIMARY)
    }

    @Test
    fun `fallback storage remains writable and clearable after corruption`() {
        val store = SecureTokenStore(context)

        store.saveToken(TokenChannel.PRIMARY, "fresh-pat-token")
        assertEquals("fresh-pat-token", store.getToken(TokenChannel.PRIMARY))

        store.saveAccounts(emptyList())
        store.saveActiveLogin(null)
        store.clearAll()
        assertNull(store.getToken(TokenChannel.PRIMARY))
    }
}
