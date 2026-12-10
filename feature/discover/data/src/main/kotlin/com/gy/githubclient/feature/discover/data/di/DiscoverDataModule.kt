/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.data.di

import androidx.room.Room
import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.data.share.AndroidShareManager
import com.gy.githubclient.core.domain.share.ShareManager
import com.gy.githubclient.feature.discover.data.DiscoverRepositoryImpl
import com.gy.githubclient.feature.discover.data.local.DiscoverDao
import com.gy.githubclient.feature.discover.data.local.DiscoverDatabase
import com.gy.githubclient.feature.discover.data.remote.GitHubReleaseApi
import com.gy.githubclient.feature.discover.domain.repository.DiscoverRepository
import com.gy.githubclient.feature.discover.domain.usecase.BuildShareTextUseCase
import com.gy.githubclient.feature.discover.domain.usecase.CreateReleaseUseCase
import com.gy.githubclient.feature.discover.domain.usecase.GetFeaturedReposUseCase
import com.gy.githubclient.feature.discover.domain.usecase.ListReleasesUseCase
import com.gy.githubclient.feature.discover.domain.usecase.ListTagsUseCase
import com.gy.githubclient.feature.discover.domain.usecase.ObserveDiscoverUseCase
import com.gy.githubclient.feature.discover.domain.usecase.RankStarDeltasUseCase
import com.gy.githubclient.feature.discover.domain.usecase.RecordRankSnapshotsUseCase
import com.gy.githubclient.feature.discover.domain.usecase.RefreshDiscoverUseCase
import com.gy.githubclient.feature.discover.domain.usecase.ResolveDownloadLinkUseCase
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/** 发现/商店 data 层 DI：Room + Release API + 分享能力 + 仓储 + 用例。 */
val discoverDataModule =
    module {
        single<ShareManager> { AndroidShareManager(androidContext()) }

        single<DiscoverDatabase> {
            fun build(): DiscoverDatabase =
                Room
                    .databaseBuilder(
                        androidContext(),
                        DiscoverDatabase::class.java,
                        DiscoverDatabase.NAME,
                    ).addMigrations(com.gy.githubclient.feature.discover.data.local.DISCOVER_MIGRATION_1_2)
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
                runCatching { androidContext().deleteDatabase(DiscoverDatabase.NAME) }
                build()
            }
        }

        single<DiscoverDao> { get<DiscoverDatabase>().discoverDao() }

        single { GitHubReleaseApi(get<GitHubApiClient>()) }

        single<DiscoverRepository> {
            DiscoverRepositoryImpl(
                dao = get<DiscoverDao>(),
                api = get<GitHubReleaseApi>(),
            )
        }

        factory { ObserveDiscoverUseCase(get<DiscoverRepository>()) }
        factory { RefreshDiscoverUseCase(get<DiscoverRepository>()) }
        factory { GetFeaturedReposUseCase(get<DiscoverRepository>()) }
        factory { ListReleasesUseCase(get<DiscoverRepository>()) }
        factory { ListTagsUseCase(get<DiscoverRepository>()) }
        factory { CreateReleaseUseCase(get<DiscoverRepository>()) }
        factory { ResolveDownloadLinkUseCase(get<DiscoverRepository>()) }
        factory { BuildShareTextUseCase(get<DiscoverRepository>()) }
        factory { RecordRankSnapshotsUseCase(get<DiscoverRepository>()) }
        factory { RankStarDeltasUseCase(get<DiscoverRepository>()) }
    }
