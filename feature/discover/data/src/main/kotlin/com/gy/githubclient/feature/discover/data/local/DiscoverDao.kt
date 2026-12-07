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

    /** C3：写入当天 star 快照（同仓库同一天只留一行）。 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshots(rows: List<RankSnapshotEntity>)

    /**
     * C3：取这些仓库的全部快照，按日期升序（最早的在前）。
     *
     * 不在 SQL 里按日期过滤：每天最多几十行、一个月也就一两千行，
     * 窗口筛选放在领域层纯函数里做，注释和测试都能覆盖到。
     */
    @Query("SELECT * FROM rank_snapshots WHERE fullName IN (:names) ORDER BY snapshotDate ASC")
    suspend fun snapshotsFor(names: List<String>): List<RankSnapshotEntity>
}
