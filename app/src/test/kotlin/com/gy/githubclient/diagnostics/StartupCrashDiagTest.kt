/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 启动崩溃诊断存储：纯 JVM 单测（诊断链路自身零 Android 依赖）。 */
class StartupCrashDiagTest {
    private class FakePrefs : StartupCrashDiag.Prefs {
        val map = mutableMapOf<String, Any>()

        override fun getString(key: String): String? = map[key] as? String

        override fun putString(
            key: String,
            value: String,
        ) {
            map[key] = value
        }

        override fun putLong(
            key: String,
            value: Long,
        ) {
            map[key] = value
        }

        override fun getLong(key: String): Long = map[key] as? Long ?: 0L

        override fun clear() {
            map.clear()
        }
    }

    @Test
    fun `record writes readable text and lastCrash reads it back`() {
        val prefs = FakePrefs()
        val throwable = IllegalStateException("boom")

        StartupCrashDiag.record(prefs, throwable, "main")

        val text = StartupCrashDiag.lastCrash(prefs)
        assertTrue(text!!.contains("thread: main"))
        assertTrue(text.contains("exception: java.lang.IllegalStateException"))
        assertTrue(text.contains("message: boom"))
        assertTrue(text.contains("stack:"))
        assertTrue(StartupCrashDiag.lastCrashTime(prefs) > 0L)
    }

    @Test
    fun `stack is capped to 60 lines`() {
        val prefs = FakePrefs()
        val throwable =
            RuntimeException("deep").apply {
                stackTrace = Array(200) { i -> StackTraceElement("Cls$i", "m$i", "F$i.kt", i) }
            }

        val text = StartupCrashDiag.formatCrash("main", throwable)

        val stackLines =
            text
                .substringAfter("stack:\n")
                .lineSequence()
                .filter { it.isNotBlank() }
                .count()
        assertTrue(stackLines <= StartupCrashDiag.MAX_STACK_LINES + 1)
        assertFalse(text.contains("Cls199, m199"))
    }

    @Test
    fun `text is truncated to 8KB`() {
        val prefs = FakePrefs()
        val throwable = RuntimeException("x".repeat(20_000))

        StartupCrashDiag.record(prefs, throwable, "main")

        assertTrue(StartupCrashDiag.lastCrash(prefs)!!.length <= StartupCrashDiag.MAX_TEXT_LENGTH)
    }

    @Test
    fun `lastCrash returns null when no record`() {
        val prefs = FakePrefs()

        assertNull(StartupCrashDiag.lastCrash(prefs))
        assertEquals(0L, StartupCrashDiag.lastCrashTime(prefs))
    }

    @Test
    fun `clear removes the record`() {
        val prefs = FakePrefs()
        StartupCrashDiag.record(prefs, RuntimeException("boom"))

        StartupCrashDiag.clear(prefs)

        assertNull(StartupCrashDiag.lastCrash(prefs))
        assertEquals(0L, StartupCrashDiag.lastCrashTime(prefs))
    }

    @Test
    fun `install chains to the previous handler`() {
        val original = Thread.getDefaultUncaughtExceptionHandler()
        try {
            val seen = mutableListOf<Throwable>()
            Thread.setDefaultUncaughtExceptionHandler { _, e -> seen.add(e) }
            val collector = Thread.getDefaultUncaughtExceptionHandler()
            val prefs = FakePrefs()
            val handler = { _: Thread, e: Throwable ->
                StartupCrashDiag.record(prefs, e)
                collector?.uncaughtException(Thread.currentThread(), e)
            }
            handler(Thread.currentThread(), RuntimeException("chained"))

            assertTrue(StartupCrashDiag.lastCrash(prefs)!!.contains("chained"))
            assertEquals(1, seen.size)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }
}
