package com.tim.d2a

import android.content.Context
import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.runtime.mutableStateOf
import com.tim.d2a.data.OpenRouterService
import com.tim.d2a.ui.DictAnkiApp
import com.tim.d2a.ui.theme.DictAnkiTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureE2ETest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun send(action: String, extra: String, text: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainActivity::class.java).apply {
            this.action = action
            type = "text/plain"
            putExtra(extra, text)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, intent) }
    }

    @Test fun capturedWordGeneratesWithoutLeavingLookupAndBackExits() {
        val capture = mutableStateOf<TextCapture?>(null)
        val service = TestOpenRouterService()
        val prefs = rule.activity.getSharedPreferences("capture-word-test", Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean("notification_permission_requested", true).commit()
        rule.runOnUiThread {
            rule.activity.setContent {
                DictAnkiTheme {
                    DictAnkiApp(
                        capture = capture.value,
                        preferencesOverride = prefs,
                        openRouterService = service,
                        persistSettings = false,
                        onExitCapture = { rule.activity.finish() },
                    )
                }
            }
        }
        connectTestAi(rule)
        rule.runOnIdle { capture.value = TextCapture("tarde") }
        try {
            rule.waitUntil(10_000) {
                !CardGenerationService.state.value.running && CardGenerationService.state.value.result == null &&
                    rule.onAllNodesWithText("More examples · Edit card").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (error: Throwable) {
            android.util.Log.e("CaptureTest", "Generation state: ${CardGenerationService.state.value}")
            rule.onRoot().printToLog("CaptureTest")
            throw error
        }
        rule.onNodeWithText("Word or phrase").assertTextContains("")
        rule.onNodeWithTag("lookup-screen-list").assertExists()
        rule.onNodeWithText("More examples · Edit card").performScrollTo().assertIsEnabled().performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("AI-generated · always editable").fetchSemanticsNodes().isNotEmpty()
        }
        val activity = rule.activity
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitUntil(5_000) { activity.isFinishing || activity.isDestroyed }
    }

    @Test fun capturedWordQueuesWhileSavedKeyValidationIsWaitingForConnectivity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "capture-offline-key-${java.util.UUID.randomUUID()}"
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        prefs.edit().putString("openrouter_key", "offline-key").putBoolean("notification_permission_requested", true).commit()
        val service = object : OpenRouterService by TestOpenRouterService() {
            override suspend fun validateApiKey(apiKey: String) { kotlinx.coroutines.awaitCancellation() }
        }
        try {
            rule.runOnUiThread {
                rule.activity.setContent {
                    DictAnkiTheme {
                        DictAnkiApp(capture = TextCapture("tarde"), openRouterService = service, preferencesOverride = prefs)
                    }
                }
            }
            rule.waitUntil(5_000) { prefs.getString("generation_queue_v1", "[]")!!.contains("tarde") }
            rule.onNodeWithTag("lookup-screen-list").assertExists()
            rule.onNodeWithText("Word or phrase").assertTextContains("")
            rule.onNodeWithTag("generation-queue").assertDoesNotExist()
        } finally {
            kotlinx.coroutines.runBlocking {
                val store = com.tim.d2a.data.GenerationQueueStore(prefs)
                store.read().forEach { DeferredGenerationWorker.cancel(context, it.id) }
                store.cancelWaiting()
            }
            context.deleteSharedPreferences(prefsName)
        }
    }

    @Test fun processTextBackFinishesActivity() {
        val paragraph = "A long paragraph from a book gives useful context for the expression that I would like to learn today."
        send(Intent.ACTION_PROCESS_TEXT, Intent.EXTRA_PROCESS_TEXT, paragraph)
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText(paragraph).fetchSemanticsNodes().isNotEmpty()
        }
        rule.activityRule.scenario.recreate()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText(paragraph).fetchSemanticsNodes().isNotEmpty()
        }
        val activity = rule.activity
        rule.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitUntil(5_000) { activity.isFinishing || activity.isDestroyed }
    }

    @Test fun sharedParagraphBecomesContextWithoutGenerating() {
        val paragraph = "A long paragraph from a book gives useful context for the expression that I would like to learn today."
        send(Intent.ACTION_SEND, Intent.EXTRA_TEXT, paragraph)
        rule.waitUntil(10_000) { rule.onAllNodesWithText(paragraph).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Where did you hear it?").assertTextContains(paragraph)
        rule.onAllNodes(hasTestTag("generate-card") and isEnabled()).assertCountEquals(0)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun contextTypingPreservesInsertionOrderAndCursorAcrossRecreation() {
        val sentence = "Hoy me apetece salir contigo"
        send(Intent.ACTION_SEND, Intent.EXTRA_TEXT, sentence)
        rule.waitUntil(10_000) { rule.onAllNodesWithText(sentence).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasText("Where did you hear it?"))
        val field = rule.onNodeWithText("Where did you hear it?")
        field.performTextInputSelection(TextRange(4))
        // Each edit must retain the new cursor even after parent recomposition.
        "realmente ".forEach { field.performTextInput(it.toString()) }
        val expected = "Hoy realmente me apetece salir contigo"
        field.assertTextContains(expected)
        field.performTextInputSelection(TextRange(4, 13))
        rule.activityRule.scenario.recreate()
        rule.waitUntil(10_000) { rule.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("use-selected-phrase").performScrollTo().performClick()
        rule.onNodeWithText("Word or phrase").assertTextContains("realmente")
        rule.onNodeWithText("Where did you hear it?").assertTextContains(expected)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun sharedShortSentenceWithoutPeriodAllowsPhraseSelection() {
        val sentence = "Hoy me apetece salir contigo"
        send(Intent.ACTION_SEND, Intent.EXTRA_TEXT, sentence)
        rule.waitUntil(10_000) { rule.onAllNodesWithText(sentence).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hasTestTag("generate-card") and isEnabled()).assertCountEquals(0)
        rule.onNodeWithTag("use-selected-phrase").assertIsNotEnabled()
        rule.onNodeWithText("Where did you hear it?").performTextInputSelection(TextRange(4, 14))
        rule.onNodeWithTag("use-selected-phrase").performScrollTo().performClick()
        rule.onNodeWithText("Word or phrase").assertTextContains("me apetece")
        rule.onNodeWithText("Where did you hear it?").assertTextContains(sentence)
        rule.onNodeWithTag("generate-card").assertIsEnabled()
        rule.activityRule.scenario.recreate()
        rule.waitUntil(10_000) { rule.onAllNodesWithText(sentence).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Where did you hear it?").assertTextContains(sentence)
        rule.onNodeWithText("Word or phrase").assertTextContains("me apetece")
    }

    @Test fun sharedSentenceAllowsTappingWordsForSingleAndMultiWordPhrase() {
        val sentence = "¡Hoy me apetece salir contigo!"
        send(Intent.ACTION_SEND, Intent.EXTRA_TEXT, sentence)
        rule.waitUntil(10_000) { rule.onAllNodesWithText(sentence).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("context-word-picker").assertExists()

        rule.onNodeWithTag("context-word-1").performScrollTo().performClick()
        rule.onNodeWithText("Word or phrase").assertTextContains("me")
        rule.onNodeWithTag("generate-card").assertIsEnabled()

        rule.onNodeWithTag("context-word-2").performScrollTo().performClick()
        rule.onNodeWithText("Word or phrase").assertTextContains("me apetece")
        rule.onNodeWithTag("generate-card").assertIsEnabled()

        rule.onNodeWithTag("context-word-4").performScrollTo().performClick()
        rule.onNodeWithText("Word or phrase").assertTextContains("contigo")
        rule.onNodeWithTag("generate-card").assertIsEnabled()

        rule.onNodeWithTag("context-word-4").performScrollTo().performClick()
        rule.onNodeWithText("Word or phrase").assertTextContains("")
        rule.onAllNodes(hasTestTag("generate-card") and isEnabled()).assertCountEquals(0)
    }

    @Test fun processTextContextAliasOpensShortSentenceAsContext() {
        val sentence = "Hoy me apetece salir"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            component = android.content.ComponentName(context.packageName, "com.tim.d2a.ContextCaptureActivity")
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, sentence)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, intent) }
        rule.waitUntil(10_000) { rule.onAllNodesWithText(sentence).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hasTestTag("generate-card") and isEnabled()).assertCountEquals(0)
        rule.onNodeWithTag("context-word-2").performScrollTo().performClick()
        rule.onNodeWithText("Word or phrase").assertTextContains("apetece")
        rule.onNodeWithTag("generate-card").assertIsEnabled()
    }
}
