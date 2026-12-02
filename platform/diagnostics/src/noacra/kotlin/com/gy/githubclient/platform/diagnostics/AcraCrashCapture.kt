/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.platform.diagnostics

/**
 * ghcDisableAcra=true 时的降级桩：完全不引 acra-core，签名与 ACRA 实现一致。
 * 返回 false → CrashRecorder.install 以 writeFallback 纯本地留痕接管。
 */
object AcraCrashCapture {
    fun install(app: android.app.Application): Boolean = false
}
