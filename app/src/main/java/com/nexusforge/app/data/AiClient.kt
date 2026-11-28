package com.nexusforge.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

class TransientNetworkException(
    message: String,
    val httpCode: Int? = null,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

/**
 * Talks to any OpenAI-compatible `/chat/completions` endpoint (OpenAI, Gemini, DeepSeek,
 * OpenRouter, Groq, Mistral, Ollama, LM Studio, custom gateways).
 * Uses a shared keep-alive OkHttp pool with HTTP/2 ping intervals and unlimited streaming read/call
 * timeouts so long reasoning ("thinking") phases don't drop connections.
 */
class AiClient(private val config: ProviderConfig) {

    private val normalizedBaseUrl = config.baseUrl.trim().trimEnd('/')
    private val instanceTag = "aiclient_${UUID.randomUUID()}"

    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    /** Raw SSE `data:` payload lines, one per emission, terminated by `[DONE]` or `close()`. */
    fun streamChatCompletion(request: ChatRequest): Flow<String> = callbackFlow {
        val body = json.encodeToString(request)
            .toRequestBody("application/json; charset=utf-8".toMediaType())

        val builder = Request.Builder()
            .url("$normalizedBaseUrl/chat/completions")
            .tag(instanceTag)
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-cache")
            .header("Connection", "keep-alive")
            .post(body)

        if (config.apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${config.apiKey}")
        }

        val eventSource = EventSources.createFactory(sharedHttpClient).newEventSource(
            builder.build(),
            object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    val trimmed = data.trim()
                    if (trimmed == "[DONE]") {
                        close()
                    } else if (trimmed.isNotBlank()) {
                        trySend(trimmed)
                    }
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    val code = response?.code
                    val bodyText = runCatching { response?.body?.string() }.getOrNull().orEmpty()
                    val isTransientHttp = code != null && code in TRANSIENT_HTTP_CODES
                    val isTransientException = t != null && isRetryableThrowable(t)

                    val message = when {
                        code == 401 || code == 403 -> "Provider rejected the request (HTTP $code) — check your API key."
                        code == 429 -> "Rate limit reached (HTTP 429) — retrying shortly."
                        code != null -> "Provider error $code${if (bodyText.isNotBlank()) ": ${bodyText.take(300)}" else ""}"
                        t != null -> "Connection failed: ${t.message ?: t::class.simpleName}"
                        else -> "Unknown network error."
                    }
                    val error = if (isTransientHttp || (code == null && isTransientException)) {
                        TransientNetworkException(message, code, t)
                    } else {
                        IllegalStateException(message, t)
                    }
                    close(error)
                }

                override fun onClosed(eventSource: EventSource) {
                    close()
                }
            }
        )

        awaitClose {
            Thread { runCatching { eventSource.cancel() } }.start()
        }
    }

    /** Cancels only calls initiated by this [AiClient] instance without evicting the shared pool. */
    fun close() {
        Thread {
            runCatching {
                for (call in sharedHttpClient.dispatcher.queuedCalls()) {
                    if (call.request().tag() == instanceTag) call.cancel()
                }
                for (call in sharedHttpClient.dispatcher.runningCalls()) {
                    if (call.request().tag() == instanceTag) call.cancel()
                }
            }
        }.start()
    }

    companion object {
        private val TRANSIENT_HTTP_CODES = setOf(408, 425, 429, 500, 502, 503, 504, 520, 522, 524)

        private val sharedDispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }

        private val sharedHttpClient: OkHttpClient = OkHttpClient.Builder()
            .dispatcher(sharedDispatcher)
            .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
            .connectTimeout(45, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // Unlimited for long SSE reasoning & code generation
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS) // Never prematurely abort long-thinking calls
            .pingInterval(20, TimeUnit.SECONDS) // HTTP/2 keep-alive during silent thinking
            .retryOnConnectionFailure(true)
            .build()

        fun isRetryableError(t: Throwable): Boolean {
            if (t is TransientNetworkException) return true
            return isRetryableThrowable(t)
        }

        private fun isRetryableThrowable(t: Throwable?): Boolean {
            var curr: Throwable? = t
            var depth = 0
            while (curr != null && depth < 6) {
                when (curr) {
                    is SocketTimeoutException,
                    is SocketException,
                    is EOFException,
                    is ConnectException,
                    is UnknownHostException,
                    is SSLException,
                    is IOException -> return true
                }
                curr = curr.cause
                depth++
            }
            return false
        }

        /**
         * Queries `GET {baseUrl}/models` to verify connectivity and discover available model IDs
         * from any OpenAI-compatible provider endpoint.
         */
        suspend fun fetchModels(baseUrl: String, apiKey: String): Result<Pair<List<String>, Long>> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val normalized = baseUrl.trim().trimEnd('/')
                    require(normalized.startsWith("http://") || normalized.startsWith("https://")) {
                        "Base URL must start with http:// or https://"
                    }
                    val reqBuilder = Request.Builder()
                        .url("$normalized/models")
                        .get()
                    if (apiKey.isNotBlank()) {
                        reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
                    }
                    val startMs = System.currentTimeMillis()
                    val probeClient = sharedHttpClient.newBuilder()
                        .readTimeout(20, TimeUnit.SECONDS)
                        .callTimeout(25, TimeUnit.SECONDS)
                        .build()

                    probeClient.newCall(reqBuilder.build()).execute().use { response ->
                        val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        val raw = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            throw IllegalStateException(
                                "HTTP ${response.code}${if (raw.isNotBlank()) ": ${raw.take(200)}" else ""}"
                            )
                        }
                        val root = Json { ignoreUnknownKeys = true; isLenient = true }.parseToJsonElement(raw)
                        val dataArr = root.jsonObject["data"]?.jsonArray
                        val modelsArr = root.jsonObject["models"]?.jsonArray
                        val ids = buildList {
                            dataArr?.forEach { elem ->
                                elem.jsonObject["id"]?.jsonPrimitive?.content?.trim()
                                    ?.removePrefix("models/")
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let(::add)
                            }
                            if (isEmpty()) {
                                modelsArr?.forEach { elem ->
                                    val obj = elem.jsonObject
                                    (obj["id"] ?: obj["name"])?.jsonPrimitive?.content?.trim()
                                        ?.removePrefix("models/")
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let(::add)
                                }
                            }
                        }.distinct().sortedWith(
                            compareByDescending<String> { it.contains("gemini-4", ignoreCase = true) || it.contains("gpt-4.1", ignoreCase = true) }
                                .thenByDescending { it.contains("gemini-3.8", ignoreCase = true) || it.contains("gemini-3", ignoreCase = true) }
                                .thenBy { it }
                        )
                        ids to elapsedMs
                    }
                }
            }
    }
}
