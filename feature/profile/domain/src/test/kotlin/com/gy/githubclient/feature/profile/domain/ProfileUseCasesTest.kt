/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.domain

import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.profile.domain.model.GistItem
import com.gy.githubclient.feature.profile.domain.model.GitHubNotification
import com.gy.githubclient.feature.profile.domain.model.OrgMember
import com.gy.githubclient.feature.profile.domain.model.OrgSummary
import com.gy.githubclient.feature.profile.domain.model.UserEvent
import com.gy.githubclient.feature.profile.domain.model.UserProfile
import com.gy.githubclient.feature.profile.domain.repository.ProfileRepository
import com.gy.githubclient.feature.profile.domain.usecase.ClearProfileCacheUseCase
import com.gy.githubclient.feature.profile.domain.usecase.GetGistUseCase
import com.gy.githubclient.feature.profile.domain.usecase.GetOrgUseCase
import com.gy.githubclient.feature.profile.domain.usecase.IsFollowingUseCase
import com.gy.githubclient.feature.profile.domain.usecase.ListNotificationsUseCase
import com.gy.githubclient.feature.profile.domain.usecase.ListOrgMembersUseCase
import com.gy.githubclient.feature.profile.domain.usecase.ListUserEventsUseCase
import com.gy.githubclient.feature.profile.domain.usecase.ListUserGistsUseCase
import com.gy.githubclient.feature.profile.domain.usecase.MarkAllNotificationsReadUseCase
import com.gy.githubclient.feature.profile.domain.usecase.MarkNotificationReadUseCase
import com.gy.githubclient.feature.profile.domain.usecase.ObserveProfileUseCase
import com.gy.githubclient.feature.profile.domain.usecase.RefreshProfileUseCase
import com.gy.githubclient.feature.profile.domain.usecase.SetFollowingUseCase
import com.gy.githubclient.feature.profile.domain.usecase.SetThreadSubscriptionUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeProfileRepository : ProfileRepository {
    val profile = MutableStateFlow<UserProfile?>(null)
    var refreshed = 0
    var cleared = 0
    var lastFollowingCall: Pair<String, Boolean>? = null
    var lastSubscription: Pair<Long, Boolean>? = null
    var lastNotificationAll: Boolean? = null

    private val user =
        UserProfile(
            id = 1,
            login = "o",
            name = null,
            avatarUrl = null,
            htmlUrl = "https://h",
            bio = null,
            company = null,
            location = null,
            blog = null,
            email = null,
            publicRepos = 0,
            publicGists = 0,
            followers = 0,
            following = 0,
            createdAt = null,
        )

    override fun observeProfile(): Flow<UserProfile?> = profile

    override suspend fun refreshProfile(): NetworkResult<UserProfile> {
        refreshed++
        profile.value = user
        return NetworkResult.Success(user)
    }

    override suspend fun listNotifications(all: Boolean): NetworkResult<List<GitHubNotification>> {
        lastNotificationAll = all
        return NetworkResult.Success(emptyList())
    }

    override suspend fun markThreadRead(threadId: Long): MutationResult<Unit> = MutationResult.Success(Unit)

    override suspend fun markAllNotificationsRead(): MutationResult<Unit> = MutationResult.Success(Unit)

    override suspend fun listUserEvents(login: String): NetworkResult<List<UserEvent>> = NetworkResult.Success(emptyList())

    override suspend fun getOrg(login: String): NetworkResult<OrgSummary> = NetworkResult.Failure(ApiError.NotFound)

    override suspend fun listOrgMembers(login: String): NetworkResult<List<OrgMember>> = NetworkResult.Failure(ApiError.NotFound)

    override suspend fun listUserGists(login: String): NetworkResult<List<GistItem>> = NetworkResult.Success(emptyList())

    override suspend fun getGist(id: String): NetworkResult<GistItem> = NetworkResult.Failure(ApiError.NotFound)

    override suspend fun isFollowing(login: String): NetworkResult<Boolean> = NetworkResult.Success(true)

    override suspend fun setFollowing(
        login: String,
        following: Boolean,
    ): MutationResult<Unit> {
        lastFollowingCall = login to following
        return MutationResult.Success(Unit)
    }

    override suspend fun setThreadSubscription(
        threadId: Long,
        ignored: Boolean,
    ): MutationResult<Unit> {
        lastSubscription = threadId to ignored
        return MutationResult.Success(Unit)
    }

    override suspend fun clearCache() {
        cleared++
        profile.value = null
    }
}

/** Profile 用例层：参数透传与结果包装。 */
class ProfileUseCasesTest {
    @Test
    fun observeAndRefreshShareCacheState() =
        runTest {
            val repo = FakeProfileRepository()
            val observe = ObserveProfileUseCase(repo)
            assertEquals(null, observe().first())
            val refreshed = RefreshProfileUseCase(repo).invoke()
            assertTrue(refreshed is NetworkResult.Success)
            assertEquals(1, repo.refreshed)
            assertEquals("o", observe().first()!!.login)
        }

    @Test
    fun clearCacheResetsState() =
        runTest {
            val repo = FakeProfileRepository()
            RefreshProfileUseCase(repo).invoke()
            ClearProfileCacheUseCase(repo).invoke()
            assertEquals(1, repo.cleared)
            assertEquals(null, ObserveProfileUseCase(repo)().first())
        }

    @Test
    fun notificationUseCasesPassArguments() =
        runTest {
            val repo = FakeProfileRepository()
            assertTrue(ListNotificationsUseCase(repo).invoke(all = true) is NetworkResult.Success)
            assertEquals(true, repo.lastNotificationAll)
            assertTrue(MarkNotificationReadUseCase(repo).invoke(7L) is MutationResult.Success)
            assertTrue(MarkAllNotificationsReadUseCase(repo).invoke() is MutationResult.Success)
        }

    @Test
    fun followAndSubscriptionPassArguments() =
        runTest {
            val repo = FakeProfileRepository()
            assertTrue(IsFollowingUseCase(repo).invoke("octocat") is NetworkResult.Success)
            assertTrue(SetFollowingUseCase(repo).invoke("octocat", following = false) is MutationResult.Success)
            assertEquals("octocat" to false, repo.lastFollowingCall)
            assertTrue(SetThreadSubscriptionUseCase(repo).invoke(3L, ignored = true) is MutationResult.Success)
            assertEquals(3L to true, repo.lastSubscription)
        }

    @Test
    fun orgGistEventsUseCases() =
        runTest {
            val repo = FakeProfileRepository()
            assertTrue(ListOrgMembersUseCase(repo).invoke("acme") is NetworkResult.Failure)
            assertTrue(GetOrgUseCase(repo).invoke("acme") is NetworkResult.Failure)
            assertTrue(ListUserGistsUseCase(repo).invoke("o") is NetworkResult.Success)
            assertTrue(GetGistUseCase(repo).invoke("g1") is NetworkResult.Failure)
            assertTrue(ListUserEventsUseCase(repo).invoke("o") is NetworkResult.Success)
        }
}
