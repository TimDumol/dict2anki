package com.tim.d2a

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.tim.d2a.data.*
import com.tim.d2a.ui.DictAnkiApp
import com.tim.d2a.ui.theme.DictAnkiTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class LookupReadingE2ETest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefsName = "reading-${UUID.randomUUID()}"
    @After fun cleanup() {
        rule.runOnUiThread { CardGenerationService.cancel(context) }
        rule.waitUntil(15000) { !CardGenerationService.state.value.running }
        context.deleteSharedPreferences(prefsName)
    }

    @Test fun textStaysInPlaceWhenImageFinishesAndDictionaryIsCompact() {
        val textStarted = CompletableDeferred<Unit>()
        val releaseText = CompletableDeferred<Unit>()
        val router = object : OpenRouterService by TestOpenRouterService() {
            override suspend fun generateCard(apiKey: String, model: String, targetLanguage: String,
                query: String, context: String, dictionaryEntry: DictionaryEntry?,
                additionalDictionaryEntries: List<DictionaryEntry>, lookupDirection: LookupDirection): AiCardContent {
                textStarted.complete(Unit)
                releaseText.await()
                return TestOpenRouterService().generateCard(apiKey, model, targetLanguage, query, context,
                    dictionaryEntry, additionalDictionaryEntries, lookupDirection)
            }
        }
        val imageStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val images = object : FlashcardImageService {
            override suspend fun models(key: String) = listOf(ImageModel("fixture", "Fixture", null, emptyList()))
            override suspend fun generate(context: Context, key: String, model: ImageModel, prompt: String): GeneratedImage {
                imageStarted.complete(Unit)
                release.await()
                return GeneratedImage("dictanki_1234.png", null)
            }
        }
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        prefs.edit().putString("image_model", "fixture").putBoolean("notification_permission_requested", true).commit()
        rule.runOnUiThread { rule.activity.setContent {
            DictAnkiTheme { DictAnkiApp(preferencesOverride = prefs, openRouterService = router, imageServiceOverride = images,
                dictionaryOverride = MdxDictionary(context.contentResolver)) }
        } }
        connectTestAi(rule)
        rule.onNodeWithText("Word or phrase").performTextReplacement("tarde")
        rule.onNodeWithText("Word or phrase").performImeAction()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Late; after the expected time.").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasText("Late; after the expected time."))
        rule.onNodeWithText("Late; after the expected time.").assertIsDisplayed()
        rule.onNodeWithText("Create study card").assertDoesNotExist()
        rule.onNodeWithTag("generate-card").performClick()
        rule.waitUntil(10000) { textStarted.isCompleted }
        val dictionaryPosition = rule.onNodeWithText("Dictionary · tarde").fetchSemanticsNode().boundsInRoot.top
        releaseText.complete(Unit)
        rule.waitUntil(10000) { imageStarted.isCompleted }
        assertEquals(dictionaryPosition, rule.onNodeWithText("Dictionary · tarde").fetchSemanticsNode().boundsInRoot.top, 1f)
        val reading = rule.onNodeWithTag("reading-result")
        reading.assertIsDisplayed()
        rule.onNodeWithText("Image generating…").assertExists()
        val before = reading.fetchSemanticsNode().boundsInRoot.top
        release.complete(Unit)
        rule.waitUntil(10000) { !CardGenerationService.state.value.running && CardGenerationService.state.value.result == null }
        reading.assertIsDisplayed()
        assertEquals(before, reading.fetchSemanticsNode().boundsInRoot.top, 1f)
        rule.onNodeWithText("Encontré serendipia en este viaje.").assertExists()
        rule.onNodeWithText("Ready to add · Image ready").assertExists()
        rule.onNodeWithText("View image").assertExists()
        rule.onNodeWithContentDescription("Generated vocabulary illustration").assertDoesNotExist()
    }
}
