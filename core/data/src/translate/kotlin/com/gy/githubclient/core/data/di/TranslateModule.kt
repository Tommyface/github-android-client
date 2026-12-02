/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.di

import com.gy.githubclient.core.data.translate.MlKitDelegate
import com.gy.githubclient.core.data.translate.MlKitDelegateImpl
import com.gy.githubclient.core.data.translate.MlKitTranslateEngine
import com.gy.githubclient.core.domain.translate.TranslateEngine
import org.koin.dsl.module

/**
 * 离线翻译（ML Kit on-device）：引擎单例，正文只在本机处理。
 * 仅在 `ghcDisableTranslate=false` 时编译进包（见 core/data/build.gradle.kts 的 translate 源集）。
 */
val translateModule =
    module {
        single<MlKitDelegate> { MlKitDelegateImpl() }
        single<TranslateEngine> { MlKitTranslateEngine(get()) }
    }
