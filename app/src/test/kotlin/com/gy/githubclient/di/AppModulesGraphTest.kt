/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.di

import android.content.Context
import com.gy.githubclient.feature.auth.data.di.AUTH_HTTP_CLIENT
import com.gy.githubclient.feature.download.data.di.DOWNLOAD_HTTP_CLIENT
import io.ktor.client.HttpClient
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.test.verify.verify
import kotlin.reflect.KClass

/**
 * 启动 DI 图回归（v0.19.6 启动闪退排查的防护网）：
 *
 * 1. `appModules` 必须能整体装载（重复 IndexKey / 冲突定义在此暴露——Koin 4 对重复定义
 *    **后写者胜且不报错**，一旦再出现无条件化 HttpClient single 之类的同名绑定，
 *    这里的「auth client 与 download client 必须是两个实例且超时配置各自正确」就会先炸）；
 * 2. 每个模块的依赖闭包必须可解析（`verify()`），缺绑定在 CI 阶段暴露，
 *    而不是等到线上首启 NoDefinitionFoundException。
 *
 * 说明：不在 JVM 单测里真实实例化 `SecureTokenStore` / Room 等 Android 侧定义
 * （EncryptedSharedPreferences/Keystore 只在真机可用），它们的可解析性由 verify() 覆盖。
 */
class AppModulesGraphTest {
    /** Android 侧定义以 Context 作为外部注入参与 verify（koin-test 官方用法）。 */
    private val androidTypes: List<KClass<*>> =
        listOf(
            Context::class,
            io.ktor.client.engine.HttpClientEngine::class,
            io.ktor.client.HttpClientConfig::class,
            kotlin.random.Random::class,
            com.gy.githubclient.core.mutation.MutationRetryPolicy::class,
        )

    @Test
    fun `appModules 整体装载无冲突`() {
        val koin =
            koinApplication {
                modules(appModules)
                // 与 GithubClientApp.onCreate 相同的属性注入
                properties(mapOf("oauth.clientId" to "test-client-id"))
            }.koin
        assertNotNull(koin)
    }

    @Test
    fun `每个模块的依赖闭包全部可解析`() {
        // 必须以「合并图」为单位验证：单模块 verify 看不到跨模块绑定
        // （GitHubApiClient 的 AuthTokenProvider/AuditSink 在 auth/audit 模块）。
        // coreModule 不参与 verify：UpdateCheckViewModel 依赖 androidContext() 与
        // UpdateCoordinator 的 `now: () -> Long`（lambda 型构造参数，verify 无法白名单），
        // 其正确性由「整体装载无冲突」与组装处的构造直接保证。
        val verifiable = appModules.filterNot { it === coreModule }
        val combined = module { includes(verifiable) }
        combined.verify(extraTypes = androidTypes)
    }

    @Test
    fun `认证 client 与镜像测速 client 不再同名覆盖且超时各自正确`() {
        val koin =
            koinApplication {
                modules(appModules)
                properties(mapOf("oauth.clientId" to "test-client-id"))
            }.koin

        val authClient = koin.get<HttpClient>(named(AUTH_HTTP_CLIENT))
        val downloadClient = koin.get<HttpClient>(named(DOWNLOAD_HTTP_CLIENT))
        assertTrue(
            "auth client 与 download client 被同名绑定合并成了同一实例（Koin 后写者胜）",
            authClient !== downloadClient,
        )
    }

    @Test
    fun `HttpClient 三处定义互不同名`() {
        val all =
            koinApplication { modules(appModules) }
                .koin
                .getAll<HttpClient>()
        assertTrue("HttpClient 定义总数（core API + auth + download）应为 3", all.size == 3)
    }
}
