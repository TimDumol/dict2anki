package com.tim.d2a.data

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GenerationRetryTest {
    @Test fun offlineWaitsIndefinitelyWithoutSpendingRetriesOrSendingGeneration() = runBlocking {
        var attempts = 0
        var failures = 0
        repeat(100) {
            try {
                withGenerationRetries(failedAttempts = failures,
                    confirmConnection = { throw IOException("offline") },
                    recordFailure = { failures = it }) { attempts++; "ready" }
                fail("Must defer")
            } catch (_: GenerationDeferredException) { }
        }
        assertEquals(0, failures)
        assertEquals(0, attempts)
        val result = withGenerationRetries(failedAttempts = failures,
            confirmConnection = {}, recordFailure = { failures = it }) { attempts++; "ready" }
        assertEquals("ready", result)
        assertEquals(1, attempts)
    }

    @Test fun twoGenerationRetriesRemainAfterAnyNumberOfConnectivityFailures() = runBlocking {
        var failures = 0
        var attempts = 0
        repeat(3) { expected ->
            repeat(10) {
                try {
                    withGenerationRetries(failedAttempts = failures,
                        confirmConnection = { throw IOException("offline") },
                        recordFailure = { failures = it }) { attempts++; "ready" }
                    fail("Must defer")
                } catch (_: GenerationDeferredException) { }
            }
            assertEquals(expected, failures)
            val failure = OpenRouterHttpException(503, message = "unavailable")
            try {
                withGenerationRetries(failedAttempts = failures, confirmConnection = {},
                    recordFailure = { failures = it }) { attempts++; throw failure }
                fail("Must throw")
            } catch (deferred: GenerationDeferredException) {
                assertTrue(expected < 2)
                assertEquals(30_000L * (1L shl expected), deferred.delayMillis)
            } catch (caught: OpenRouterHttpException) {
                assertEquals(2, expected)
                assertSame(failure, caught)
            }
        }
        assertEquals(3, attempts)
        assertEquals(3, failures)
    }

    @Test fun connectionLostAfterValidationDoesNotSpendRetryBudget() = runBlocking {
        var failures = 1
        try {
            withGenerationRetries(failedAttempts = failures, confirmConnection = {},
                recordFailure = { failures = it }) { throw IOException("connection lost") }
            fail("Must defer")
        } catch (_: GenerationDeferredException) { }
        assertEquals(1, failures)
    }

    @Test fun serverReachabilityProbesDoNotSpendGenerationBudget() = runBlocking {
        var failures = 0
        try {
            withGenerationRetries(confirmConnection = { throw OpenRouterHttpException(503, message = "down") },
                recordFailure = { failures = it }) { fail("Must not generate") }
            fail("Must defer")
        } catch (_: GenerationDeferredException) { }
        assertEquals(0, failures)
    }

    @Test fun invalidCredentialsAndInvalidRequestsFailWithoutRetrying() = runBlocking {
        for (status in listOf(400, 401, 402, 403, 404, 422)) {
            val failure = OpenRouterHttpException(status, message = "permanent")
            try {
                withGenerationRetries(confirmConnection = { throw failure }) { fail("Must not generate") }
                fail("Must fail permanently")
            } catch (caught: OpenRouterHttpException) { assertSame(failure, caught) }
            try {
                withGenerationRetries(confirmConnection = {}) { throw failure }
                fail("Must fail permanently")
            } catch (caught: OpenRouterHttpException) { assertSame(failure, caught) }
        }
    }

    @Test fun respectsRetryAfterAndInFlightSpendingLimits() = runBlocking {
        for (status in listOf(429, 503, 402)) {
            try {
                withGenerationRetries(confirmConnection = {}) {
                    throw OpenRouterHttpException(status, 120_000L, "retry later")
                }
                fail("Must defer")
            } catch (deferred: GenerationDeferredException) { assertEquals(120_000L, deferred.delayMillis) }
        }
    }

    @Test fun cancellationDuringValidationOrGenerationNeverDefers() = runBlocking {
        val cancellation = CancellationException("cancelled")
        try {
            withGenerationRetries(confirmConnection = { throw cancellation }) { fail("Must not generate") }
            fail("Must cancel")
        } catch (caught: CancellationException) { assertSame(cancellation, caught) }
        try {
            withGenerationRetries(confirmConnection = {}) { throw cancellation }
            fail("Must cancel")
        } catch (caught: CancellationException) { assertSame(cancellation, caught) }
    }

    @Test fun parsesRetryAfterSecondsAndHttpDates() {
        assertEquals(60_000L, parseRetryAfter("60"))
        assertEquals(60_000L, parseRetryAfter("Wed, 21 Oct 2015 07:28:00 GMT", 1445412420000L))
        assertEquals(0L, parseRetryAfter("Wed, 21 Oct 2015 07:28:00 GMT", 1445412600000L))
        assertNull(parseRetryAfter("-1"))
        assertNull(parseRetryAfter("invalid"))
        assertNull(parseRetryAfter(null))
    }
}
