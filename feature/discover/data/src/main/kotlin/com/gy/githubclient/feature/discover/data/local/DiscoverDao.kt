/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DiscoverDao {
    @Query("SELECT * FROM discover_items ORDER BY category ASC, name ASC")
    fun observeAll(): Flow<List<DiscoverItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<DiscoverItemEntity>)

    @Query("DELETE FROM discover_items")
    suspend fun clearAll()

    /**
     * 删除不在当前种子清单里的记录。
     *
     * 精选清单是硬编码的：条目被改名/删除后，旧记录会一直留在 Room 里被 observeAll 读出来，
     * 表现为"清单已经改了，App 里还挂着那个 404 的仓库"。刷新时必须主动清理。
     */
    @Query("DELETE FROM discover_items WHERE `key` NOT IN (:keys)")
    suspend fun deleteNotIn(keys: List<String>)
}
