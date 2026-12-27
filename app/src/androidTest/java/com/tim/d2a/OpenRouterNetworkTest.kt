package com.tim.d2a

import com.tim.d2a.data.*
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class OpenRouterNetworkTest {
    @Test fun safeReadsUseBoundedBackoffAndNeverRetryPermanentErrors() = runBlocking {
        var calls = 0
        val pauses = mutableListOf<Long>()
        val result = OpenRouterNetwork.read(pause = { pauses += it }) {
            if (++calls < 3) throw OpenRouterHttpException(503, 45_000, "try later")
            "ready"
        }
        assertEquals("ready", result)
        assertEquals(listOf(45_000L, 60_000L), pauses)
        var permanentCalls = 0
        try {
            OpenRouterNetwork.read(pause = { fail("Must not back off") }) {
                permanentCalls++
                throw OpenRouterHttpException(401, message = "bad key")
            }
            fail("Must fail")
        } catch (_: OpenRouterHttpException) { }
        assertEquals(1, permanentCalls)
    }

    @Test fun cancellingACallCancelsItsSocketAndRetryAfterBlocksOtherEndpoints() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        var captured: Call? = null
        val blocked = OkHttpClient.Builder().addInterceptor { chain ->
            entered.countDown()
            release.await(10, TimeUnit.SECONDS)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body("{}".toResponseBody("application/json".toMediaType())).build()
        }.build()
        val factory = Call.Factory { request -> blocked.newCall(request).also { captured = it } }
        val job = async(Dispatchers.Default) { OpenRouterNetwork.request("https://openrouter.ai/api/v1/key", "fixture", callFactory = factory) }
        try {
            assertTrue(withContext(Dispatchers.IO) { entered.await(5, TimeUnit.SECONDS) })
            job.cancelAndJoin()
            assertTrue(captured!!.isCanceled())
        } finally { release.countDown(); blocked.dispatcher.executorService.shutdown() }
        val embeddedFailure = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body("""{"choices":[{"finish_reason":"error","error":{"code":401,"message":"invalid credentials"}}]}"""
                    .toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            try {
                OpenRouterNetwork.request("https://openrouter.ai/api/v1/chat/completions", "fixture", callFactory = embeddedFailure)
                fail("HTTP 200 must not hide a provider error")
            } catch (failure: OpenRouterHttpException) {
                assertEquals(401, failure.status)
                assertFalse(failure.retryable)
            }
        } finally { embeddedFailure.dispatcher.executorService.shutdown() }
        var calls = 0
        val limited = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(429)
                .message("rate limited").header("Retry-After", "60")
                .body("""{"error":{"message":"slow down"}}""".toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            try {
                OpenRouterNetwork.request("https://openrouter.ai/api/v1/images", "fixture", callFactory = limited)
                fail("Must report rate limit")
            } catch (failure: OpenRouterHttpException) {
                assertEquals(429, failure.status)
                assertEquals(60_000L, failure.retryAfterMillis)
            }
            try {
                OpenRouterNetwork.request("https://openrouter.ai/api/v1/models", "fixture", callFactory = limited)
                fail("Must respect shared cooldown")
            } catch (deferred: GenerationDeferredException) { assertTrue(deferred.delayMillis > 0) }
            assertEquals(1, calls)
        } finally { limited.dispatcher.executorService.shutdown() }
    }
}
