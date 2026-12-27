package com.tim.d2a

import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tim.d2a.data.CardDraft
import com.tim.d2a.data.LookupResult
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CardGenerationServiceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun awaitCondition(predicate: () -> Boolean) {
        rule.waitUntil(timeoutMillis = 15_000, condition = predicate)
    }

    @After fun cleanup() {
        instrumentation.runOnMainSync {
            context.stopService(android.content.Intent(context, CardGenerationService::class.java))
        }
        awaitCondition { !CardGenerationService.state.value.running }
        context.getSystemService(NotificationManager::class.java).cancelAll()
    }

    @Test fun generationSurvivesBackgroundAndActivityRecreationAndNotifies() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            try {
                instrumentation.uiAutomation.grantRuntimePermission(
                    context.packageName, android.Manifest.permission.POST_NOTIFICATIONS,
                )
            } catch (_: SecurityException) {
                // Some devices deny shell permission grants; exercise the real permission dialog.
                rule.runOnUiThread {
                    rule.activity.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 900)
                }
                awaitCondition {
                    val root = instrumentation.uiAutomation.rootInActiveWindow
                    val allow = listOf("com.android.permissioncontroller", "com.google.android.permissioncontroller")
                        .flatMap { root?.findAccessibilityNodeInfosByViewId("$it:id/permission_allow_button").orEmpty() }
                        .firstOrNull()
                    allow?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                }
            }
        }
        val release = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val draft = CardDraft("prueba", "Una prueba", "test", "A test", "", "", "", "test", "prueba")
        rule.runOnUiThread {
            CardGenerationService.start(context) {
                entered.complete(Unit)
                release.await()
                GenerationResult(draft, LookupResult("prueba", emptyList(), dictionaryName = "Test"), null, null)
            }
        }
        awaitCondition { entered.isCompleted }
        awaitCondition { manager.activeNotifications.any { it.id == 1001 } }
        rule.activityRule.scenario.recreate()
        rule.runOnUiThread { rule.activity.moveTaskToBack(true) }
        assertTrue(CardGenerationService.state.value.running)
        release.complete(Unit)
        awaitCondition { !CardGenerationService.state.value.running && manager.activeNotifications.any { it.id == 1002 } }
        assertNotNull(manager.activeNotifications.first { it.id == 1002 }.notification.contentIntent)
        awaitCondition { manager.activeNotifications.none { it.id == 1001 } }
        manager.cancel(1002)
    }

    @Test fun cancelStopsWorkWithoutCompletionNotification() {
        val entered = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancelAll()
        rule.runOnUiThread {
            CardGenerationService.start(context) {
                entered.complete(Unit)
                try { CompletableDeferred<Unit>().await() }
                finally { cancelled.complete(Unit) }
                error("Cancelled task should never complete")
            }
        }
        awaitCondition { entered.isCompleted }
        rule.runOnUiThread { CardGenerationService.cancel(context) }
        awaitCondition { cancelled.isCompleted }
        awaitCondition { !CardGenerationService.state.value.running && manager.activeNotifications.none { it.id == 1001 } }
        assertTrue(manager.activeNotifications.none { it.id == 1002 })
    }

    @Test fun queuedRequestsRunInOrderAndContinueAfterFailure() {
        val release = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val draft = CardDraft("tercero", "El tercero", "third", "The third", "", "", "", "third", "tercero")
        rule.runOnUiThread {
            CardGenerationService.start(context, "first") {
                calls += "first"
                entered.complete(Unit)
                release.await()
                error("Test failure")
            }
            CardGenerationService.start(context, "second") {
                calls += "second"
                GenerationResult(draft, LookupResult("second", emptyList(), dictionaryName = "Test"), null, null)
            }
            CardGenerationService.start(context, "third") {
                calls += "third"
                GenerationResult(draft, LookupResult("third", emptyList(), dictionaryName = "Test"), null, null)
            }
        }
        awaitCondition { entered.isCompleted }
        rule.runOnUiThread {
            assertEquals(listOf("first"), calls)
            assertEquals(listOf("second", "third"), CardGenerationService.state.value.queued)
        }
        rule.activityRule.scenario.recreate()
        release.complete(Unit)
        awaitCondition { !CardGenerationService.state.value.running }
        rule.runOnUiThread { assertEquals(listOf("first", "second", "third"), calls) }
    }

    @Test fun cancelDiscardsWaitingRequests() {
        val entered = CompletableDeferred<Unit>()
        var waitingTaskRan = false
        rule.runOnUiThread {
            CardGenerationService.start(context, "active") {
                entered.complete(Unit)
                CompletableDeferred<GenerationResult>().await()
            }
            CardGenerationService.start(context, "waiting") {
                waitingTaskRan = true
                error("Waiting request should have been discarded")
            }
        }
        awaitCondition { entered.isCompleted }
        rule.runOnUiThread { CardGenerationService.cancel(context) }
        awaitCondition { !CardGenerationService.state.value.running }
        rule.runOnUiThread {
            assertFalse(waitingTaskRan)
            assertTrue(CardGenerationService.state.value.queued.isEmpty())
        }
    }

    @Test fun cannotSendPaidRequestWhenActiveCheckpointCannotBeStored() {
        val prefsName = "durable-write-failure-${java.util.UUID.randomUUID()}"
        val backing = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        var allowWrites = true
        val prefs = object : android.content.SharedPreferences by backing {
            override fun edit(): android.content.SharedPreferences.Editor {
                val editor = backing.edit()
                return object : android.content.SharedPreferences.Editor by editor {
                    override fun putString(key: String?, value: String?): android.content.SharedPreferences.Editor {
                        editor.putString(key, value)
                        return this
                    }
                    override fun commit(): Boolean = allowWrites && editor.commit()
                }
            }
        }
        val store = com.tim.d2a.data.GenerationQueueStore(prefs)
        val request = com.tim.d2a.data.SavedGenerationRequest("prueba", "Context", com.tim.d2a.data.LookupDirection.SPANISH_TO_ENGLISH,
            "test-model", "English", "", false)
        var apiCalled = false
        try {
            kotlinx.coroutines.runBlocking { store.add(request) }
            allowWrites = false
            rule.runOnUiThread {
                CardGenerationService.startSaved(context, request, store) {
                    apiCalled = true
                    error("Request must not be sent without a durable checkpoint")
                }
            }
            awaitCondition { !CardGenerationService.state.value.running }
            assertFalse(apiCalled)
            assertTrue(CardGenerationService.state.value.error.orEmpty().contains("save the generation queue"))
            kotlinx.coroutines.runBlocking {
                // A failed Android commit may still update its memory cache. Neither
                // this store nor a recreated Activity can trust it as a disk receipt.
                assertTrue(runCatching { store.read() }.isFailure)
                assertTrue(runCatching { com.tim.d2a.data.GenerationQueueStore(prefs).activate(request.id) }.isFailure)
            }
        } finally { allowWrites = true; context.deleteSharedPreferences(prefsName) }
    }

    @Test fun durableCancelRemovesWaitingRequestsAndPreservesSavedText() {
        val prefsName = "durable-cancel-${java.util.UUID.randomUUID()}"
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val store = com.tim.d2a.data.GenerationQueueStore(prefs)
        val first = com.tim.d2a.data.SavedGenerationRequest("primero", "Context", com.tim.d2a.data.LookupDirection.SPANISH_TO_ENGLISH,
            "test-model", "English", "", false)
        val second = first.copy(id = java.util.UUID.randomUUID().toString(), query = "segundo")
        val text = CardDraft("primero", "El primero", "first", "The first", "", "", "", "first", "primero", noteKey = first.draftKey)
        val textSaved = CompletableDeferred<Unit>()
        var waitingRan = false
        try {
            kotlinx.coroutines.runBlocking { store.add(first); store.add(second) }
            rule.runOnUiThread {
                CardGenerationService.startSaved(context, first, store) {
                    store.checkpoint(first.id, text)
                    textSaved.complete(Unit)
                    CompletableDeferred<GenerationResult>().await()
                }
                CardGenerationService.startSaved(context, second, store) {
                    waitingRan = true
                    error("Cancelled waiting request ran")
                }
            }
            awaitCondition { textSaved.isCompleted }
            rule.runOnUiThread { CardGenerationService.cancel(context) }
            awaitCondition { !CardGenerationService.state.value.running }
            kotlinx.coroutines.runBlocking { assertTrue(store.read().isEmpty()) }
            assertFalse(waitingRan)
            assertEquals(text, com.tim.d2a.data.DraftStorage.decode(prefs.getString("draft", "[]")!!).single())
        } finally { context.deleteSharedPreferences(prefsName) }
    }

    @Test fun stoppingServicePreservesWaitingRequestsAndMarksActiveUncertain() {
        val prefsName = "durable-stop-${java.util.UUID.randomUUID()}"
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val store = com.tim.d2a.data.GenerationQueueStore(prefs)
        val first = com.tim.d2a.data.SavedGenerationRequest("primero", "Context", com.tim.d2a.data.LookupDirection.SPANISH_TO_ENGLISH,
            "test-model", "English", "", false)
        val second = first.copy(id = java.util.UUID.randomUUID().toString(), query = "segundo")
        val entered = CompletableDeferred<Unit>()
        try {
            kotlinx.coroutines.runBlocking { store.add(first); store.add(second) }
            rule.runOnUiThread {
                CardGenerationService.startSaved(context, first, store) {
                    entered.complete(Unit)
                    CompletableDeferred<GenerationResult>().await()
                }
                CardGenerationService.startSaved(context, second, store) { error("Waiting request should not run") }
            }
            awaitCondition { entered.isCompleted }
            rule.runOnUiThread { context.stopService(android.content.Intent(context, CardGenerationService::class.java)) }
            awaitCondition { !CardGenerationService.state.value.running }
            kotlinx.coroutines.runBlocking {
                assertEquals(listOf(com.tim.d2a.data.GenerationStage.INTERRUPTED, com.tim.d2a.data.GenerationStage.WAITING),
                    store.recover().map { it.stage })
            }
        } finally { context.deleteSharedPreferences(prefsName) }
    }

    @Test fun sequentialGenerationsReplaceDraftOnReviewIntent() {
        val draftA = CardDraft("primero", "El [[primero]]", "first", "The first", "", "", "", "[[first]]", "primero")
        val draftB = CardDraft("segundo", "El [[segundo]]", "second", "The second", "", "", "", "[[second]]", "segundo")

        awaitCondition { rule.onAllNodesWithTag("lookup-screen-list").fetchSemanticsNodes().isNotEmpty() }
        rule.runOnUiThread {
            CardGenerationService.start(context) {
                GenerationResult(draftA, LookupResult("primero", emptyList(), dictionaryName = "Test"), null, null)
            }
        }
        awaitCondition {
            !CardGenerationService.state.value.running &&
                CardGenerationService.state.value.result == null &&
                rule.onAllNodesWithTag("card-editor-screen-list").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("card-editor-screen-list").performScrollToNode(hasTestTag("spanish-word-field"))
        rule.onNodeWithTag("spanish-word-field").assertTextContains("primero")

        // Simulate generation B completing while the UI has not yet processed generation state before REVIEW intent arrives.
        rule.runOnUiThread {
            CardGenerationService.start(context) {
                GenerationResult(draftB, LookupResult("segundo", emptyList(), dictionaryName = "Test"), null, draftA)
            }
            instrumentation.callActivityOnNewIntent(
                rule.activity,
                android.content.Intent(context, MainActivity::class.java).setAction(CardGenerationService.REVIEW),
            )
        }
        awaitCondition { !CardGenerationService.state.value.running && CardGenerationService.state.value.result == null }
        rule.runOnUiThread {
            instrumentation.callActivityOnNewIntent(
                rule.activity,
                android.content.Intent(context, MainActivity::class.java).setAction(CardGenerationService.REVIEW),
            )
        }
        awaitCondition { rule.onAllNodesWithTag("card-editor-screen-list").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("card-editor-screen-list").performScrollToNode(hasTestTag("spanish-word-field"))
        rule.onNodeWithTag("spanish-word-field").assertTextContains("segundo")
    }
}
