package com.tim.d2a.data

import android.content.Context
import com.tim.d2a.GenerationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class CardGenerationRunner(
    private val context: Context,
    private val dictionary: MdxDictionary,
    private val router: OpenRouterService,
    private val images: FlashcardImageService,
) {
    suspend fun generate(
        request: SavedGenerationRequest,
        apiKey: String,
        previousDraft: CardDraft?,
        beforeGenerate: suspend () -> Unit = {},
        prepareImage: suspend (String) -> Unit = {},
        savedText: CardDraft? = null,
        recordFailure: suspend (Int) -> Unit = {},
        checkpoint: suspend (GenerationResult) -> Unit,
    ): GenerationResult {
        val entry = request.entry?.takeUnless { it.definition.trim().startsWith("@@@LINK=", ignoreCase = true) }
        val currentLookup = withContext(Dispatchers.IO) {
            dictionary.lookup(request.query, request.context, request.direction)
        }
        val selected = entry
            ?: currentLookup.entries.firstOrNull { it.headword.equals(currentLookup.query, true) }
        val references = currentLookup.entries.take(12).map { it.copy(definition = it.definition.take(2000), example = it.example.take(1000)) }
        if (request.imageOnly) {
            val text = savedText ?: error("The saved text draft is no longer available. Open the card before retrying its image.")
            return generateImage(request, apiKey, text, currentLookup, previousDraft,
                beforeGenerate, recordFailure, checkpoint)
        }
        val ai = withGenerationRetries(failedAttempts = request.failedAttempts,
            confirmConnection = { router.validateApiKey(apiKey) }, recordFailure = recordFailure) {
            beforeGenerate()
            router.generateCard(
                apiKey = apiKey, model = request.model,
                targetLanguage = request.language, lookupDirection = request.direction,
                query = currentLookup.query, context = request.context.trim(),
                dictionaryEntry = selected?.copy(definition = selected.definition.take(2000), example = selected.example.take(1000)),
                additionalDictionaryEntries = references.filterNot { it.headword == selected?.headword && it.source == selected?.source },
            )
        }
        val generatedDraft = CardDraft(
            word = ai.spanishWord, context = ai.spanishContext,
            meaning = ai.meaning, translation = ai.translation,
            explanation = ai.explanation,
            definitions = ai.dictionaryNotes,
            tags = ai.tags.joinToString(", "), productionPrompt = ai.productionPrompt,
            productionAnswer = ai.productionAnswer, includeProduction = true,
            productionContext = ai.productionContext,
            productionTranslation = ai.productionTranslation,
            recognitionAlternatives = ai.recognitionAlternatives,
            productionAlternatives = ai.productionAlternatives,
            imagePrompt = ai.imagePrompt, noteKey = request.draftKey,
        )
        checkpoint(GenerationResult(generatedDraft, currentLookup, "Text saved. Image work can be resumed separately.", previousDraft))
        if (!request.autoImages || request.imageModel.isBlank()) return GenerationResult(generatedDraft, currentLookup,
            if (request.autoImages) "Choose an image model under Memory image to enable automatic images for future cards." else null, previousDraft)
        val prompt = FlashcardImagePrompt.build(generatedDraft)
        prepareImage(prompt)
        return generateImage(request.copy(imageOnly = true, imagePrompt = prompt, failedAttempts = 0),
            apiKey, generatedDraft, currentLookup, previousDraft, beforeGenerate, recordFailure, checkpoint)
    }

    private suspend fun generateImage(
        request: SavedGenerationRequest,
        key: String,
        text: CardDraft,
        lookup: LookupResult,
        previous: CardDraft?,
        beforeGenerate: suspend () -> Unit,
        recordFailure: suspend (Int) -> Unit,
        checkpoint: suspend (GenerationResult) -> Unit,
    ): GenerationResult {
        var selected: ImageModel? = null
        val image = withGenerationRetries(failedAttempts = request.failedAttempts,
            confirmConnection = {
                router.validateApiKey(key)
                selected = images.models(key).firstOrNull { it.id == request.imageModel }
                    ?: throw OpenRouterHttpException(400, message = "Saved image model is unavailable. Choose another under Memory image.")
            }, recordFailure = recordFailure) {
            beforeGenerate()
            images.generate(context, key, requireNotNull(selected), request.imagePrompt.ifBlank { FlashcardImagePrompt.build(text) })
        }
        val result = GenerationResult(text.copy(imageFilename = image.filename), lookup,
            image.cost?.let { "Generation cost: ${usd(it)}" }, previous)
        checkpoint(result)
        return result
    }
}
