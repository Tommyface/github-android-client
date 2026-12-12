/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.data.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

/** 下载前台通知：渠道创建 + ForegroundInfo 构建。 */
object DownloadNotifications {
    const val CHANNEL_ID = "downloads"
    private const val CHANNEL_NAME = "下载"
    const val NOTIFICATION_ID_BASE = 2000

    /** 通知 id 落在 [BASE, BASE + SPAN) 的都属于下载渠道，用于识别孤儿通知。 */
    const val NOTIFICATION_ID_SPAN = 10_000

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel =
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW).apply {
                description = "Release 资产下载进度"
            }
        manager.createNotificationChannel(channel)
    }

    fun build(
        context: Context,
        title: String,
        content: String,
        percent: Int?,
        indeterminate: Boolean = false,
    ) = NotificationCompat
        .Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(title)
        .setContentText(content)
        .setOnlyAlertOnce(true)
        .setOngoing(true)
        .setProgress(100, percent ?: 0, indeterminate || percent == null)
        .build()

    /**
     * 判断一条通知是不是本应用的下载通知。
     *
     * 两个判据都要：渠道名（API 26+）负责认出「同一个通知管理器里我们的那条」，
     * id 区间负责兜住低版本与将来可能的渠道重命名。
     */
    fun isDownloadNotification(posted: StatusBarNotification): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && posted.notification.channelId == CHANNEL_ID) {
            return true
        }
        return posted.id in NOTIFICATION_ID_BASE until NOTIFICATION_ID_BASE + NOTIFICATION_ID_SPAN
    }

    fun idFor(taskId: String): Int =
        NOTIFICATION_ID_BASE + (taskId.hashCode().takeIf { it >= 0 } ?: -taskId.hashCode()) % NOTIFICATION_ID_SPAN
}
