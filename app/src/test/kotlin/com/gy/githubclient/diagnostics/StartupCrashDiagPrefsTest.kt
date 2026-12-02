/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.diagnostics

import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * P0 回归：StartupCrashDiag.prefs() 在 attachBaseContext 语义下必须可用。
 * 该阶段 Application 的 mBase 尚未赋好，getApplicationContext() 会 NPE ——
 * prefs() 不得绕 applicationContext，必须直接走传入 Context 的 getSharedPreferences。
 */
class StartupCrashDiagPrefsTest {
    /** base == null 的 ContextWrapper：模拟 super.attachBaseContext 之前的 Application。 */
    private class PreAttachContext : ContextWrapper(null) {
        var prefsAsked = 0

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            prefsAsked++
            return StubPrefs
        }
    }

    private object StubPrefs : SharedPreferences {
        private val map = mutableMapOf<String, String>()

        override fun getAll() = map

        override fun getString(key: String?, defValues: String?) = map[key] ?: defValues

        override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues

        override fun getInt(key: String?, defValue: Int) = defValue

        override fun getLong(key: String?, defValue: Long) = defValue

        override fun getFloat(key: String?, defValue: Float) = defValue

        override fun getBoolean(key: String?, defValue: Boolean) = defValue

        override fun contains(key: String?) = map.containsKey(key)

        override fun edit(): SharedPreferences.Editor = StubEditor

        private object StubEditor : SharedPreferences.Editor {
            override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                map[key!!] = value!!
                return this
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?) = this

            override fun putInt(key: String?, value: Int) = this

            override fun putLong(key: String?, value: Long) = this

            override fun putFloat(key: String?, value: Float) = this

            override fun putBoolean(key: String?, value: Boolean) = this

            override fun remove(key: String?) = this

            override fun clear() = this

            override fun commit() = true

            override fun apply() {
                // no-op：与 apply() 的异步落盘语义一致
            }
        }

        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    @Test
    fun `prefs 在 applicationContext 不可用时仍可读写`() {
        val ctx = PreAttachContext()
        // mBase == null：applicationContext 必然 NPE（若 prefs() 绕 applicationContext 则同样失败）。
        assertThrows(NullPointerException::class.java) { ctx.applicationContext }
        val store = StartupCrashDiag.prefs(ctx)
        store.putString(StartupCrashDiag.KEY_CRASH_TEXT, "boom")
        assertEquals(1, ctx.prefsAsked)
        assertEquals("boom", StartupCrashDiag.lastCrash(store))
    }
}
