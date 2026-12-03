/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.settings

import android.content.Context
import coil.imageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * 应用缓存管理（M22）：统计与清理「可安全删除的临时数据」。
 *
 * 边界很清楚，只碰 `cacheDir` / `externalCacheDir`：
 * - 图片磁盘缓存（Coil 默认落在 `cacheDir/image_cache`）
 * - CI 产物下载的 zip 与解出的 APK（`cacheDir/exports`）
 * - 其他临时文件
 *
 * **不碰** Room 数据库、token、设置项。那些是用户的真实数据，
 * 清掉意味着重新登录或重新拉全量，不该藏在"清缓存"按钮后面。
 *
 * 为什么不用 Coil 的 `diskCache.clear()` 单独统计：
 * 目录里还有非 Coil 的临时文件，统一按目录统计才是用户看到的"占用"。
 */
class AppCacheManager(
    private val context: Context,
) {
    /** 当前缓存占用字节数；目录不存在按 0。 */
    suspend fun sizeBytes(): Long = withContext(Dispatchers.IO) { sizeOf(cacheDirs()) }

    /**
     * 清空缓存，返回清理掉的字节数（清理前统计）。
     *
     * 先让 Coil 关掉写句柄再删目录：直接 `deleteRecursively` 在 Coil 正在写图时
     * 会留下半个文件，下次读图命中损坏条目，表现为"图片一直加载不出来"。
     */
    suspend fun clear(): Long =
        withContext(Dispatchers.IO) {
            val before = sizeOf(cacheDirs())
            runCatching { context.imageLoader.diskCache?.clear() }
            cacheDirs().forEach { dir ->
                dir.listFiles()?.forEach { child -> runCatching { child.deleteRecursively() } }
            }
            before
        }

    private fun cacheDirs(): List<File> =
        listOfNotNull(context.cacheDir, context.externalCacheDir).filter { it.isDirectory }

    private fun sizeOf(dirs: List<File>): Long = dirs.sumOf { dir -> dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    companion object {
        /**
         * 把字节数格式化成人类可读；小于 1 KB 显示 "0 KB" 而不是 "0.0 B"。
         *
         * 固定 [Locale.US]：这里只输出数字和小数点，用默认 locale 会在部分语言下
         * 变成 "1,5 MB"，与 App 内其他数字的写法不一致，也让断言变得依赖运行环境。
         */
        fun formatSize(bytes: Long): String =
            when {
                bytes < 1024 -> "0 KB"
                bytes < 1024 * 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
                bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
                else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
            }
    }
}
