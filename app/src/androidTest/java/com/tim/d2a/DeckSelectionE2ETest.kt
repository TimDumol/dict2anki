package com.tim.d2a

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tim.d2a.data.*
import com.tim.d2a.ui.DictAnkiApp
import com.tim.d2a.ui.theme.DictAnkiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeckSelectionE2ETest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()
    private val anki = FakeAnki()

    @Test fun selectedDeckIsUsedAndRestoredAfterAppRemount() {
        val prefs = composeRule.activity.getSharedPreferences("deck-selection-test", Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean("notification_permission_requested", true).commit()
        val mount = mutableStateOf(0)
        composeRule.activity.runOnUiThread {
            composeRule.activity.setContent {
                key(mount.value) {
                    DictAnkiTheme {
                        DictAnkiApp(openRouterService = TestOpenRouterService(),
                            preferencesOverride = prefs, ankiOperationsOverride = anki)
                    }
                }
            }
        }
        connectTestAi(composeRule, returnToLookup = false)
        composeRule.onNodeWithTag("settings-screen-list").performScrollToNode(hasTestTag("deck-picker-button"))
        selectSpanishDeck()
        composeRule.waitUntil(5_000) { prefs.getString("anki_deck_id", null) == "202" }
        assertEquals("202", prefs.getString("anki_deck_id", null))
        composeRule.onNodeWithContentDescription("Back").performClick()
        generateDraft()
        composeRule.onNodeWithTag("deck-picker-button").assertTextContains("Languages::Spanish")
        composeRule.onNodeWithTag("add-to-anki").performClick()
        composeRule.waitUntil(5_000) { anki.destination != null }
        assertEquals(202L, anki.destination?.deck?.id)

        composeRule.runOnIdle { mount.value += 1 }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("lookup-screen-list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.onNodeWithTag("settings-screen-list").performScrollToNode(hasTestTag("deck-picker-button"))
        composeRule.onNodeWithTag("deck-picker-button").assertTextContains("Languages::Spanish")
        prefs.edit().clear().commit()
    }

    @Test fun deletedDeckRequiresAnotherSelectionAndNeverFallsBackToFirstDeck() {
        showApp()
        generateDraft()
        composeRule.onNodeWithTag("add-to-anki").assertIsNotEnabled()
        selectSpanishDeck()
        composeRule.onNodeWithTag("add-to-anki").assertIsEnabled()
        anki.availableDecks = listOf(AnkiDeck(101, "Default"))
        // Deck deletion after review must be caught before creating a note or model.
        composeRule.onNodeWithTag("add-to-anki").performClick()
        composeRule.onNodeWithText("The selected deck is no longer available. Refresh and choose a deck.").assertIsDisplayed()
        assertNull(anki.destination)
        assertEquals(0, anki.modelCalls)
        composeRule.onNodeWithTag("refresh-decks").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Your saved deck is no longer available. Choose a destination.")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("add-to-anki").assertIsNotEnabled()
        composeRule.onNodeWithTag("deck-picker-button").performClick()
        composeRule.onNodeWithTag("deck-option:101").performClick()
        composeRule.onNodeWithTag("add-to-anki").performClick()
        composeRule.waitUntil(5_000) { anki.destination != null }
        assertEquals(101L, anki.destination?.deck?.id)
    }

    @Test fun deckLoadFailureCanBeRetried() {
        anki.loadError = "Anki collection is unavailable."
        showApp()
        generateDraft()
        composeRule.onNodeWithText("Anki collection is unavailable.").assertExists()
        composeRule.onNodeWithTag("deck-picker-button").assertIsNotEnabled()
        composeRule.onNodeWithTag("add-to-anki").assertIsNotEnabled()
        anki.loadError = null
        composeRule.onNodeWithTag("refresh-decks").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Loading AnkiDroid decks…").fetchSemanticsNodes().isEmpty()
        }
        selectSpanishDeck()
        composeRule.onNodeWithTag("add-to-anki").assertIsEnabled()
    }

    @Test fun productionToggleStaysVisibleAndSystemBackReturnsToLookup() {
        showApp()
        generateDraft()
        composeRule.onNodeWithTag("include-production-switch").assertIsDisplayed().assertIsOn()
        composeRule.onNodeWithTag("card-editor-screen-list")
            .performScrollToNode(hasTestTag("dictionary-notes-field"))
        composeRule.onNodeWithTag("include-production-switch").assertIsDisplayed().performClick().assertIsOff()
        composeRule.onNodeWithTag("add-to-anki").assertIsDisplayed()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithTag("lookup-screen-list").assertIsDisplayed()
        composeRule.onNodeWithText("Word or phrase").assertTextContains("", substring = false)
        composeRule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("resume-draft"))
        composeRule.onNodeWithTag("resume-draft").performClick()
        composeRule.onNodeWithTag("include-production-switch").assertIsOff()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.onNodeWithTag("settings-screen-list").assertIsDisplayed()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithTag("lookup-screen-list").assertIsDisplayed()
    }

    @Test fun savingFromReviewReturnsToLookupAndMarksWordAdded() {
        showApp()
        generateDraft()
        selectSpanishDeck()
        composeRule.onNodeWithTag("add-to-anki").performClick()
        composeRule.waitUntil(5_000) { anki.noteCalls == 1 }
        composeRule.onNodeWithTag("lookup-screen-list").assertIsDisplayed()
        composeRule.onNodeWithTag("reading-result").assertDoesNotExist()
        composeRule.onNodeWithTag("resume-draft").assertDoesNotExist()
        composeRule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("show-added-words"))
        composeRule.onNodeWithTag("show-added-words").performClick()
        composeRule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("word-item:serendipia:Added to Anki"))
        composeRule.onNodeWithTag("word-item:serendipia:Added to Anki").performClick()
        composeRule.onNodeWithText("Add to Anki", substring = false).assertDoesNotExist()
        assertEquals(1, anki.noteCalls)
    }

    @Test fun addingFromMainScreenClearsTheFinishedWord() {
        showApp()
        generateDraft()
        selectSpanishDeck()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("word-item:serendipia:Ready to add"))
        composeRule.onNodeWithTag("word-item:serendipia:Ready to add").performClick()
        composeRule.onNodeWithText("Add to Anki", substring = false).performClick()
        composeRule.waitUntil(5_000) { anki.noteCalls == 1 }
        composeRule.onNodeWithTag("reading-result").assertDoesNotExist()
        composeRule.onNodeWithTag("resume-draft").assertDoesNotExist()
    }

    @Test fun savingOneDraftOpensTheNextWithoutReturningToLookup() {
        val prefs = composeRule.activity.getSharedPreferences("draft-review-test", Context.MODE_PRIVATE)
        val first = CardDraft("casa", "[[casa]]", "house", "house", "", "", "", "house", "casa", noteKey = "first")
        val second = CardDraft("libro", "[[libro]]", "book", "book", "", "", "", "book", "libro", noteKey = "second")
        prefs.edit().clear()
            .putString("draft_archive", DraftStorage.encode(listOf(first)))
            .putString("draft", DraftStorage.encode(listOf(second)))
            .putString("anki_deck_id", "202")
            .commit()
        try {
            composeRule.runOnUiThread {
                composeRule.activity.setContent {
                    DictAnkiTheme { DictAnkiApp(preferencesOverride = prefs, ankiOperationsOverride = anki) }
                }
            }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("lookup-screen-list").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("resume-draft"))
            composeRule.onNodeWithTag("resume-draft").performClick()
            composeRule.waitUntil(5_000) {
                runCatching { composeRule.onNodeWithTag("add-to-anki").assertIsEnabled() }.isSuccess
            }
            composeRule.onNodeWithTag("add-to-anki").performClick()
            composeRule.onNodeWithText("Added casa to Languages::Spanish").assertIsDisplayed()
            composeRule.onNodeWithTag("card-editor-screen-list").performScrollToNode(hasTestTag("spanish-word-field"))
            composeRule.onNodeWithTag("spanish-word-field").assertTextContains("libro")
            composeRule.onNodeWithTag("add-to-anki").assertIsEnabled().performClick()
            composeRule.onNodeWithTag("lookup-screen-list").assertIsDisplayed()
            composeRule.onNodeWithTag("reading-result").assertDoesNotExist()
            assertEquals(listOf("first", "second"), anki.noteKeys)
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test fun failedSaveShowsFeedbackAndAllowsRetry() {
        showApp()
        generateDraft()
        selectSpanishDeck()
        anki.writeError = "Could not write to AnkiDroid."
        composeRule.onNodeWithTag("card-editor-screen-list")
            .performScrollToNode(hasTestTag("dictionary-notes-field"))
        composeRule.onNodeWithTag("add-to-anki").performClick()
        composeRule.onNodeWithText("Could not write to AnkiDroid.").assertIsDisplayed()
        composeRule.onNodeWithTag("add-to-anki").assertIsEnabled()
        anki.writeError = null
        composeRule.onNodeWithTag("add-to-anki").performClick()
        composeRule.waitUntil(5_000) { anki.noteCalls == 1 }
        composeRule.onNodeWithTag("lookup-screen-list").assertIsDisplayed()
        composeRule.onNodeWithTag("reading-result").assertDoesNotExist()
    }

    private fun showApp() {
        val prefs = composeRule.activity.getSharedPreferences("deck-selection-transient-test", Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean("notification_permission_requested", true).commit()
        composeRule.activity.runOnUiThread {
            composeRule.activity.setContent {
                DictAnkiTheme {
                    DictAnkiApp(openRouterService = TestOpenRouterService(), persistSettings = false,
                        preferencesOverride = prefs, ankiOperationsOverride = anki)
                }
            }
        }
        connectTestAi(composeRule)
    }

    private fun generateDraft() {
        composeRule.onNodeWithText("Word or phrase").performTextReplacement("serendipity")
        composeRule.waitUntil(5_000) {
            runCatching { composeRule.onNodeWithTag("generate-card").assertIsEnabled() }.isSuccess
        }
        composeRule.onNodeWithTag("generate-card").performClick()
        reviewGeneratedDraft(composeRule)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("card-editor-screen-list").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithText("Loading AnkiDroid decks…").fetchSemanticsNodes().isEmpty()
        }
    }

    private fun selectSpanishDeck() {
        composeRule.onNodeWithTag("deck-picker-button").performClick()
        composeRule.onNodeWithTag("deck-search-field").performTextInput("spanish")
        composeRule.onNodeWithTag("deck-option:101").assertDoesNotExist()
        composeRule.onNodeWithTag("deck-option:202").performClick()
    }

    private class FakeAnki : AnkiDroidOperations {
        @Volatile var availableDecks = listOf(AnkiDeck(101, "Default"), AnkiDeck(202, "Languages::Spanish"))
        @Volatile var loadError: String? = null
        @Volatile var destination: AnkiDestination? = null
        @Volatile var modelCalls = 0
        @Volatile var noteCalls = 0
        @Volatile var writeError: String? = null
        val noteKeys = mutableListOf<String>()
        override fun isInstalled() = true
        override fun hasPermission() = true
        override suspend fun listDecks(): List<AnkiDeck> {
            loadError?.let { error(it) }
            return availableDecks
        }
        override suspend fun ensureStudyModel(): Long { modelCalls += 1; return 42 }
        override suspend fun addNote(destination: AnkiDestination, draft: CardDraft): Long {
            writeError?.let { error(it) }
            noteKeys += draft.noteKey
            noteCalls += 1
            this.destination = destination
            return 9001
        }
    }
}
