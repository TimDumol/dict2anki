package com.tim.d2a

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tim.d2a.data.*
import com.tim.d2a.ui.DictAnkiApp
import com.tim.d2a.ui.theme.DictAnkiTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class GenerationRecoveryE2ETest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefsName = "recovery-ui-${UUID.randomUUID()}"
    private val prefs get() = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    @After fun cleanup() {
        rule.runOnUiThread { CardGenerationService.cancel(context) }
        rule.waitUntil(15_000) { !CardGenerationService.state.value.running }
        context.deleteSharedPreferences(prefsName)
    }

    private fun request(query: String) = SavedGenerationRequest(query, "Original context",
        LookupDirection.ENGLISH_TO_SPANISH, "original-model", "English", "", false)

    @Test fun resumesOnlyWaitingPhrasesWithOriginalInputsAndKeepsTypingIntact() {
        val waiting = request("a fortunate discovery").copy(entry = DictionaryEntry("discovery", "noun", "A fortunate discovery", source = "Removed dictionary"))
        val uncertain = request("uncertain request")
        val store = GenerationQueueStore(prefs)
        runBlocking { store.add(uncertain); store.activate(uncertain.id); store.add(waiting) }
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val service = object : OpenRouterService by TestOpenRouterService() {
            override suspend fun generateCard(apiKey: String, model: String, targetLanguage: String,
                query: String, context: String, dictionaryEntry: DictionaryEntry?,
                additionalDictionaryEntries: List<DictionaryEntry>, lookupDirection: LookupDirection): AiCardContent {
                calls++
                assertEquals(waiting.query, query)
                assertEquals(waiting.context, context)
                assertEquals(waiting.model, model)
                assertEquals(waiting.direction, lookupDirection)
                assertEquals(waiting.entry, dictionaryEntry)
                entered.complete(Unit)
                release.await()
                return TestOpenRouterService().generateCard(apiKey, model, targetLanguage, query, context,
                    dictionaryEntry, additionalDictionaryEntries, lookupDirection)
            }
        }
        prefs.edit().putBoolean("notification_permission_requested", true).commit()
        rule.runOnUiThread { rule.activity.setContent {
            DictAnkiTheme { DictAnkiApp(preferencesOverride = prefs, openRouterService = service) }
        } }
        connectTestAi(rule)
        rule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("saved-generation-queue"))
        rule.onNodeWithTag("resume-saved-queue").performClick()
        rule.waitUntil(10_000) { entered.isCompleted }
        rule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasText("Word or phrase"))
        rule.onNodeWithText("Word or phrase").performTextReplacement("keep typing this")
        release.complete(Unit)
        rule.waitUntil(10_000) { !CardGenerationService.state.value.running && CardGenerationService.state.value.result == null }
        rule.onNodeWithText("Word or phrase").assertTextContains("keep typing this", substring = false)
        rule.onNodeWithTag("card-editor-screen-list").assertDoesNotExist()
        assertEquals(1, calls)
        runBlocking {
            val records = store.read()
            assertEquals(listOf(uncertain.id), records.map { it.id })
            assertEquals(GenerationStage.INTERRUPTED, records.single().stage)
        }
        assertEquals(waiting.draftKey, DraftStorage.decode(prefs.getString("draft", "[]")!!).single().noteKey)
    }

    @Test fun savedAndNewPhrasesCanJoinAnActiveRetryInOrder() {
        val interrupted = request("interrupted phrase")
        val waiting = request("previously saved phrase")
        val store = GenerationQueueStore(prefs)
        runBlocking {
            store.add(interrupted)
            store.activate(interrupted.id)
            store.add(waiting)
        }
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val service = object : OpenRouterService by TestOpenRouterService() {
            override suspend fun generateCard(apiKey: String, model: String, targetLanguage: String,
                query: String, context: String, dictionaryEntry: DictionaryEntry?,
                additionalDictionaryEntries: List<DictionaryEntry>, lookupDirection: LookupDirection): AiCardContent {
                if (query == interrupted.query) {
                    entered.complete(Unit)
                    release.await()
                }
                return TestOpenRouterService().generateCard(apiKey, model, targetLanguage, query, context,
                    dictionaryEntry, additionalDictionaryEntries, lookupDirection)
            }
        }
        prefs.edit().putBoolean("notification_permission_requested", true).commit()
        rule.runOnUiThread { rule.activity.setContent {
            DictAnkiTheme { DictAnkiApp(preferencesOverride = prefs, openRouterService = service) }
        } }
        connectTestAi(rule)
        val lookup = rule.onNodeWithTag("lookup-screen-list")
        rule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("saved-generation-queue"))
        rule.onNodeWithText("Manage saved phrases").performClick()
        rule.onNodeWithText("Retry").performClick()
        rule.waitUntil(10_000) { entered.isCompleted }
        rule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("saved-generation-queue"))
        rule.onNodeWithTag("resume-saved-queue").performClick()
        rule.waitUntil(5_000) { CardGenerationService.state.value.queued == listOf(waiting.query) }
        lookup.performScrollToNode(hasText("Word or phrase"))
        rule.onNodeWithText("Word or phrase").performTextReplacement("next phrase")
        rule.onNodeWithTag("generate-card").assertIsEnabled().performClick()
        rule.waitUntil(5_000) { CardGenerationService.state.value.queued == listOf(waiting.query, "next phrase") }
        release.complete(Unit)
        rule.waitUntil(10_000) { !CardGenerationService.state.value.running && CardGenerationService.state.value.result == null }
        runBlocking {
            assertTrue(store.read().isEmpty())
            val drafts = store.readDrafts()
            assertEquals(listOf(interrupted.draftKey, waiting.draftKey), drafts.archived.map { it.noteKey })
            assertNotNull(drafts.current)
        }
    }

    @Test fun cancellingImagesKeepsTheLatestTextAndDiscardsScheduledWaitingPhrases() {
        val first = request("first phrase")
        val second = request("second phrase").copy(autoImages = true, imageModel = "test-image")
        val third = request("third phrase")
        val store = GenerationQueueStore(prefs)
        runBlocking { listOf(first, second, third).forEach { store.add(it) } }
        val imageStarted = CompletableDeferred<Unit>()
        val images = object : FlashcardImageService {
            override suspend fun models(key: String) = listOf(ImageModel("test-image", "Test", null, emptyList()))
            override suspend fun generate(context: Context, key: String, model: ImageModel, prompt: String): GeneratedImage {
                imageStarted.complete(Unit)
                return CompletableDeferred<GeneratedImage>().await()
            }
        }
        prefs.edit().putBoolean("notification_permission_requested", true).commit()
        rule.runOnUiThread { rule.activity.setContent {
            DictAnkiTheme {
                DictAnkiApp(preferencesOverride = prefs, openRouterService = TestOpenRouterService(), imageServiceOverride = images)
            }
        } }
        connectTestAi(rule)
        rule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("saved-generation-queue"))
        rule.onNodeWithTag("resume-saved-queue").performClick()
        rule.waitUntil(10_000) { imageStarted.isCompleted }
        assertEquals(listOf(third.query), CardGenerationService.state.value.queued)
        rule.runOnUiThread { CardGenerationService.cancel(context) }
        rule.waitUntil(10_000) { !CardGenerationService.state.value.running && CardGenerationService.state.value.result == null }
        rule.waitForIdle()
        runBlocking {
            assertTrue(store.read().isEmpty())
            val drafts = store.readDrafts()
            assertEquals(second.draftKey, drafts.current?.noteKey)
            assertEquals(listOf(first.draftKey), drafts.archived.map { it.noteKey })
        }
    }

    @Test fun savedTextIsReadyToReviewWithoutRepeatingInterruptedImageWork() {
        val request = request("saved text").copy(autoImages = true, imageModel = "image-model")
        val text = CardDraft("guardado", "[[guardado]]", "saved", "saved", "", "", "", "saved", "guardado", noteKey = request.draftKey)
        val store = GenerationQueueStore(prefs)
        runBlocking { store.add(request); store.activate(request.id); store.checkpoint(request.id, text) }
        prefs.edit().putBoolean("notification_permission_requested", true).commit()
        rule.runOnUiThread { rule.activity.setContent {
            DictAnkiTheme { DictAnkiApp(preferencesOverride = prefs, openRouterService = TestOpenRouterService()) }
        } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("lookup-screen-list").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("resume-draft"))
        rule.onNodeWithTag("saved-generation-queue").assertDoesNotExist()
        rule.onNodeWithTag("resume-draft").performClick()
        rule.onNodeWithTag("card-editor-screen-list").performScrollToNode(hasTestTag("spanish-word-field"))
        rule.onNodeWithTag("spanish-word-field").assertTextContains("guardado")
        assertFalse(CardGenerationService.state.value.running)
        runBlocking { assertTrue(store.read().isEmpty()) }
    }
}
