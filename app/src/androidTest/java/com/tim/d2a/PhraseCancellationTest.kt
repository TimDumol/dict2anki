package com.tim.d2a

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import org.junit.Assert.*
import org.junit.Test
import com.tim.d2a.data.CardDraft
import com.tim.d2a.data.LookupResult

class PhraseCancellationTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = android.os.SystemClock.elapsedRealtime() + 15000
        while (!condition()) {
            check(android.os.SystemClock.elapsedRealtime() < deadline) { "Timed out waiting for service" }
            Thread.sleep(25)
        }
    }
    @Test fun textCheckpointArrivesWhileImageIsStillBlocked() = kotlinx.coroutines.runBlocking {
        val imageEntered = CompletableDeferred<Unit>()
        val releaseImage = CompletableDeferred<Unit>()
        val checkpoints = mutableListOf<GenerationResult>()
        val images = object : com.tim.d2a.data.FlashcardImageService {
            override suspend fun models(key: String) = listOf(com.tim.d2a.data.ImageModel("image", "Image", null, emptyList()))
            override suspend fun generate(context: Context, key: String, model: com.tim.d2a.data.ImageModel, prompt: String): com.tim.d2a.data.GeneratedImage {
                imageEntered.complete(Unit)
                releaseImage.await()
                return com.tim.d2a.data.GeneratedImage("fixture.png", null)
            }
        }
        val runner = com.tim.d2a.data.CardGenerationRunner(context,
            com.tim.d2a.data.MdxDictionary(context.contentResolver), TestOpenRouterService(), images)
        val request = com.tim.d2a.data.SavedGenerationRequest("tarde", "", com.tim.d2a.data.LookupDirection.SPANISH_TO_ENGLISH,
            "test", "English", "image", true)
        val task = kotlinx.coroutines.CoroutineScope(coroutineContext).async {
            runner.generate(request, "fixture", null) { checkpoints += it }
        }
        try {
            kotlinx.coroutines.withTimeout(5000) { imageEntered.await() }
            assertFalse(task.isCompleted)
            assertEquals(1, checkpoints.size)
            assertTrue(checkpoints.single().draft.meaning.isNotBlank())
            assertTrue(checkpoints.single().draft.imageFilename.isBlank())
            releaseImage.complete(Unit)
            assertEquals("fixture.png", task.await().draft.imageFilename)
            assertEquals(2, checkpoints.size)
        } finally { task.cancel() }
    }

    @Test fun rejectingActivePhraseCancelsOnlyThatPhrase() {
        val activity = instrumentation.startActivitySync(android.content.Intent(context, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        val prefsName = "reject-one-${java.util.UUID.randomUUID()}"
        val store = com.tim.d2a.data.GenerationQueueStore(context.getSharedPreferences(prefsName, Context.MODE_PRIVATE))
        val first = com.tim.d2a.data.SavedGenerationRequest("primero", "", com.tim.d2a.data.LookupDirection.SPANISH_TO_ENGLISH,
            "test", "English", "", false)
        val second = first.copy(id = java.util.UUID.randomUUID().toString(), query = "segundo", draftKey = java.util.UUID.randomUUID().toString())
        val entered = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        var secondRan = false
        try {
            kotlinx.coroutines.runBlocking { store.add(first); store.add(second) }
            instrumentation.runOnMainSync {
                CardGenerationService.startSaved(context, first, store) {
                    entered.complete(Unit)
                    try { CompletableDeferred<GenerationResult>().await() }
                    finally { cancelled.complete(Unit) }
                }
                CardGenerationService.startSaved(context, second, store) {
                    secondRan = true
                    val draft = CardDraft("segundo", "El segundo", "second", "The second", "", "", "", "second", "segundo")
                    GenerationResult(draft, LookupResult("segundo", emptyList(), dictionaryName = "Test"), null, null)
                }
            }
            awaitCondition { entered.isCompleted }
            instrumentation.runOnMainSync { CardGenerationService.reject(context, first.id) }
            kotlinx.coroutines.runBlocking { store.reject(first.id) }
            awaitCondition { !CardGenerationService.state.value.running }
            assertTrue(cancelled.isCompleted)
            assertTrue(secondRan)
            kotlinx.coroutines.runBlocking { assertTrue(store.read().isEmpty()) }
        } finally {
            instrumentation.runOnMainSync { context.stopService(android.content.Intent(context, CardGenerationService::class.java)); activity.finish() }
            context.deleteSharedPreferences(prefsName)
        }
    }

}
