/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.audit.di

import androidx.room.Room
import com.gy.githubclient.core.audit.AuditDatabase
import com.gy.githubclient.core.audit.AuditLogDao
import com.gy.githubclient.core.audit.AuditLogRepository
import com.gy.githubclient.core.audit.RoomAuditLogRepository
import com.gy.githubclient.core.audit.RoomAuditSink
import com.gy.githubclient.core.mutation.AuditSink
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/** 审计模块 DI：Room 数据库、写入 sink 与查询仓库。 */
val auditModule =
    module {
        single<AuditDatabase> {
            fun build(): AuditDatabase =
                Room
                    .databaseBuilder(androidContext(), AuditDatabase::class.java, AuditDatabase.NAME)
                    .fallbackToDestructiveMigration()
                    .build()

            // v0.21.14：打开探活。数据文件被损坏（崩溃打断写入 / 磁盘异常）时，
            // fallbackToDestructiveMigration 只管版本跳跃、不管文件损坏，Room 会在首次触库抛
            // SQLiteException —— 表现就是"每次启动只要碰到这个库就崩"。这里主动开一次，
            // 失败就删库重建：可用性优先于本地数据。
            val first = build()
            if (runCatching { first.openHelper.writableDatabase }.isSuccess) {
                first
            } else {
                runCatching { first.close() }
                runCatching { androidContext().deleteDatabase(AuditDatabase.NAME) }
                build()
            }
        }

        single<AuditLogDao> { get<AuditDatabase>().auditLogDao() }

        single<AuditSink> { RoomAuditSink(get()) }

        single<AuditLogRepository> { RoomAuditLogRepository(get()) }
    }
