/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 应用库迁移。
 *
 * v1 → v2：新增 `packageName` 列（B2/B3，打开应用库时与系统安装状态对账）。
 * 旧行填 `''` 表示「包名未知」——对账时跳过，不会把老记录误判成「已卸载」。
 *
 * 约定同其余 Room 库：任何 schema 变更都必须
 *  1. 递增 @Database 的 version；
 *  2. 在此文件新增一条 Migration；
 *  3. 在 `LibraryDataModule` 里注册；
 *  4. 由 `RoomSchemaGateTest`（结构）与 `LibraryDatabaseMigrationTest`（数据）校验。
 *
 * 少了第 2、3 步，`fallbackToDestructiveMigration` 会静默清空用户的应用库，
 * 这类「数据悄悄消失」比崩溃更难发现，门禁对此零容忍。
 */
val MIGRATION_1_2: Migration =
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `tracked_apps` ADD COLUMN `packageName` TEXT NOT NULL DEFAULT ''")
        }
    }
