package com.tim.d2a.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextWordPickerTest {
    @Test fun tokenizePreservesAccentsAndOffsetsWhileStrippingOuterPunctuation() {
        val text = "¡Qué día tan increíble, ¿no?!"
        val tokens = ContextWordSelection.tokenize(text)
        assertEquals(listOf("Qué", "día", "tan", "increíble", "no"), tokens.map { it.text })
        tokens.forEachIndexed { index, token ->
            assertEquals(index, token.index)
            assertEquals(token.text, text.substring(token.start, token.end))
        }
    }

    @Test fun tokenizeKeepsInternalHyphensAndApostrophesOnly() {
        val text = "bien-estar, don't, l’eau, 'quoted', foo-\nbar"
        val tokens = ContextWordSelection.tokenize(text)
        assertEquals(listOf("bien-estar", "don't", "l’eau", "quoted", "foo", "bar"), tokens.map { it.text })
    }

    @Test fun tokenizeHandlesBlankAndPunctuationOnlyInput() {
        assertTrue(ContextWordSelection.tokenize("").isEmpty())
        assertTrue(ContextWordSelection.tokenize("   \n\t  ").isEmpty())
        assertTrue(ContextWordSelection.tokenize("¡...?!").isEmpty())
    }

    @Test fun toggleWordSelectsExtendsTrimsSwitchesAndDeselects() {
        assertEquals(2..2, ContextWordSelection.toggleWord(null, 2, 5))
        assertNull(ContextWordSelection.toggleWord(2..2, 2, 5))
        assertEquals(2..3, ContextWordSelection.toggleWord(2..2, 3, 5))
        assertEquals(1..3, ContextWordSelection.toggleWord(2..3, 1, 5))
        assertEquals(2..3, ContextWordSelection.toggleWord(1..3, 1, 5))
        assertEquals(2..2, ContextWordSelection.toggleWord(2..3, 3, 5))
        // Interior of 3+ word range selects just that word.
        assertEquals(2..2, ContextWordSelection.toggleWord(1..3, 2, 5))
        // Non-adjacent switches to the tapped word.
        assertEquals(4..4, ContextWordSelection.toggleWord(0..1, 4, 5))
        // Out of bounds leaves current range unchanged.
        assertEquals(1..2, ContextWordSelection.toggleWord(1..2, -1, 5))
        assertEquals(1..2, ContextWordSelection.toggleWord(1..2, 5, 5))
    }

    @Test fun extractPhraseReturnsOriginalSliceIncludingInternalPunctuation() {
        val text = "¡Hola, mundo feliz!"
        val tokens = ContextWordSelection.tokenize(text)
        assertEquals("Hola", ContextWordSelection.extractPhrase(text, tokens, 0..0))
        assertEquals("Hola, mundo", ContextWordSelection.extractPhrase(text, tokens, 0..1))
        assertEquals("", ContextWordSelection.extractPhrase(text, tokens, null))
        assertEquals("", ContextWordSelection.extractPhrase(text, tokens, 2..1))
        assertEquals("", ContextWordSelection.extractPhrase(text, tokens, 0..5))
    }

    @Test fun findMatchingRangeMatchesExactTokenBoundariesCaseInsensitively() {
        val text = "Hoy me apetece salir contigo"
        val tokens = ContextWordSelection.tokenize(text)
        assertEquals(0..0, ContextWordSelection.findMatchingRange(text, tokens, "hoy"))
        assertEquals(1..2, ContextWordSelection.findMatchingRange(text, tokens, "  ME apetece "))
        assertNull(ContextWordSelection.findMatchingRange(text, tokens, "apete"))
        assertNull(ContextWordSelection.findMatchingRange(text, tokens, "missing"))
        assertNull(ContextWordSelection.findMatchingRange(text, tokens, "   "))
    }
}
