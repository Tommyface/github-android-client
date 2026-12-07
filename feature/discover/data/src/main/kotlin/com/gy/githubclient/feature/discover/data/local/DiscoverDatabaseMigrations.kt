/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * discover.db 1 → 2（C3）：新增涨势榜 star 快照表。
 *
 * 只加表、不动 discover_items，两者互不影响。
 *
 * 这里必须写真实迁移而不是靠 fallbackToDestructiveMigration 把库冲掉：
 * 快照是**跨天累积**出来的资产，冲库等于把趋势榜的 7 日增量清零、
 * 让用户再等一周。
 */
internal val DISCOVER_MIGRATION_1_2 =
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `rank_snapshots` (" +
                    "`fullName` TEXT NOT NULL, " +
                    "`snapshotDate` TEXT NOT NULL, " +
                    "`stars` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`fullName`, `snapshotDate`))",
            )
        }
    }
