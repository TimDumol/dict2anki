package com.tim.d2a

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.tim.d2a.data.*
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeferredGenerationWorkerTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefsName = "deferred-worker-${UUID.randomUUID()}"
    private val prefs get() = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val store get() = GenerationQueueStore(prefs)
    private val request = SavedGenerationRequest("tarde", "", LookupDirection.SPANISH_TO_ENGLISH,
        "fixture", "English", "", false, autoResume = true)

    @After fun cleanup() {
        DeferredGenerationWorker.result.value?.let(DeferredGenerationWorker::acknowledge)
        context.deleteSharedPreferences(prefsName)
    }

    private fun worker(router: OpenRouterService, images: FlashcardImageService = FlashcardImageClient()): DeferredGenerationWorker {
        val runner = CardGenerationRunner(context, MdxDictionary(context.contentResolver), router, images)
        return TestListenableWorkerBuilder<DeferredGenerationWorker>(context)
            .setInputData(workDataOf("requestId" to request.id))
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String,
                    workerParameters: WorkerParameters): ListenableWorker =
                    DeferredGenerationWorker(appContext, workerParameters) {
                        DeferredGenerationEnvironment(store, { "fixture" }, runner)
                    }
            }).build()
    }

    @Test fun automaticImageRetriesNeverRepeatSavedTextGeneration() = runBlocking {
        store.add(request.copy(autoImages = true, imageModel = "image"))
        var textCalls = 0
        var imageCalls = 0
        val router = object : OpenRouterService by TestOpenRouterService() {
            override suspend fun generateCard(apiKey: String, model: String, targetLanguage: String,
                query: String, context: String, dictionaryEntry: DictionaryEntry?,
                additionalDictionaryEntries: List<DictionaryEntry>, lookupDirection: LookupDirection): AiCardContent {
                textCalls++
                return TestOpenRouterService().generateCard(apiKey, model, targetLanguage, query, context,
                    dictionaryEntry, additionalDictionaryEntries, lookupDirection)
            }
        }
        val images = object : FlashcardImageService {
            override suspend fun models(key: String) = listOf(ImageModel("image", "Image", null, emptyList()))
            override suspend fun generate(context: Context, key: String, model: ImageModel, prompt: String): GeneratedImage {
                imageCalls++
                when (imageCalls) {
                    1 -> throw IOException("offline during image generation")
                    2 -> throw OpenRouterHttpException(503, message = "image provider unavailable")
                }
                return GeneratedImage("fixture.png", 0.01)
            }
        }
        assertEquals(ListenableWorker.Result.retry(), worker(router, images).doWork())
        assertTrue(store.read().single().imageOnly)
        assertEquals(0, store.read().single().failedAttempts)
        assertNotNull(store.readDrafts().current)
        store.defer(request.id, 0); store.connectionRestored()
        assertEquals(ListenableWorker.Result.retry(), worker(router, images).doWork())
        assertEquals(1, store.read().single().failedAttempts)
        store.defer(request.id, 0)
        assertEquals(ListenableWorker.Result.success(), worker(router, images).doWork())
        assertEquals(1, textCalls)
        assertEquals(3, imageCalls)
        assertEquals("fixture.png", store.readDrafts().current?.imageFilename)
        assertTrue(store.read().isEmpty())
    }

    @Test fun manualImageJobsUseSavedTextAndKeepThePreviousImageUntilSuccess() = runBlocking {
        val text = CardDraft("tarde", "[[tarde]]", "late", "late", "", "", "", "", "",
            noteKey = request.draftKey, imageFilename = "old.png")
        val imageRequest = request.copy(imageOnly = true, imageModel = "image", imagePrompt = "custom direction")
        store.addImage(imageRequest, text)
        var imageCalls = 0
        val router = object : OpenRouterService by TestOpenRouterService() {
            override suspend fun generateCard(apiKey: String, model: String, targetLanguage: String,
                query: String, context: String, dictionaryEntry: DictionaryEntry?,
                additionalDictionaryEntries: List<DictionaryEntry>, lookupDirection: LookupDirection): AiCardContent =
                error("Text must never be regenerated")
        }
        val images = object : FlashcardImageService {
            override suspend fun models(key: String) = listOf(ImageModel("image", "Image", null, emptyList()))
            override suspend fun generate(context: Context, key: String, model: ImageModel, prompt: String): GeneratedImage {
                assertEquals("custom direction", prompt)
                if (++imageCalls == 1) throw IOException("offline")
                return GeneratedImage("new.png", null)
            }
        }
        assertEquals(ListenableWorker.Result.retry(), worker(router, images).doWork())
        assertEquals("old.png", store.readDrafts().current?.imageFilename)
        store.defer(request.id, 0); store.connectionRestored()
        assertEquals(ListenableWorker.Result.success(), worker(router, images).doWork())
        assertEquals(text.copy(imageFilename = "new.png"), store.readDrafts().current)
    }

    @Test fun connectivityWaitSurvivesRepeatedWorkersAndResumesWithoutLosingBudget() = runBlocking {
        store.add(request)
        var online = false
        var generations = 0
        val router = object : OpenRouterService by TestOpenRouterService() {
            override suspend fun validateApiKey(apiKey: String) {
                if (!online) throw IOException("offline")
            }
            override suspend fun generateCard(apiKey: String, model: String, targetLanguage: String,
                query: String, context: String, dictionaryEntry: DictionaryEntry?,
                additionalDictionaryEntries: List<DictionaryEntry>, lookupDirection: LookupDirection): AiCardContent {
                generations++
                return TestOpenRouterService().generateCard(apiKey, model, targetLanguage, query, context,
                    dictionaryEntry, additionalDictionaryEntries, lookupDirection)
            }
        }
        repeat(5) {
            assertEquals(ListenableWorker.Result.retry(), worker(router).doWork())
            assertEquals(GenerationStage.WAITING, store.recover().single().stage)
            assertEquals(0, store.read().single().failedAttempts)
            assertEquals(0, generations)
            store.defer(request.id, 0) // Simulate the scheduler's backoff elapsing.
            store.connectionRestored()
        }
        online = true
        assertEquals(ListenableWorker.Result.success(), worker(router).doWork())
        assertEquals(1, generations)
        assertTrue(store.read().isEmpty())
        assertEquals(request.draftKey, store.readDrafts().current?.noteKey)
        // A stale duplicate worker cannot send another paid request.
        assertEquals(ListenableWorker.Result.success(), worker(router).doWork())
        assertEquals(1, generations)
    }

    @Test fun losingNetworkDuringValidationRemainsWaitingAndCanResume() = runBlocking {
        store.add(request)
        val entered = CompletableDeferred<Unit>()
        val router = object : OpenRouterService by TestOpenRouterService() {
            override suspend fun validateApiKey(apiKey: String) {
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        val task = async { worker(router).doWork() }
        withTimeout(5_000) { entered.await() }
        task.cancelAndJoin()
        assertEquals(GenerationStage.WAITING, store.recover().single().stage)
        assertEquals(0, store.read().single().failedAttempts)
        assertEquals(ListenableWorker.Result.success(), worker(TestOpenRouterService()).doWork())
        assertTrue(store.read().isEmpty())
    }

    @Test fun generationFailureBudgetPersistsAcrossWorkerExecutions() = runBlocking {
        store.add(request)
        var generations = 0
        val router = object : OpenRouterService by TestOpenRouterService() {
            override suspend fun generateCard(apiKey: String, model: String, targetLanguage: String,
                query: String, context: String, dictionaryEntry: DictionaryEntry?,
                additionalDictionaryEntries: List<DictionaryEntry>, lookupDirection: LookupDirection): AiCardContent {
                generations++
                throw OpenRouterHttpException(503, message = "temporary server failure")
            }
        }
        repeat(2) { failure ->
            assertEquals(ListenableWorker.Result.retry(), worker(router).doWork())
            assertEquals(failure + 1, store.read().single().failedAttempts)
            store.defer(request.id, 0)
        }
        assertEquals(ListenableWorker.Result.failure(), worker(router).doWork())
        assertEquals(3, generations)
        assertEquals(GenerationStage.FAILED, store.read().single().stage)
        assertEquals(3, store.read().single().failedAttempts)
    }
}
