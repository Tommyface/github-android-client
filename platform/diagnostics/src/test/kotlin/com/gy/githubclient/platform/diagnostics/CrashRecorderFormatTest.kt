/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.platform.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** CrashRecorder 纯格式化测试：字段与既有 crash.txt 格式兼容。 */
class CrashRecorderFormatTest {
    @Test
    fun formatKeepsLegacyFieldsAndAppendsDeviceLine() {
        val text =
            CrashRecorder.formatCrashRecord(
                CrashRecorder.CrashRecord(
                    timeMillis = 1735689600123L,
                    threadName = "main",
                    exception = "java.lang.RuntimeException",
                    message = "boom",
                    stackTrace = "java.lang.RuntimeException: boom\n\tat a.b(c:1)",
                    deviceInfo = mapOf("model" to "Pixel 8", "android" to "15"),
                ),
            )
        assertEquals("main", text.lineSequence().first { it.startsWith("thread: ") }.substringAfter("thread: "))
        assertEquals("1735689600123", text.lineSequence().first { it.startsWith("time: ") }.substringAfter("time: "))
        assertTrue(text.contains("exception: java.lang.RuntimeException\n"))
        assertTrue(text.contains("message: boom\n"))
        assertTrue(text.contains("device: model=Pixel 8, android=15\n"))
        assertTrue(text.contains("stack:\njava.lang.RuntimeException: boom\n\tat a.b(c:1)"))
    }

    @Test
    fun formatOmitsDeviceLineWhenEmpty() {
        val text =
            CrashRecorder.formatCrashRecord(
                CrashRecorder.CrashRecord(1L, "main", "E", "", "stack"),
            )
        assertTrue(text.lines().none { it.startsWith("device: ") })
    }
}
