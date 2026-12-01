/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.data

import com.gy.githubclient.feature.auth.domain.model.AuthMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 账号切换纯逻辑单测：token 源切换、活跃账号移除降级、并发串行化。 */
class AccountRegistryTest {
    private val storage = InMemoryAccountStorage()

    private fun record(
        login: String,
        token: String = "token-$login",
    ): AccountRecord =
        AccountRecord(
            login = login,
            displayName = null,
            avatarUrl = null,
            htmlUrl = "https://github.com/$login",
            primaryToken = token,
            notificationToken = null,
            method = AuthMethod.PAT,
            scopes = emptyList(),
        )

    @Test
    fun `switch changes active token source`() =
        runTest {
            val registry = AccountRegistry(storage)
            registry.upsert(record("alice"), makeActive = true)
            registry.upsert(record("bob"), makeActive = false)

            assertEquals("token-alice", registry.activePrimaryToken())
            assertEquals(AccountRegistryResult.Switched("bob"), registry.switch("bob"))
            assertEquals("token-bob", registry.activePrimaryToken())
            // 其它账号凭据不受切换影响。
            assertEquals(
                "token-alice",
                registry.currentAccounts().first { it.login == "alice" }.primaryToken,
            )
        }

    @Test
    fun `switch unknown login returns NotFound`() =
        runTest {
            val registry = AccountRegistry(storage)
            registry.upsert(record("alice"), makeActive = true)
            assertEquals(AccountRegistryResult.NotFound, registry.switch("ghost"))
            assertEquals("alice", registry.currentActiveLogin())
        }

    @Test
    fun `remove active account falls back to next`() =
        runTest {
            val registry = AccountRegistry(storage)
            registry.upsert(record("alice"), makeActive = true)
            registry.upsert(record("bob"), makeActive = false)

            val result = registry.remove("alice")
            assertTrue(result is AccountRegistryResult.RemovedSwitchedTo)
            assertEquals("bob", (result as AccountRegistryResult.RemovedSwitchedTo).login)
            assertEquals("token-bob", registry.activePrimaryToken())
            assertEquals(listOf("bob"), storage.savedLogins)
        }

    @Test
    fun `remove last account signs out`() =
        runTest {
            val registry = AccountRegistry(storage)
            registry.upsert(record("alice"), makeActive = true)

            assertEquals(AccountRegistryResult.RemovedSignedOut, registry.remove("alice"))
            assertNull(registry.activePrimaryToken())
            assertNull(registry.currentActiveLogin())
            assertTrue(storage.savedLogins.isEmpty())
        }

    @Test
    fun `remove non-active account keeps active untouched`() =
        runTest {
            val registry = AccountRegistry(storage)
            registry.upsert(record("alice"), makeActive = true)
            registry.upsert(record("bob"), makeActive = false)

            assertEquals(AccountRegistryResult.RemovedOther, registry.remove("bob"))
            assertEquals("alice", registry.currentActiveLogin())
            assertEquals("token-alice", registry.activePrimaryToken())
        }

    @Test
    fun `remove unknown login returns NotFound`() =
        runTest {
            val registry = AccountRegistry(storage)
            registry.upsert(record("alice"), makeActive = true)
            assertEquals(AccountRegistryResult.NotFound, registry.remove("ghost"))
        }

    @Test
    fun `clearNotificationToken only touches target account`() =
        runTest {
            val registry = AccountRegistry(storage)
            registry.upsert(record("alice").copy(notificationToken = "n1"), makeActive = true)
            registry.upsert(record("bob").copy(notificationToken = "n2"), makeActive = false)

            registry.clearNotificationToken("bob")
            assertNull(registry.currentAccounts().first { it.login == "bob" }.notificationToken)
            assertEquals("n1", registry.currentAccounts().first { it.login == "alice" }.notificationToken)
        }

    @Test
    fun `concurrent switches serialize to a consistent state`() =
        runTest {
            val registry = AccountRegistry(storage)
            repeat(5) { registry.upsert(record("user$it"), makeActive = false) }

            val results =
                (0 until 100)
                    .map { i ->
                        async(Dispatchers.IO) { registry.switch("user${i % 5}") }
                    }.awaitAll()

            assertTrue(results.all { it is AccountRegistryResult.Switched })
            val active = registry.currentActiveLogin()
            assertTrue(active in (0 until 5).map { "user$it" })
            assertEquals("token-$active", registry.activePrimaryToken())
            // 最终活跃账号与存储一致，列表完整无损坏。
            assertEquals(active, storage.activeLogin)
            assertEquals(5, registry.currentAccounts().size)
        }

    @Test
    fun `concurrent remove keeps list consistent`() =
        runTest {
            val registry = AccountRegistry(storage)
            repeat(10) { registry.upsert(record("user$it"), makeActive = it == 0) }

            (1 until 10)
                .map { i ->
                    async(Dispatchers.IO) { registry.remove("user$i") }
                }.awaitAll()

            assertEquals(listOf("user0"), registry.currentAccounts().map { it.login })
            assertEquals("user0", registry.currentActiveLogin())
            assertEquals("token-user0", registry.activePrimaryToken())
        }

    @Test
    fun `upsert persists and reload resumes from storage`() =
        runTest {
            val registry = AccountRegistry(storage)
            registry.upsert(record("alice"), makeActive = true)
            registry.upsert(record("bob"), makeActive = false)

            val reloaded = AccountRegistry(storage)
            assertEquals("alice", reloaded.currentActiveLogin())
            assertEquals("token-alice", reloaded.activePrimaryToken())
            assertEquals(listOf("alice", "bob"), reloaded.currentAccounts().map { it.login })
        }

    @Test
    fun `legacy migration creates first active account`() =
        runTest {
            val legacyStorage = InMemoryAccountStorage(legacyToken = "legacy-token")
            val registry = AccountRegistry(legacyStorage)

            assertEquals("legacy-token", registry.activePrimaryToken())
            assertTrue(registry.currentActiveLogin() != null)
        }

    @Test
    fun `version increments on mutations`() =
        runTest {
            val registry = AccountRegistry(storage)
            val before = registry.version.first()
            registry.upsert(record("alice"), makeActive = true)
            registry.switch("alice")
            registry.remove("alice")
            val after = registry.version.first()
            assertTrue(after > before)
        }
}

/** 内存实现：用于纯逻辑单测，行为与加密存储契约一致。 */
private class InMemoryAccountStorage(
    private val legacyToken: String? = null,
) : AccountStorage,
    LegacyTokenMigratable {
    var records: List<AccountRecord> = emptyList()
    var activeLogin: String? = null
    var savedLogins: List<String> = emptyList()

    override fun loadAccounts(): List<AccountRecord> = records

    override fun saveAccounts(records: List<AccountRecord>) {
        this.records = records
        savedLogins = records.map { it.login }
    }

    override fun loadActiveLogin(): String? = activeLogin

    override fun saveActiveLogin(login: String?) {
        activeLogin = login
    }

    override fun migrateLegacyPrimaryToken(): AccountRecord? =
        legacyToken?.let {
            AccountRecord(
                login = "@legacy",
                displayName = null,
                avatarUrl = null,
                htmlUrl = "",
                primaryToken = it,
                notificationToken = null,
                method = null,
                scopes = emptyList(),
            )
        }
}
