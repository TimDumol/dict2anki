package com.tim.d2a.ui

import androidx.compose.foundation.text.input.TextFieldState
import com.tim.d2a.data.CardDraft
import com.tim.d2a.data.StudyContext

/** Owns all card inputs together, including fields currently outside the lazy viewport. */
internal class CardTextForm(private val initial: CardDraft) {
    val word = TextFieldState(initial.word)
    val meaning = TextFieldState(initial.meaning)
    val translation = TextFieldState(initial.translation)
    val context = TextFieldState(initial.context)
    val explanation = TextFieldState(initial.explanation)
    val definitions = TextFieldState(initial.definitions)
    val productionContext = TextFieldState(initial.productionContext)
    val productionTranslation = TextFieldState(initial.productionTranslation)
    val productionPrompt = TextFieldState(initial.productionPrompt)
    val tags = TextFieldState(initial.tags)
    val recognitionAlternatives = initial.recognitionAlternatives.map(::ContextInputs)
    val productionAlternatives = initial.productionAlternatives.map(::ContextInputs)

    private fun inputs(): List<TextFieldState> = listOf(
        word, meaning, translation, context, explanation, definitions,
        productionContext, productionTranslation, productionPrompt, tags,
    ) + (recognitionAlternatives + productionAlternatives).flatMap { listOf(it.sentence, it.translation) }

    companion object {
        fun saver(current: CardDraft, processId: String) = androidx.compose.runtime.saveable.listSaver<CardTextForm, Any>(
            save = { form ->
                listOf(processId, com.tim.d2a.data.DraftStorage.encode(listOf(form.applyTo(form.initial)))) +
                    form.inputs().flatMap { listOf(it.selection.start, it.selection.end) }
            },
            restore = { saved ->
                // Match the app's recovery policy: after process death the durable
                // draft may be newer than Android's saved Activity snapshot.
                if (saved[0] != processId) CardTextForm(current)
                else CardTextForm(com.tim.d2a.data.DraftStorage.decode(saved[1] as String).first()).also { form ->
                    form.inputs().forEachIndexed { index, state ->
                        state.edit { selection = androidx.compose.ui.text.TextRange(saved[2 + index * 2] as Int, saved[3 + index * 2] as Int) }
                    }
                }
            },
        )
    }

    fun applyTo(card: CardDraft): CardDraft = card.copy(
        word = word.text.toString(),
        productionAnswer = if (word.text.toString() != card.word) word.text.toString() else card.productionAnswer,
        meaning = meaning.text.toString(), translation = translation.text.toString(),
        context = context.text.toString(), explanation = explanation.text.toString(),
        definitions = definitions.text.toString(), productionContext = productionContext.text.toString(),
        productionTranslation = productionTranslation.text.toString(), productionPrompt = productionPrompt.text.toString(),
        tags = tags.text.toString(),
        recognitionAlternatives = recognitionAlternatives.map { it.value() },
        productionAlternatives = productionAlternatives.map { it.value() },
    )
}

internal class ContextInputs(context: StudyContext) {
    val sentence = TextFieldState(context.sentence)
    val translation = TextFieldState(context.translation)
    private val initial = context
    fun value() = initial.copy(sentence = sentence.text.toString(), translation = translation.text.toString())
}
