package com.tim.d2a.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal fun openRouterHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false) // Paid POST retries belong to the durable queue.
        .connectTimeout(20, TimeUnit.SECONDS)
        .dispatcher(Dispatcher().apply { maxRequests = 4; maxRequestsPerHost = 4 })
        .build()


/** Shared socket pool, bounded concurrency, cancellation, and provider-directed cooldown. */
internal object OpenRouterNetwork {
    @Volatile private var connectivity: ConnectivityManager? = null
    @Volatile private var notBefore = 0L
    private val http = openRouterHttpClient()

    fun initialize(context: Context) { connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java) }
    fun connected(): Boolean = connectivity?.let { manager ->
        manager.getNetworkCapabilities(manager.activeNetwork)?.let {
            it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } == true
    } ?: true

    private suspend fun awaitNetwork() {
        val manager = connectivity ?: return
        if (connected()) return
        var callback: ConnectivityManager.NetworkCallback? = null
        try {
            suspendCancellableCoroutine<Unit> { continuation ->
                val delivered = java.util.concurrent.atomic.AtomicBoolean(false)
                callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                            delivered.compareAndSet(false, true)) continuation.resume(Unit)
                    }
                }
                manager.registerDefaultNetworkCallback(requireNotNull(callback))
                if (connected() && delivered.compareAndSet(false, true)) continuation.resume(Unit)
            }
        } finally { callback?.let { runCatching { manager.unregisterNetworkCallback(it) } } }
    }

    /** Screen-scoped reads wait for a network callback; they never poll an offline radio. */
    suspend fun <T> read(pause: suspend (Long) -> Unit = { delay(it) }, block: suspend () -> T): T {
        var retries = 0
        while (true) {
            awaitNetwork()
            try { return block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (deferred: GenerationDeferredException) { pause(deferred.delayMillis) }
            catch (failure: Exception) {
                if (failure is IOException && !connected()) continue
                if (failure !is IOException && (failure !is OpenRouterHttpException || !failure.retryable)) throw failure
                if (retries >= 2) throw failure
                pause(retryDelay(retries++, failure))
            }
        }
    }

    suspend fun request(endpoint: String, key: String, body: JSONObject? = null, readSeconds: Long = 30,
        callFactory: Call.Factory? = null, ioDispatcher: CoroutineDispatcher = Dispatchers.IO): JSONObject = withContext(ioDispatcher) {
        validateOpenRouterEndpoint(endpoint)
        if (!connected()) throw IOException("Waiting for internet connection.")
        val remaining = notBefore - android.os.SystemClock.elapsedRealtime()
        if (remaining > 0) throw GenerationDeferredException(remaining, IOException("OpenRouter requested a cooldown."))
        val request = Request.Builder().url(endpoint).header("Authorization", "Bearer ${key.trim()}")
            .header("X-Title", "Dict-Anki").header("HTTP-Referer", "https://github.com/timdumol/dict2anki")
            .apply { if (body != null) post(body.toString().toRequestBody("application/json".toMediaType())) }.build()
        val factory = callFactory ?: http.newBuilder().readTimeout(readSeconds, TimeUnit.SECONDS)
            .callTimeout(readSeconds + 20, TimeUnit.SECONDS).build()
        val call = factory.newCall(request)
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        val json = response.use {
                            val text = it.body?.string().orEmpty()
                            val value = runCatching { JSONObject(text) }.getOrNull()
                            val choices = value?.optJSONArray("choices")
                            val failedChoice = (0 until (choices?.length() ?: 0)).asSequence()
                                .mapNotNull { choices?.optJSONObject(it) }
                                .firstOrNull { it.has("error") || it.optString("finish_reason") == "error" }
                            val error = value?.optJSONObject("error") ?: failedChoice?.optJSONObject("error")
                            if (!it.isSuccessful || error != null || failedChoice != null) {
                                val status = if (it.isSuccessful) error?.optInt("code", 502) ?: 502 else it.code
                                val retryAfter = parseRetryAfter(it.header("Retry-After"))
                                val cooldown = retryAfter ?: if (status == 429 || status in 500..599) 30_000L else 0L
                                if (cooldown > 0) synchronized(this@OpenRouterNetwork) {
                                    val now = android.os.SystemClock.elapsedRealtime()
                                    notBefore = maxOf(notBefore, now + cooldown.coerceAtMost(Long.MAX_VALUE - now))
                                }
                                throw OpenRouterHttpException(status, retryAfter,
                                    if (status == 401) "OpenRouter rejected this API key. Check that it is correct and active."
                                    else error?.optString("message")?.takeIf(String::isNotBlank) ?: "OpenRouter request failed ($status).")
                            }
                            value ?: throw IOException("OpenRouter returned an invalid response.")
                        }
                        if (continuation.isActive) continuation.resume(json)
                    } catch (failure: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(failure)
                    }
                }
            })
        }
    }
}
