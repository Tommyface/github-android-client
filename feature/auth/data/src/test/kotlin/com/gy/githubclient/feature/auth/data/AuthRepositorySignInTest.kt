/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.data

import com.gy.githubclient.feature.auth.data.remote.GitHubAuthApi
import com.gy.githubclient.feature.auth.domain.model.AuthResult
import com.gy.githubclient.feature.auth.domain.model.AuthState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回归：token 登录成功后必须**立刻**发布 [AuthState.SignedIn]。
 *
 * 曾经的缺陷：`signIn()` 只把用户写进 AccountRecord，没写 `users` 画像缓存；
 * 而 `AuthSession.isSignedIn = hasPrimaryToken && user != null`，`buildSession()` 的 user
 * 正取自该缓存 → 登录成功后 publish() 仍判 SignedOut，界面停在登录页不动
 * （用户侧表现为「点登录没反应」，杀进程重开反而进得去）。
 */
class AuthRepositorySignInTest {
    private fun apiReturning(body: String): GitHubAuthApi {
        val client =
            HttpClient(MockEngine) {
                engine {
                    addHandler {
                        respond(
                            content = body,
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }
                }
            }
        return GitHubAuthApi(client)
    }

    private fun repository(): AuthRepositoryImpl =
        AuthRepositoryImpl(
            api = apiReturning("""{"login":"octocat","name":"The Octocat","html_url":"https://github.com/octocat"}"""),
            registry = AccountRegistry(FakeAccountStorage()),
        )

    @Test
    fun `PAT 登录成功即进入 SignedIn`() =
        runTest {
            val repository = repository()

            val result = repository.signInWithPat("ghp_dummy_token")

            assertTrue("登录本身应成功", result is AuthResult.Success)
            val state = repository.observeAuthState().first()
            assertTrue("登录成功后状态必须是 SignedIn，否则界面不会切换", state is AuthState.SignedIn)
            assertEquals("octocat", (state as AuthState.SignedIn).session.user?.login)
        }
}

/** 内存存储：与加密存储的契约一致，仅服务纯逻辑单测。 */
private class FakeAccountStorage : AccountStorage {
    private var records: List<AccountRecord> = emptyList()
    private var activeLogin: String? = null

    override fun loadAccounts(): List<AccountRecord> = records

    override fun saveAccounts(records: List<AccountRecord>) {
        this.records = records
    }

    override fun loadActiveLogin(): String? = activeLogin

    override fun saveActiveLogin(login: String?) {
        activeLogin = login
    }
}
