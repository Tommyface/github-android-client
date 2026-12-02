/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.di

import com.gy.githubclient.core.data.translate.UnavailableTranslateEngine
import com.gy.githubclient.core.domain.translate.TranslateEngine
import org.koin.dsl.module

/**
 * 翻译降级注册（`ghcDisableTranslate=true` 构建使用）：
 * 不注册任何 ML Kit 依赖的类，引擎降级为 [UnavailableTranslateEngine]。
 * 仅在关闭翻译时编译进包（见 core/data/build.gradle.kts）。
 */
val translateModule =
    module {
        single<TranslateEngine> { UnavailableTranslateEngine() }
    }
