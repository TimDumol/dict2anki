package com.tim.d2a.data

import java.io.IOException
import kotlinx.coroutines.CancellationException

internal class OpenRouterHttpException(
    val status: Int,
    val retryAfterMillis: Long? = null,
    message: String,
) : IllegalStateException(message) {
    val retryable: Boolean get() = status == 408 || status == 429 || status in 500..599 ||
        (status == 402 && retryAfterMillis != null)
}

/** A durable scheduler must release execution resources and resume this request later. */
internal class GenerationDeferredException(
    val delayMillis: Long,
    cause: Exception,
    val connectionFailure: Boolean = false,
) :
    Exception("Waiting for OpenRouter. Will retry automatically when connected.", cause)

/** One scheduled execution. Connectivity failures never consume the generation retry budget. */
internal suspend fun <T> withGenerationRetries(
    failedAttempts: Int = 0,
    confirmConnection: suspend () -> Unit,
    recordFailure: suspend (Int) -> Unit = {},
    generate: suspend () -> T,
): T {
    try {
        confirmConnection()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (deferred: GenerationDeferredException) {
        throw deferred
    } catch (failure: Exception) {
        if (failure is OpenRouterHttpException && !failure.retryable) throw failure
        throw GenerationDeferredException(retryDelay(failedAttempts, failure), failure, connectionFailure = true)
    }
    try {
        return generate()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: IOException) {
        // The network may disappear between validation and the generation request.
        throw GenerationDeferredException(retryDelay(failedAttempts, failure), failure, connectionFailure = true)
    } catch (deferred: GenerationDeferredException) {
        throw deferred
    } catch (failure: Exception) {
        if (failure is OpenRouterHttpException && !failure.retryable) throw failure
        val failures = failedAttempts + 1
        recordFailure(failures)
        if (failures >= 3) throw failure
        throw GenerationDeferredException(retryDelay(failures - 1, failure), failure)
    }
}

internal fun retryDelay(failures: Int, failure: Exception): Long = maxOf(
    30_000L * (1L shl failures.coerceIn(0, 9)),
    (failure as? OpenRouterHttpException)?.retryAfterMillis ?: 0L,
)

internal fun parseRetryAfter(value: String?, nowMillis: Long = System.currentTimeMillis()): Long? {
    val header = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    header.toLongOrNull()?.let { seconds ->
        return seconds.takeIf { it >= 0 }?.coerceAtMost(Long.MAX_VALUE / 1000)?.times(1000)
    }
    return runCatching {
        val at = java.time.ZonedDateTime.parse(header, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant().toEpochMilli()
        (at - nowMillis).coerceAtLeast(0)
    }.getOrNull()
}
