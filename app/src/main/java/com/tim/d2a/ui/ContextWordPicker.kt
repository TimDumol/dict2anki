package com.tim.d2a.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal data class ContextWordToken(
    val index: Int,
    val text: String,
    val start: Int,
    val end: Int,
)

internal object ContextWordSelection {
    const val MAX_TAPPABLE_WORDS = 120

    private fun isWordChar(codePoint: Int): Boolean =
        Character.isLetterOrDigit(codePoint) ||
            Character.getType(codePoint) in listOf(
                Character.NON_SPACING_MARK.toInt(),
                Character.COMBINING_SPACING_MARK.toInt(),
                Character.ENCLOSING_MARK.toInt(),
            )

    private fun isInternalConnector(codePoint: Int): Boolean =
        codePoint == '-'.code || codePoint == '\''.code || codePoint == '\u2019'.code

    fun tokenize(text: String): List<ContextWordToken> {
        val tokens = mutableListOf<ContextWordToken>()
        var i = 0
        val length = text.length
        while (i < length) {
            val cp = Character.codePointAt(text, i)
            if (!isWordChar(cp)) {
                i += Character.charCount(cp)
                continue
            }
            val start = i
            i += Character.charCount(cp)
            while (i < length) {
                val nextCp = Character.codePointAt(text, i)
                if (isWordChar(nextCp)) {
                    i += Character.charCount(nextCp)
                } else if (isInternalConnector(nextCp)) {
                    val afterConnector = i + Character.charCount(nextCp)
                    if (afterConnector < length && isWordChar(Character.codePointAt(text, afterConnector))) {
                        i = afterConnector + Character.charCount(Character.codePointAt(text, afterConnector))
                    } else {
                        break
                    }
                } else {
                    break
                }
            }
            tokens.add(ContextWordToken(tokens.size, text.substring(start, i), start, i))
        }
        return tokens
    }

    fun toggleWord(currentRange: IntRange?, tappedIndex: Int, tokenCount: Int): IntRange? {
        if (tappedIndex !in 0 until tokenCount) return currentRange
        if (currentRange == null) return tappedIndex..tappedIndex
        if (currentRange.first == tappedIndex && currentRange.last == tappedIndex) return null
        return when (tappedIndex) {
            currentRange.first - 1 -> tappedIndex..currentRange.last
            currentRange.last + 1 -> currentRange.first..tappedIndex
            currentRange.first -> (currentRange.first + 1)..currentRange.last
            currentRange.last -> currentRange.first..(currentRange.last - 1)
            else -> tappedIndex..tappedIndex
        }
    }

    fun extractPhrase(text: String, tokens: List<ContextWordToken>, range: IntRange?): String {
        if (range == null || range.first !in tokens.indices || range.last !in tokens.indices || range.first > range.last) {
            return ""
        }
        return text.substring(tokens[range.first].start, tokens[range.last].end).trim()
    }

    fun findMatchingRange(text: String, tokens: List<ContextWordToken>, query: String): IntRange? {
        val target = query.trim()
        if (target.isEmpty() || tokens.isEmpty()) return null
        for (startIndex in tokens.indices) {
            val charStart = tokens[startIndex].start
            for (endIndex in startIndex until tokens.size) {
                val charEnd = tokens[endIndex].end
                val candidateLen = charEnd - charStart
                if (candidateLen == target.length && text.substring(charStart, charEnd).equals(target, ignoreCase = true)) {
                    return startIndex..endIndex
                }
                if (candidateLen > target.length) break
            }
        }
        return null
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ContextWordPicker(
    contextText: String,
    selectedQuery: String,
    onSelectPhrase: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = remember(contextText) { ContextWordSelection.tokenize(contextText) }
    if (tokens.isEmpty()) return
    var rangeStart by rememberSaveable(contextText) { mutableStateOf(-1) }
    var rangeEnd by rememberSaveable(contextText) { mutableStateOf(-1) }
    val storedRange = if (rangeStart in tokens.indices && rangeEnd in tokens.indices && rangeStart <= rangeEnd) {
        rangeStart..rangeEnd
    } else {
        null
    }
    val activeRange = when {
        storedRange != null &&
            ContextWordSelection.extractPhrase(contextText, tokens, storedRange)
                .equals(selectedQuery.trim(), ignoreCase = true) -> storedRange
        selectedQuery.isNotBlank() -> ContextWordSelection.findMatchingRange(contextText, tokens, selectedQuery)
        else -> null
    }
    val visibleTokens = remember(tokens) { tokens.take(ContextWordSelection.MAX_TAPPABLE_WORDS) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("context-word-picker"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Tap words to choose phrase",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (activeRange != null) {
                    TextButton(
                        onClick = {
                            rangeStart = -1
                            rangeEnd = -1
                            onSelectPhrase("")
                        },
                    ) {
                        Text("Clear")
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                visibleTokens.forEach { token ->
                    val isSelected = activeRange != null && token.index in activeRange
                    Surface(
                        onClick = {
                            val next = ContextWordSelection.toggleWord(activeRange, token.index, tokens.size)
                            rangeStart = next?.first ?: -1
                            rangeEnd = next?.last ?: -1
                            onSelectPhrase(ContextWordSelection.extractPhrase(contextText, tokens, next))
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .testTag("context-word-${token.index}")
                            .semantics { selected = isSelected },
                    ) {
                        Text(
                            text = token.text,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            if (tokens.size > ContextWordSelection.MAX_TAPPABLE_WORDS) {
                Text(
                    "Showing first ${ContextWordSelection.MAX_TAPPABLE_WORDS} words. Select text below for later words.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
