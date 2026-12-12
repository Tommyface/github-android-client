/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.data.di

import androidx.room.Room
import com.gy.githubclient.core.data.mirror.MirrorLatencyProbeImpl
import com.gy.githubclient.core.data.network.GitHubHttpClientFactory
import com.gy.githubclient.core.data.network.NetworkConfig
import com.gy.githubclient.core.domain.network.Downloader
import com.gy.githubclient.core.domain.network.MirrorLatencyProbe
import com.gy.githubclient.core.domain.repository.MirrorRepository
import com.gy.githubclient.feature.download.data.DownloadManagerImpl
import com.gy.githubclient.feature.download.data.download.DownloadFileStore
import com.gy.githubclient.feature.download.data.download.OkHttpDownloader
import com.gy.githubclient.feature.download.data.local.DownloadDao
import com.gy.githubclient.feature.download.data.local.DownloadDatabase
import com.gy.githubclient.feature.download.data.local.MIGRATION_1_2
import com.gy.githubclient.feature.download.data.local.MIGRATION_2_3
import com.gy.githubclient.feature.download.data.mirror.MirrorPreferencesStore
import com.gy.githubclient.feature.download.data.mirror.MirrorRepositoryImpl
import com.gy.githubclient.feature.download.domain.repository.DownloadManager
import com.gy.githubclient.feature.download.domain.usecase.CancelDownloadUseCase
import com.gy.githubclient.feature.download.domain.usecase.ClearCompletedDownloadsUseCase
import com.gy.githubclient.feature.download.domain.usecase.EnqueueDownloadUseCase
import com.gy.githubclient.feature.download.domain.usecase.MeasureMirrorLatenciesUseCase
import com.gy.githubclient.feature.download.domain.usecase.ObserveDownloadStatsUseCase
import com.gy.githubclient.feature.download.domain.usecase.ObserveDownloadsUseCase
import com.gy.githubclient.feature.download.domain.usecase.ObserveMirrorSettingsUseCase
import com.gy.githubclient.feature.download.domain.usecase.ReconcileDownloadsUseCase
import com.gy.githubclient.feature.download.domain.usecase.RemoveDownloadUseCase
import com.gy.githubclient.feature.download.domain.usecase.RetryDownloadUseCase
import com.gy.githubclient.feature.download.domain.usecase.SetMirrorPreferenceUseCase
import io.ktor.client.HttpClient
import okhttp3.OkHttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.util.concurrent.TimeUnit

/** 镜像测速专用 HttpClient 的 Koin qualifier。 */
const val DOWNLOAD_HTTP_CLIENT = "downloadHttpClient"

/** download data 层 DI：下载引擎 + Room + WorkManager 门面 + 镜像仓库 + 用例。 */
val downloadDataModule =
    module {
        single<OkHttpClient> {
            OkHttpClient
                .Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS) // 下载大文件不设读超时
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        single { DownloadFileStore(androidContext()) }

        // 镜像测速专用 client：无 token、**不设默认超时**（测速自己 per-request 设 timeout），
        // 与 core 的 API client（带 qualifier）隔离；构造走统一工厂（T3）。
        // 带 qualifier 隔离命名空间：无条件化（unnamed）的 HttpClient single 之间会互相覆盖，
        // 且 Koin 4 不报错——此前 auth 认证 client 与本定义同名，后写者胜，认证超时被吞。
        single(named(DOWNLOAD_HTTP_CLIENT)) {
            GitHubHttpClientFactory.create(
                NetworkConfig(
                    connectTimeoutMillis = null,
                    socketTimeoutMillis = null,
                    requestTimeoutMillis = null,
                ),
            )
        }

        single<MirrorLatencyProbe> { MirrorLatencyProbeImpl(get<HttpClient>(named(DOWNLOAD_HTTP_CLIENT))) }

        single { MirrorPreferencesStore(androidContext()) }

        single<MirrorRepository> {
            MirrorRepositoryImpl(
                store = get<MirrorPreferencesStore>(),
                probe = get<MirrorLatencyProbe>(),
            )
        }

        single<Downloader> {
            OkHttpDownloader(
                httpClient = get<OkHttpClient>(),
                fileStore = get<DownloadFileStore>(),
                mirrorRepository = get<MirrorRepository>(),
            )
        }

        single<DownloadDatabase> {
            fun build(): DownloadDatabase =
                Room
                    .databaseBuilder(
                        androidContext(),
                        DownloadDatabase::class.java,
                        DownloadDatabase.NAME,
                    ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    // 兜底仍保留：仅当出现"未声明的版本跳跃"时才会触发，正常升级路径走上方 Migration。
                    // 门禁 RoomSchemaGateTest 会保证 version ≥ 2 的库必然有对应 Migration。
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
                runCatching { androidContext().deleteDatabase(DownloadDatabase.NAME) }
                build()
            }
        }

        single<DownloadDao> { get<DownloadDatabase>().downloadDao() }

        single<DownloadManager> {
            DownloadManagerImpl(
                context = androidContext(),
                dao = get<DownloadDao>(),
            )
        }

        factory { ObserveDownloadsUseCase(get<DownloadManager>()) }
        factory { ObserveDownloadStatsUseCase(get<DownloadManager>()) }
        factory { EnqueueDownloadUseCase(get<DownloadManager>()) }
        // 跨 feature 端口绑定（4.3 清账）：discover/library/repo 只依赖 DownloadEnqueuer。
        factory<com.gy.githubclient.core.domain.download.DownloadEnqueuer> { get<EnqueueDownloadUseCase>() }
        factory { CancelDownloadUseCase(get<DownloadManager>()) }
        factory { RetryDownloadUseCase(get<DownloadManager>()) }
        factory { RemoveDownloadUseCase(get<DownloadManager>()) }
        factory { ClearCompletedDownloadsUseCase(get<DownloadManager>()) }
        factory { ReconcileDownloadsUseCase(get<DownloadManager>()) }
        factory { ObserveMirrorSettingsUseCase(get<MirrorRepository>()) }
        factory { MeasureMirrorLatenciesUseCase(get<MirrorRepository>()) }
        factory { SetMirrorPreferenceUseCase(get<MirrorRepository>()) }
    }
