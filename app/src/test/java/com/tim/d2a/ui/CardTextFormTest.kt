package com.tim.d2a.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.text.TextRange
import com.tim.d2a.data.CardDraft
import com.tim.d2a.data.StudyContext
import org.junit.Assert.*
import org.junit.Test

class CardTextFormTest {
    private val card = CardDraft(
        word = "tarde", context = "Llegué [[tarde]].", meaning = "late",
        translation = "I arrived late.", explanation = "An adverb.", definitions = "late",
        tags = "Spanish", productionPrompt = "I arrived [[late]].", productionAnswer = "tarde",
        recognitionAlternatives = listOf(StudyContext("Es [[tarde]].", "It is late.")),
    )

    @Test fun stringViewUsesTheEditorStateAndOnlyExplicitTextChangesMoveTheCursor() {
        val input = androidx.compose.foundation.text.input.TextFieldState("una frase")
        var text by input
        input.edit { selection = TextRange(4) }
        text = "una frase"
        assertEquals(TextRange(4), input.selection)
        text = "otra frase"
        assertEquals("otra frase", input.text.toString())
        assertEquals(TextRange(10), input.selection)
        input.setTextAndPlaceCursorAtEnd("latest input")
        assertEquals("latest input", text)
    }

    @Test fun rapidEditsToSeveralFieldsAreCombinedWithTheLatestMetadata() {
        val form = CardTextForm(card)
        form.word.setTextAndPlaceCursorAtEnd("temprano")
        form.meaning.setTextAndPlaceCursorAtEnd("early")
        form.context.setTextAndPlaceCursorAtEnd("Llegué [[temprano]].")
        form.recognitionAlternatives[0].sentence.setTextAndPlaceCursorAtEnd("Es [[temprano]].")
        val updated = form.applyTo(card.copy(imageFilename = "new.png", includeProduction = true, noteKey = "latest"))
        assertEquals("temprano", updated.word)
        assertEquals("temprano", updated.productionAnswer)
        assertEquals("early", updated.meaning)
        assertEquals("Llegué [[temprano]].", updated.context)
        assertEquals("Es [[temprano]].", updated.recognitionAlternatives[0].sentence)
        assertEquals("It is late.", updated.recognitionAlternatives[0].translation)
        assertEquals("new.png", updated.imageFilename)
        assertTrue(updated.includeProduction)
        assertEquals("latest", updated.noteKey)
    }

    @Test fun readingOrPublishingDraftSnapshotsDoesNotResetTheEditingCursor() {
        val form = CardTextForm(card)
        form.context.edit { selection = TextRange(7) }
        "muy ".forEach { character ->
            form.context.edit {
                val cursor = selection.start
                replace(cursor, cursor, character.toString())
                selection = TextRange(cursor + 1)
            }
            // Old or new business snapshots must never be copied into editor state.
            form.applyTo(card)
        }
        assertEquals("Llegué muy [[tarde]].", form.context.text.toString())
        assertEquals(TextRange(11), form.context.selection)
        val snapshot = form.applyTo(card)
        assertEquals(snapshot, form.applyTo(snapshot))
    }
}
