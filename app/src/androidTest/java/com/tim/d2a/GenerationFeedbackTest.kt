package com.tim.d2a

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tim.d2a.data.*
import com.tim.d2a.ui.DictAnkiApp
import com.tim.d2a.ui.theme.DictAnkiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GenerationFeedbackTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun tappingPlacesCursorAndClearButtonAllowsANewWord() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("word-input-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        rule.runOnUiThread { rule.activity.setContent {
            DictAnkiTheme { DictAnkiApp(persistSettings = false, preferencesOverride = prefs) }
        } }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Word or phrase").fetchSemanticsNodes().isNotEmpty() }
        val field = rule.onNodeWithText("Word or phrase")
        field.performTextInput("tardee")
        field.performTouchInput { click(center) }
        val selection = field.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange]
        org.junit.Assert.assertTrue("A tap should place a cursor", selection.collapsed)
        rule.onNodeWithContentDescription("Clear word or phrase").performClick()
        field.assertTextContains("")
        rule.onNodeWithContentDescription("Clear word or phrase").assertDoesNotExist()
        field.performTextInput("tarde")
        field.assertTextContains("tarde")
        rule.onNodeWithContentDescription("Clear word or phrase").assertExists()
    }

    @Test fun rapidCharacterEventsKeepTheirOriginalOrder() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("typing-events-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        rule.runOnUiThread { rule.activity.setContent {
            DictAnkiTheme { DictAnkiApp(persistSettings = false, preferencesOverride = prefs) }
        } }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Word or phrase").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Word or phrase").performClick()
        InstrumentationRegistry.getInstrumentation().sendStringSync("tarde")
        rule.onNodeWithText("Word or phrase").assertTextContains("tarde", substring = false)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Late; after the expected time.").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun editedPhraseIsSubmittedAndFailureIsVisibleBesideGenerate() {
        var submitted: String? = null
        val service = object : OpenRouterService by TestOpenRouterService() {
            override suspend fun generateCard(apiKey: String, model: String, targetLanguage: String,
                query: String, context: String, dictionaryEntry: DictionaryEntry?,
                additionalDictionaryEntries: List<DictionaryEntry>, lookupDirection: LookupDirection): AiCardContent {
                submitted = query
                error("Test provider unavailable. Try again.")
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("generation-feedback-test", Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean("notification_permission_requested", true).commit()
        rule.runOnUiThread { rule.activity.setContent {
            DictAnkiTheme { DictAnkiApp(openRouterService = service, persistSettings = false, preferencesOverride = prefs) }
        } }
        connectTestAi(rule)
        val list = rule.onNodeWithTag("lookup-screen-list")
        list.performScrollToNode(hasText("Word or phrase"))
        rule.onNodeWithText("Word or phrase").performTextReplacement("old phrase")
        rule.onNodeWithText("Word or phrase").performTextReplacement("arrimarse")
        // A selection-only IME update must not disconnect displayed text from submitted text.
        rule.onNodeWithText("Word or phrase").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.SetSelection) { it(0, 9, false) }
        rule.onNodeWithTag("generate-card").assertIsEnabled().performClick()
        rule.waitUntil(10_000) { !CardGenerationService.state.value.running && submitted != null }
        assertEquals("arrimarse", submitted)
        rule.onNodeWithText("Test provider unavailable. Try again.", substring = true).assertIsDisplayed()
        list.performScrollToNode(hasText("Word or phrase"))
        rule.onNodeWithText("Word or phrase").performTextReplacement("x".repeat(201))
        rule.onNodeWithTag("generate-card").performClick()
        rule.onNodeWithText("Use a word or phrase up to 200 characters and a surrounding passage up to 12,000 characters.").assertIsDisplayed()
    }
}
