package com.tim.d2a

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.tim.d2a.data.*

internal fun connectTestAi(rule: ComposeContentTestRule, returnToLookup: Boolean = true) {
    rule.waitUntil(5_000) { rule.onAllNodesWithTag("lookup-screen-list").fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithContentDescription("Settings").performClick()
    rule.waitUntil(5_000) {
        rule.onAllNodesWithTag("settings-screen-list").fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("settings-screen-list").performScrollToNode(hasTestTag("openrouter-api-key"))
    rule.onNodeWithTag("lookup-screen-list").assertDoesNotExist()
    rule.onNodeWithTag("openrouter-api-key").performScrollTo().performTextInput("test-key")
    rule.onNodeWithTag("openrouter-api-key").performImeAction()
    rule.onNodeWithText("Validate key").performScrollTo().performClick()
    rule.waitUntil(5_000) {
        rule.onAllNodesWithText("OpenRouter API key is valid.").fetchSemanticsNodes().isNotEmpty()
    }
    if (returnToLookup) rule.onNodeWithContentDescription("Back").performClick()
}

internal class TestOpenRouterService : OpenRouterService {
    override suspend fun validateApiKey(apiKey: String) = Unit
    override suspend fun listJsonCapableModels(apiKey: String) = emptyList<OpenRouterModel>()
    override suspend fun generateCard(
        apiKey: String, model: String, targetLanguage: String, query: String, context: String,
        dictionaryEntry: DictionaryEntry?, additionalDictionaryEntries: List<DictionaryEntry>,
        lookupDirection: LookupDirection,
    ) = AiCardContent(
        spanishWord = "serendipia", spanishContext = "Encontré [[serendipia]] en este viaje.", meaning = dictionaryEntry?.definition ?: "fortunate discovery",
        translation = "", explanation = "", tags = emptyList(),
        dictionaryNotes = (listOfNotNull(dictionaryEntry) + additionalDictionaryEntries)
            .joinToString("\n") { "${it.source}: ${it.definition}" },
        productionPrompt = "It was pure [[serendipity]].", productionAnswer = "serendipia", productionContext = "La [[serendipia]] cambió mis planes.",
    )
}

internal fun reviewGeneratedDraft(rule: ComposeContentTestRule) {
    rule.waitUntil(10_000) {
        !CardGenerationService.state.value.running && CardGenerationService.state.value.submitting == 0 && CardGenerationService.state.value.result == null
    }
    rule.waitForIdle()
    if (rule.onAllNodesWithTag("card-editor-screen-list").fetchSemanticsNodes().isNotEmpty()) return
    if (rule.onAllNodesWithText("More examples · Edit card").fetchSemanticsNodes().isNotEmpty()) {
        rule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasText("More examples · Edit card"))
        rule.onNodeWithText("More examples · Edit card").performClick()
        return
    }
    try {
        rule.onNodeWithTag("lookup-screen-list").performScrollToNode(hasTestTag("resume-draft"))
    } catch (error: AssertionError) {
        rule.onRoot().printToLog("DraftRecoveryTest")
        throw error
    }
    rule.onNodeWithTag("resume-draft").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
}
