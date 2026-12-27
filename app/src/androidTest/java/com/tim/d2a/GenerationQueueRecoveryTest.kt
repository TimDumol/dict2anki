package com.tim.d2a

import android.content.Context
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tim.d2a.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class GenerationQueueRecoveryTest {
    private lateinit var prefs: SharedPreferences
    private lateinit var store: GenerationQueueStore
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "queue-recovery-${UUID.randomUUID()}"

    @Before fun setup() {
        prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        store = GenerationQueueStore(prefs)
    }

    @After fun cleanup() { context.deleteSharedPreferences(name) }

    private fun request(query: String = "me apetece") = SavedGenerationRequest(query,
        "Hoy [[me apetece]] salir.", LookupDirection.SPANISH_TO_ENGLISH,
        "test-model", "English", "image-model", true,
        DictionaryEntry("apetecer", "verb", "to feel like", "Me apetece salir.", "Dictionary"))

    private fun draft(request: SavedGenerationRequest) = CardDraft(request.query, request.context,
        "feel like", "I feel like going out.", "", "", "", "feel like", request.query, noteKey = request.draftKey)

    @Test fun textAndPendingImageIntentAreCommittedTogether() = runBlocking {
        val request = request()
        store.add(request)
        store.activate(request.id)
        store.checkpoint(request.id, draft(request), pendingImage = true)
        val recovered = GenerationQueueStore(prefs).recover().single()
        assertEquals(GenerationStage.WAITING, recovered.stage)
        assertTrue(recovered.imageOnly)
        assertTrue(recovered.autoResume)
        assertTrue(recovered.imagePrompt.isNotBlank())
        assertEquals(draft(request), store.draftFor(request.draftKey))
    }

    @Test fun phrasesSharePersistedConnectionBackoff() = runBlocking {
        assertEquals(30_000L, store.connectionUnavailable(0))
        val reopened = GenerationQueueStore(prefs)
        assertTrue(runCatching { reopened.checkConnectionBackoff() }.exceptionOrNull() is GenerationDeferredException)
        assertEquals(60_000L, reopened.connectionUnavailable(0))
        assertEquals(120_000L, reopened.connectionUnavailable(0))
        reopened.connectionRestored()
        reopened.checkConnectionBackoff()
        assertEquals(30_000L, reopened.connectionUnavailable(0))
    }

    @Test fun deferredAttemptsSurviveRestartAndManualRetryResetsTheBudget() = runBlocking {
        val request = request()
        store.add(request)
        store.activate(request.id)
        store.recordFailure(request.id, 1)
        store.defer(request.id, 60_000)
        val restored = GenerationQueueStore(prefs).recover().single()
        assertEquals(GenerationStage.WAITING, restored.stage)
        assertEquals(1, restored.failedAttempts)
        assertTrue(restored.autoResume)
        assertTrue(restored.notBefore > System.currentTimeMillis())
        // Repeated offline deferrals preserve the paid retry budget.
        repeat(10) { store.activate(request.id); store.defer(request.id, 30_000) }
        assertEquals(1, store.read().single().failedAttempts)
        store.activate(request.id)
        store.failed(request.id, "failed")
        store.retry(request.id)
        assertEquals(0, store.read().single().failedAttempts)
        assertEquals(0L, store.read().single().notBefore)
    }

    @Test fun recoveryDoesNotRemoveBackgroundCheckpointWhileImageIsInProgress() = runBlocking {
        val request = request()
        store.add(request)
        store.activate(request.id)
        GenerationQueueStore.backgroundActiveIds.add(request.id)
        try {
            store.checkpoint(request.id, draft(request))
            assertEquals(GenerationStage.TEXT_READY, store.recover().single().stage)
        } finally { GenerationQueueStore.backgroundActiveIds.remove(request.id) }
        assertTrue(store.recover().isEmpty())
        assertEquals(draft(request), store.readDrafts().current)
    }

    @Test fun addingClaimsDecisionAndRecoveryKeepsDraftWithoutRepeatingInsert() = runBlocking {
        val request = request()
        store.add(request); store.activate(request.id)
        store.checkpoint(request.id, draft(request))
        store.chooseDeck(request.id, 42L)
        assertEquals(42L, store.claimDeck(request.id))
        assertTrue(runCatching { store.chooseDeck(request.id, null) }.isFailure)
        assertTrue(runCatching { store.reject(request.id) }.isFailure)
        assertTrue(store.recover().isEmpty())
        assertEquals(draft(request), store.readDrafts().current)
    }

    @Test fun decisionsSurviveRestartAndCanChangeAfterTextArrives() = runBlocking {
        val request = request()
        store.add(request)
        store.chooseDeck(request.id, 42L)
        assertEquals(42L, GenerationQueueStore(prefs).read().single().addToDeck)
        store.activate(request.id)
        store.checkpoint(request.id, draft(request))
        store.chooseDeck(request.id, null)
        assertNull(store.read().single().addToDeck)
    }

    @Test fun rejectingTextReadyPhraseRemovesItsDraftAndKeepsOtherRequests() = runBlocking {
        val first = request()
        val second = request("segundo")
        store.add(first); store.add(second)
        store.activate(first.id); store.checkpoint(first.id, draft(first))
        store.reject(first.id)
        assertEquals(listOf(second), store.read())
        assertNull(store.readDrafts().current)
        assertTrue(store.readDrafts().archived.isEmpty())
        assertTrue(runCatching { store.checkpoint(first.id, draft(first)) }.isFailure)
    }

    @Test fun waitingRequestsRoundTripAllInputsAndStayWaiting() = runBlocking {
        val first = request()
        val second = request("dar igual").copy(direction = LookupDirection.ENGLISH_TO_SPANISH,
            model = "other-model", imageModel = "", autoImages = false)
        store.add(first)
        store.add(second)
        assertEquals(listOf(first, second), GenerationQueueStore(prefs).recover())
    }

    @Test fun recoveryRechecksServiceStateAfterWaitingForPersistenceLock() = runBlocking {
        val request = request()
        store.add(request)
        store.activate(request.id)
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        var idle = true
        GenerationQueueStore.mutex.lock()
        val recovering = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).async {
            entered.complete(Unit)
            store.recover { idle }
        }
        try {
            entered.await()
            idle = false
        } finally { GenerationQueueStore.mutex.unlock() }
        assertEquals(GenerationStage.ACTIVE, recovering.await().single().stage)
        assertEquals(GenerationStage.INTERRUPTED, store.recover().single().stage)
    }

    @Test fun interruptedRequestsNeverBecomeAutomaticallyRunnable() = runBlocking {
        val first = request()
        val second = request("segundo")
        store.add(first); store.add(second)
        store.activate(first.id)
        val recovered = GenerationQueueStore(prefs).recover()
        assertEquals(GenerationStage.INTERRUPTED, recovered[0].stage)
        assertTrue(recovered[0].error.contains("charged"))
        assertEquals(second, recovered[1])
        assertEquals(recovered, GenerationQueueStore(prefs).recover())
        store.retry(first.id)
        assertEquals(first, store.read()[0])
    }

    @Test fun textCheckpointRecoversDraftWithoutReplayingTextOrImage() = runBlocking {
        val request = request()
        store.add(request); store.activate(request.id)
        val text = draft(request)
        store.checkpoint(request.id, text)
        assertEquals(GenerationStage.TEXT_READY, store.read().single().stage)
        assertTrue(GenerationQueueStore(prefs).recover().isEmpty())
        assertEquals(listOf(text), DraftStorage.decode(prefs.getString("draft", "[]")!!))
    }

    @Test fun checkpointsArchiveLatestDraftAndImageUpdateDoesNotArchiveItself() = runBlocking {
        val first = request("primero")
        val second = request("segundo")
        store.add(first); store.add(second)
        store.activate(first.id); store.checkpoint(first.id, draft(first)); store.remove(first.id)
        store.activate(second.id); store.checkpoint(second.id, draft(second))
        val illustrated = draft(second).copy(imageFilename = "memory.png")
        store.checkpoint(second.id, illustrated)
        assertEquals(listOf(draft(first)), DraftStorage.decode(prefs.getString("draft_archive", "[]")!!))
        assertEquals(listOf(illustrated), DraftStorage.decode(prefs.getString("draft", "[]")!!))
        assertTrue(store.recover().isEmpty())
    }

    @Test fun failuresRetainInputsButNeverRetrySavedText() = runBlocking {
        val request = request()
        store.add(request); store.activate(request.id)
        store.failed(request.id, "Offline")
        assertEquals(request.copy(stage = GenerationStage.FAILED, error = "Offline"), store.read().single())
        store.retry(request.id); store.activate(request.id); store.checkpoint(request.id, draft(request))
        store.failed(request.id, "Image failed")
        assertTrue(store.read().isEmpty())
        assertEquals(request.draftKey, DraftStorage.decode(prefs.getString("draft", "[]")!!).single().noteKey)
    }

    @Test fun unsuccessfulCompletionLeavesWaitingRequestsUntouched() = runBlocking {
        val request = request()
        store.add(request)

        store.interrupted(request.id)
        store.failed(request.id, "Offline")

        assertEquals(listOf(request), store.read())
    }

    @Test fun editingReplacesSavedRequestAtomicallyAndKeepsQueueOrder() = runBlocking {
        val first = request("original")
        val next = request("next")
        val edited = request("edited").copy(context = "new context")
        store.add(first); store.add(next)
        store.add(edited, replacesId = first.id)
        assertEquals(listOf(edited, next), GenerationQueueStore(prefs).recover())
        assertTrue(runCatching { store.add(request(), replacesId = first.id) }.isFailure)
        assertEquals(listOf(edited, next), store.read())
    }

    @Test fun discardCannotRaceAnActiveRequestOrDeleteItsTextCheckpoint() = runBlocking {
        val request = request()
        store.add(request); store.activate(request.id)
        assertTrue(runCatching { store.discard(request.id) }.isFailure)
        store.checkpoint(request.id, draft(request))
        assertTrue(runCatching { store.discard(request.id) }.isFailure)
        assertEquals(GenerationStage.TEXT_READY, store.read().single().stage)
        store.recover()
        val waiting = request("waiting")
        store.add(waiting); store.discard(waiting.id)
        assertTrue(store.read().isEmpty())
    }

    @Test fun missingOrDuplicateRequestsCannotBeSentOrOverwriteDrafts() = runBlocking {
        val request = request()
        store.add(request)
        assertTrue(runCatching { store.checkpoint(request.id, draft(request)) }.isFailure)
        assertNull(prefs.getString("draft", null))
        assertTrue(runCatching { store.add(request) }.isFailure)
        store.activate(request.id)
        assertTrue(runCatching { store.activate(request.id) }.isFailure)
        store.remove(request.id)
        assertTrue(runCatching { store.checkpoint(request.id, draft(request)) }.isFailure)
        assertNull(prefs.getString("draft", null))
    }
}
