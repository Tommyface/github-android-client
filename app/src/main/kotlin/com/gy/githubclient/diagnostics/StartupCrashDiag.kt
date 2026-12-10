/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.diagnostics

import android.app.Application
import android.content.Context
import android.content.SharedPreferences

/**
 * 启动崩溃可见化诊断（P0）：把「上次启动的未捕获异常」落到最朴素的
 * Application 级 SharedPreferences，下次启动在首屏全屏渲染堆栈，
 * 让没有电脑的用户也能截图/复制回报。
 *
 * 设计约束：
 * - 零依赖 DI/网络/Room：只有 SharedPreferences，任何启动阶段（含 Koin
 *   startKoin 失败、ACRA 初始化失败）的崩溃都能被记录并展示；
 * - 不依赖 SecureTokenStore 等可能自身损坏的组件；
 * - 写入全程 runCatching，记录链路自身绝不能成为新的崩溃源。
 */
object StartupCrashDiag {
    const val PREFS_NAME = "startup_crash_diag"
    const val KEY_CRASH_TEXT = "last_crash_text"
    const val KEY_CRASH_TIME = "last_crash_time"

    /** 该屏是否已经展示过一次（"1" = 已展示），用于保证它只挡一次启动。 */
    const val KEY_SHOWN = "crash_shown"

    /** 诊断文本上限（8KB），防止超长堆栈写崩 prefs 或撑爆 UI。 */
    const val MAX_TEXT_LENGTH = 8 * 1024

    /** 堆栈最多保留的行数。 */
    const val MAX_STACK_LINES = 60

    /** 最小化的键值存储抽象：便于纯 JVM 单测（无需 Robolectric）。 */
    interface Prefs {
        fun getString(key: String): String?

        fun putString(key: String, value: String)

        fun putLong(key: String, value: Long)

        fun getLong(key: String): Long

        fun clear()
    }

    /** SharedPreferences 实现（MODE_PRIVATE，应用私有，不上传）。 */
    class SharedPreferencesPrefs(
        private val prefs: SharedPreferences,
    ) : Prefs {
        override fun getString(key: String): String? = prefs.getString(key, null)

        override fun putString(
            key: String,
            value: String,
        ) {
            prefs.edit().putString(key, value).apply()
        }

        override fun putLong(
            key: String,
            value: Long,
        ) {
            prefs.edit().putLong(key, value).apply()
        }

        override fun getLong(key: String): Long = prefs.getLong(key, 0L)

        override fun clear() {
            prefs.edit().clear().apply()
        }
    }

    fun prefs(context: Context): Prefs =
        SharedPreferencesPrefs(
            // 不绕 applicationContext：attachBaseContext 阶段 Application 的 mBase
            // 可能尚未赋好（getApplicationContext 会 NPE），直接用传入的 Context。
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        )

    /**
     * 安装全局未捕获异常处理器：先写诊断 prefs，再交回原处理器链（ACRA / 系统）。
     * 安装本身失败静默，不影响主流程。
     */
    fun install(app: Application) {
        runCatching {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            val store = prefs(app)
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                record(store, throwable, thread.name)
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    /** 记录一次崩溃（类名 + 消息 + 堆栈前 [MAX_STACK_LINES] 行，截断到 [MAX_TEXT_LENGTH]）。 */
    fun record(
        store: Prefs,
        throwable: Throwable,
        threadName: String = Thread.currentThread().name,
    ) {
        runCatching {
            store.putString(KEY_CRASH_TEXT, formatCrash(threadName, throwable))
            store.putLong(KEY_CRASH_TIME, System.currentTimeMillis())
            // 新的一次崩溃：诊断屏可以再挡一次（否则用户永远看不到这次的堆栈）。
            store.putString(KEY_SHOWN, "")
        }
    }

    /** 纯格式化：时间线 + 异常类名/消息 + 截断后的堆栈。 */
    fun formatCrash(
        threadName: String,
        throwable: Throwable,
    ): String =
        buildString {
            append("thread: ").append(threadName).append('\n')
            append("exception: ").append(throwable::class.java.name).append('\n')
            append("message: ").append(throwable.message ?: "").append('\n')
            append("stack:\n")
            throwable
                .stackTraceToString()
                .lineSequence()
                .take(MAX_STACK_LINES)
                .forEach { append(it).append('\n') }
            append("... (truncated to ").append(MAX_STACK_LINES).append(" lines)")
        }.take(MAX_TEXT_LENGTH)

    /** 上次崩溃文本；没有记录或记录为空时返回 null。 */
    fun lastCrash(store: Prefs): String? = store.getString(KEY_CRASH_TEXT)?.takeIf { it.isNotBlank() }

    /** 上次崩溃时间戳（无记录返回 0）。 */
    fun lastCrashTime(store: Prefs): Long = store.getLong(KEY_CRASH_TIME)

    /** 诊断屏是否已经展示过（是则本次启动不再拦在主界面前面）。 */
    fun isShown(store: Prefs): Boolean = store.getString(KEY_SHOWN) == "1"

    /** 标记诊断屏已展示过一次。 */
    fun markShown(store: Prefs) {
        runCatching { store.putString(KEY_SHOWN, "1") }
    }

    /** 清除诊断记录（用户点「继续启动」后调用）。 */
    fun clear(store: Prefs) {
        runCatching { store.clear() }
    }
}
