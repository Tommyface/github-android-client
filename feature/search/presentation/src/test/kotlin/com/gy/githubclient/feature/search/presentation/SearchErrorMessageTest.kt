/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.search.presentation

import com.gy.githubclient.core.domain.network.ApiError
import org.junit.Assert.assertEquals
import org.junit.Test

/** 搜索 / 收藏失败 → 语义消息：403 与普通 HTTP 失败分类不同，避免误导用户。 */
class SearchErrorMessageTest {
    @Test
    fun star403MapsToHttpWithCode() {
        val message = searchErrorOf(ApiError.Http(403, "Forbidden"), SearchMessage.Error.Context.STAR)

        assertEquals(SearchMessage.Error.Context.STAR, message.context)
        assertEquals(SearchMessage.Error.Kind.HTTP, message.kind)
        assertEquals(403, message.code)
    }

    @Test
    fun search403KeepsCodeForUiRateProtectionCopy() {
        val message = searchErrorOf(ApiError.Http(403, "Forbidden"))

        assertEquals(SearchMessage.Error.Context.SEARCH, message.context)
        assertEquals(SearchMessage.Error.Kind.HTTP, message.kind)
        assertEquals(403, message.code)
    }

    @Test
    fun otherCodesKeepKindAndCode() {
        assertEquals(
            SearchMessage.Error(SearchMessage.Error.Context.STAR, SearchMessage.Error.Kind.HTTP, code = 422),
            searchErrorOf(ApiError.Http(422, "Unprocessable"), SearchMessage.Error.Context.STAR),
        )
        assertEquals(
            SearchMessage.Error(SearchMessage.Error.Context.SEARCH, SearchMessage.Error.Kind.RATE_LIMITED),
            searchErrorOf(ApiError.RateLimited(30)),
        )
        assertEquals(
            SearchMessage.Error(SearchMessage.Error.Context.SEARCH, SearchMessage.Error.Kind.NETWORK, detail = "boom"),
            searchErrorOf(ApiError.Network("boom")),
        )
    }
}
