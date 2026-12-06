/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.network

import com.gy.githubclient.core.domain.network.ApiChannel
import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.AuthTokenProvider
import com.gy.githubclient.core.domain.network.Conditional
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.domain.network.PageResult
import com.gy.githubclient.core.mutation.AuditSink
import com.gy.githubclient.core.mutation.FieldError
import com.gy.githubclient.core.mutation.GitHubErrorPayload
import com.gy.githubclient.core.mutation.MutationAttempt
import com.gy.githubclient.core.mutation.MutationError
import com.gy.githubclient.core.mutation.MutationErrorMapper
import com.gy.githubclient.core.mutation.MutationHeaders
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.core.mutation.MutationRetryPolicy
import com.gy.githubclient.core.mutation.MutationRunner
import com.gy.githubclient.core.mutation.MutationSpec
import com.gy.githubclient.core.mutation.NoOpAuditSink
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlin.math.min
import kotlin.random.Random

/**
 * 全 App 共用的统一 REST 客户端封装：
 * - 自动注入 Bearer token（按 [ApiChannel] 取主/通知通道）与统一版本头。
 * - 401 → 回调 [AuthTokenProvider.onUnauthorized] 并映射 [ApiError.Unauthorized]。
 * - 403/429 限流 → 读取 `Retry-After` / `X-RateLimit-Reset` 退避重试；
 *   退避采用**指数 + 抖动**，避免多客户端同步重试形成尖峰。
 * - 二级限流（secondary rate limit）→ 更长的冷却时间。
 * - 网络异常 → [ApiError.Network]；其余状态 → [ApiErrorMapper]。
 * - [requestAllPages] 支持 `Link` 头分页，避免"只有首屏"的数据截断。
 *
 * token 明文不进入本类的日志或领域模型。
 */
@Suppress("LongParameterList")
class GitHubApiClient(
    private val httpClient: HttpClient,
    private val tokenProvider: AuthTokenProvider,
    /** 可注入以便契约测试指向 MockWebServer；生产固定为 GitHub API 基址。 */
    private val baseUrl: String = BASE_URL,
    private val maxRetries: Int = DEFAULT_MAX_RETRIES,
    private val random: Random = Random.Default,
    /** 写操作审计出口（写操作成功与失败都留痕）。 */
    auditSink: AuditSink = NoOpAuditSink,
    /** 写操作重试策略（幂等操作才允许自动重试）。 */
    mutationRetryPolicy: MutationRetryPolicy = MutationRetryPolicy(),
) {
    /** 写操作统一信封：错误分类、幂等重试与审计。 */
    private val mutationRunner =
        MutationRunner(
            retryPolicy = mutationRetryPolicy,
            auditSink = auditSink,
            sleeper = { delay(it) },
        )

    /** 普通请求：把成功响应交给 [mapper] 解析。 */
    suspend fun <T> request(
        method: HttpMethod = HttpMethod.Get,
        path: String,
        channel: ApiChannel = ApiChannel.PRIMARY,
        etag: String? = null,
        mapper: suspend (HttpResponse) -> T,
    ): NetworkResult<T> =
        requestInternal(
            spec = RequestSpec(method, path, channel, etag, mapper),
            attempt = 0,
        )

    /** 条件请求：返回新数据或 304 未修改。 */
    suspend fun <T> requestConditional(
        path: String,
        channel: ApiChannel = ApiChannel.PRIMARY,
        etag: String?,
        mapper: suspend (HttpResponse) -> T,
    ): NetworkResult<Conditional<T>> =
        requestInternal<Conditional<T>>(
            spec =
                RequestSpec(
                    method = HttpMethod.Get,
                    path = path,
                    channel = channel,
                    etag = etag,
                    mapper = { response ->
                        if (response.status.value == NOT_MODIFIED) {
                            Conditional.NotModified
                        } else {
                            Conditional.Data(mapper(response))
                        }
                    },
                ),
            attempt = 0,
        )

    /**
     * 分页请求：跟随 `Link` 头的 `rel="next"` 逐页取回并**拼接成扁平元素列表**（M1-09）。
     *
     * - 单页失败即整体失败（不做"部分成功"静默截断，避免用户误以为已看完）；
     * - 最多 [maxPages] 页，防止异常分页导致无限拉取；
     * - 返回 [PageResult]：`items` 为各页元素顺序拼接，`truncated=true` 表示 `Link` 头还有
     *   下一页但已达 [maxPages]，`nextPath` 给出那一页的相对路径供续拉。
     *
     * [mapper] 返回的是**一页的元素列表**，不是整页对象。原签名 `(HttpResponse) -> T` 会把
     * 每页结果整体塞进 list（得到 `List<List<Item>>`），调用方还得自己 flatten —— 这也是它
     * 上线后一直没人接的原因之一。
     */
    suspend fun <T> requestAllPages(
        path: String,
        channel: ApiChannel = ApiChannel.PRIMARY,
        maxPages: Int = DEFAULT_MAX_PAGES,
        mapper: suspend (HttpResponse) -> List<T>,
    ): NetworkResult<PageResult<T>> {
        val collected = mutableListOf<T>()
        var nextPath: String? = path
        var pages = 0
        while (nextPath != null && pages < maxPages) {
            var nextUrl: String? = null
            val result =
                request(
                    path = nextPath,
                    channel = channel,
                ) { response ->
                    nextUrl = LinkHeader.next(response.headers[HttpHeaders.Link])
                    mapper(response)
                }
            when (result) {
                is NetworkResult.Failure -> return NetworkResult.Failure(result.error)
                is NetworkResult.Success -> collected.addAll(result.data)
            }
            nextPath = nextUrl?.let { toRelativePath(it) }
            pages++
        }
        // 循环退出只有两种原因：Link 头没有 next（真的取完了），或撞上 maxPages（被截断）。
        // 后者必须报给调用方——静默截断正是"只有首屏"的来源。
        return NetworkResult.Success(
            PageResult(
                items = collected,
                truncated = nextPath != null,
                nextPath = nextPath,
            ),
        )
    }

    private suspend fun <T> requestInternal(
        spec: RequestSpec<T>,
        attempt: Int,
    ): NetworkResult<T> {
        val token = tokenProvider.tokenFor(spec.channel)
        if (token == null) {
            return NetworkResult.Failure(ApiError.Unauthorized)
        }
        // 用 runCatching 而不是 catch (Exception)：两件事一起解决（M2）。
        // ① `CancellationException` 是 `Exception` 的子类，被 catch 住就等于把"页面退出/用户取消"
        //    转成了一次失败——UI 会显示一个根本没发生过的网络错误；
        // ② 兜底本身仍然需要（Ktor/OkHttp 会抛多种 IOException / SerializationException），
        //    而 detekt 的 TooGenericExceptionCaught 只针对 catch 子句，这样不再需要抑制注解。
        return runCatching<NetworkResult<T>> {
            val response: HttpResponse =
                httpClient.request(baseUrl + spec.path) {
                    this.method = spec.method
                    applyHeaders(this, token, spec.etag)
                }
            when {
                response.status.isSuccess() || response.status.value == NOT_MODIFIED ->
                    NetworkResult.Success(spec.mapper(response))

                response.status.value == UNAUTHORIZED -> {
                    tokenProvider.onUnauthorized(spec.channel)
                    NetworkResult.Failure(ApiError.Unauthorized)
                }

                response.status.value == FORBIDDEN ||
                    response.status.value == TOO_MANY_REQUESTS -> {
                    val error = ApiErrorMapper.fromResponse(response)
                    if (error is ApiError.RateLimited && attempt < maxRetries) {
                        delay(retryDelayMillis(error, response, attempt))
                        requestInternal(spec, attempt + 1)
                    } else {
                        NetworkResult.Failure(error)
                    }
                }

                else -> NetworkResult.Failure(ApiErrorMapper.fromResponse(response))
            }
        }.getOrElse { e ->
            // 取消必须原样上抛，不能进失败分支。
            if (e is CancellationException) throw e
            NetworkResult.Failure(ApiErrorMapper.fromException(e))
        }
    }

    /**
     * 计算退避时长（毫秒）：
     * 1. 服务端给了等待时间（`Retry-After` / `X-RateLimit-Reset`）→ 以它为准（上限 [MAX_BACKOFF_MILLIS]）；
     * 2. 二级限流 → 强制冷却 [SECONDARY_LIMIT_COOLDOWN_MILLIS]；
     * 3. 都没有 → 指数退避（2^attempt）并叠加 ±20% 抖动，避免同步重试尖峰。
     */
    internal suspend fun retryDelayMillis(
        error: ApiError.RateLimited,
        response: HttpResponse,
        attempt: Int,
    ): Long {
        val serverWait = error.retryAfterSeconds?.times(MILLIS_PER_SECOND)
        if (isSecondaryRateLimited(response)) {
            return SECONDARY_LIMIT_COOLDOWN_MILLIS
        }
        if (serverWait != null) {
            return serverWait.coerceIn(0L, MAX_BACKOFF_MILLIS)
        }
        val exponential = BASE_BACKOFF_MILLIS shl attempt.coerceAtMost(MAX_SHIFT)
        val jittered = exponential * (1.0 - JITTER_RATIO + random.nextDouble() * 2 * JITTER_RATIO)
        return min(jittered.toLong(), MAX_BACKOFF_MILLIS)
    }

    /**
     * 写请求：成功返回 [MutationResult.Success]，失败返回细粒度 [MutationError]。
     *
     * 幂等操作在网络错误 / 5xx / 限流时按 [MutationRetryPolicy] 自动重试；
     * 每次最终结果都会写入审计（成功与失败都留痕）。
     */
    @Suppress("LongParameterList")
    suspend fun <T> mutate(
        spec: MutationSpec,
        method: HttpMethod,
        path: String,
        body: String? = null,
        channel: ApiChannel = ApiChannel.PRIMARY,
        mapper: suspend (HttpResponse) -> T,
    ): MutationResult<T> {
        if (tokenProvider.tokenFor(channel) == null) {
            return mutationRunner.execute(spec) { MutationAttempt.Failure(MutationError.Unauthorized) }
        }
        return mutationRunner.execute(spec) {
            attemptMutation(method, path, body, channel, mapper)
        }
    }

    /**
     * 二进制写请求（B4 Release 附件上传）：请求体是**原始字节**而不是 JSON 文本。
     *
     * 与 [mutate] 共用同一套 mutation 信封（错误分类、审计留痕、幂等重试策略），
     * 区别只在于 `Content-Type` 由调用方按文件类型指定、body 用 [ByteArrayContent] 直传。
     * GitHub 的资产上传接口不接受 multipart，必须是裸字节流。
     */
    suspend fun <T> mutateBinary(
        spec: MutationSpec,
        path: String,
        body: ByteArray,
        contentType: ContentType,
        channel: ApiChannel = ApiChannel.PRIMARY,
        mapper: suspend (HttpResponse) -> T,
    ): MutationResult<T> {
        if (tokenProvider.tokenFor(channel) == null) {
            return mutationRunner.execute(spec) { MutationAttempt.Failure(MutationError.Unauthorized) }
        }
        return mutationRunner.execute(spec) {
            attemptRequest(
                method = HttpMethod.Post,
                path = path,
                channel = channel,
                mapper = mapper,
            ) { builder, token ->
                applyHeaders(builder, token, etag = null)
                builder.setBody(ByteArrayContent(body, contentType))
            }
        }
    }

    private suspend fun <T> attemptMutation(
        method: HttpMethod,
        path: String,
        body: String?,
        channel: ApiChannel,
        mapper: suspend (HttpResponse) -> T,
    ): MutationAttempt<T> =
        attemptRequest(method = method, path = path, channel = channel, mapper = mapper) { builder, token ->
            applyHeaders(builder, token, etag = null)
            if (body != null) {
                builder.setBody(TextContent(body, ContentType.Application.Json))
            }
        }

    /**
     * 写请求的公共外壳：发请求 → 分类响应（成功 / 401 掉线 / 其余映射错误）。
     *
     * 取消必须原样上抛：写操作被页面退出或任务中止时不能变成"写失败"，
     * 否则 UI 会提示操作失败、用户会重试一次其实已经发生的写。
     */
    private suspend fun <T> attemptRequest(
        method: HttpMethod,
        path: String,
        channel: ApiChannel,
        mapper: suspend (HttpResponse) -> T,
        decorate: (HttpRequestBuilder, String) -> Unit,
    ): MutationAttempt<T> {
        val token = tokenProvider.tokenFor(channel) ?: return MutationAttempt.Failure(MutationError.Unauthorized)
        return runCatching<MutationAttempt<T>> {
            val response =
                httpClient.request(baseUrl + path) {
                    this.method = method
                    decorate(this, token)
                }
            val requestId = response.headers[HEADER_REQUEST_ID]
            if (response.status.isSuccess()) {
                MutationAttempt.Success(mapper(response), response.status.value, requestId)
            } else if (response.status.value == UNAUTHORIZED) {
                tokenProvider.onUnauthorized(channel)
                MutationAttempt.Failure(MutationError.Unauthorized, response.status.value, requestId)
            } else {
                mapMutationFailure(response, requestId)
            }
        }.getOrElse { e ->
            if (e is CancellationException) throw e
            MutationAttempt.Failure(ApiErrorMapper.fromException(e).toMutationError())
        }
    }

    private suspend fun <T> mapMutationFailure(
        response: HttpResponse,
        requestId: String?,
    ): MutationAttempt<T> {
        val text = runCatching { response.bodyAsText() }.getOrDefault("")
        val payload = parseErrorPayload(text)
        val headers =
            MutationHeaders.fromRaw(
                response.headers.entries().associate { it.key to it.value.joinToString(",") },
            )
        val error = MutationErrorMapper.map(response.status.value, payload, headers)
        return MutationAttempt.Failure(error, response.status.value, requestId)
    }

    private fun parseErrorPayload(text: String): GitHubErrorPayload {
        if (text.isBlank()) return GitHubErrorPayload()
        return runCatching {
            val envelope = GitHubJson.decode(GitHubErrorEnvelope.serializer(), text)
            GitHubErrorPayload(
                message = envelope.message,
                errors =
                    envelope.errors.map {
                        FieldError(
                            field = it.field ?: it.resource.orEmpty(),
                            code = it.code.orEmpty(),
                            message = it.message,
                        )
                    },
            )
        }.getOrDefault(GitHubErrorPayload())
    }

    /** 普通读请求的 [ApiError] 转为写操作错误模型（供复用错误文案时使用）。 */
    private fun ApiError.toMutationError(): MutationError =
        when (this) {
            ApiError.Unauthorized -> MutationError.Unauthorized
            is ApiError.RateLimited -> MutationError.RateLimited(retryAfterSeconds)
            ApiError.NotFound -> MutationError.NotFound
            is ApiError.Network -> MutationError.Network(cause)
            is ApiError.Http -> MutationError.Unknown(code, message)
            is ApiError.Unknown -> MutationError.Unknown(message = message)
        }

    /** 请求参数封装：降低内部方法参数数量。 */
    private data class RequestSpec<T>(
        val method: HttpMethod,
        val path: String,
        val channel: ApiChannel,
        val etag: String?,
        val mapper: suspend (HttpResponse) -> T,
    )

    private fun applyHeaders(
        builder: HttpRequestBuilder,
        token: String,
        etag: String?,
    ) {
        builder.header(HttpHeaders.Authorization, "Bearer $token")
        builder.header(HttpHeaders.Accept, "application/vnd.github+json")
        builder.header(API_VERSION_HEADER, API_VERSION)
        if (etag != null) builder.header(HttpHeaders.IfNoneMatch, etag)
    }

    /** 绝对 URL → 相对路径（客户端统一拼 BASE_URL）。 */
    private fun toRelativePath(url: String): String =
        if (url.startsWith(baseUrl)) url.removePrefix(baseUrl) else url

    private companion object {
        const val BASE_URL = "https://api.github.com"
        const val API_VERSION_HEADER = "X-GitHub-Api-Version"
        const val API_VERSION = "2026-03-10"
        const val HEADER_REQUEST_ID = "X-GitHub-Request-Id"
        const val NOT_MODIFIED = 304
        const val UNAUTHORIZED = 401
        const val FORBIDDEN = 403
        const val TOO_MANY_REQUESTS = 429
        const val DEFAULT_MAX_RETRIES = 2
        const val DEFAULT_MAX_PAGES = 5
        const val MILLIS_PER_SECOND = 1000L
        const val BASE_BACKOFF_MILLIS = 1_000L
        const val MAX_BACKOFF_MILLIS = 60_000L
        const val SECONDARY_LIMIT_COOLDOWN_MILLIS = 60_000L
        const val MAX_SHIFT = 6
        const val JITTER_RATIO = 0.2
    }
}

/**
 * 是否为 GitHub 的**二级限流**（secondary rate limit）。
 *
 * 与"主额度耗尽"不同：主额度耗尽看 `X-RateLimit-Remaining == 0`；
 * 二级限流返回 403 且响应体含 `secondary rate limit` 字样，需要更长冷却。
 */
internal suspend fun isSecondaryRateLimited(response: HttpResponse): Boolean {
    if (response.status.value != 403) return false
    val text = runCatching { response.bodyAsText() }.getOrNull().orEmpty()
    return text.contains("secondary rate limit", ignoreCase = true) ||
        text.contains("abuse detection", ignoreCase = true)
}

/** GitHub 错误响应外层结构（仅解析审计与表单错误所需的字段）。 */
@Serializable
private data class GitHubErrorEnvelope(
    val message: String? = null,
    val errors: List<GitHubErrorItemDto> = emptyList(),
)

@Serializable
private data class GitHubErrorItemDto(
    val resource: String? = null,
    val field: String? = null,
    val code: String? = null,
    val message: String? = null,
)
