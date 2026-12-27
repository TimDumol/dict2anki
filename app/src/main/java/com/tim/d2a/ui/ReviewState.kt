package com.tim.d2a.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tim.d2a.data.AnkiDeck
import com.tim.d2a.data.AnkiDestination
import com.tim.d2a.data.AnkiDroidClient
import com.tim.d2a.data.AnkiDroidOperations
import com.tim.d2a.data.CardDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class ReviewState(
    private val anki: AnkiDroidOperations,
    exportedDrafts: Set<CardDraft>,
    archivedDrafts: List<CardDraft>,
) {
    var exported by mutableStateOf(exportedDrafts)
        private set
    val archive = mutableStateOf(archivedDrafts.filterNot(::wasAdded))
    val status = mutableStateOf<String?>(null)
    var isSaving by mutableStateOf(false)
        private set

    fun includeExported(drafts: Set<CardDraft>) { exported = exported + drafts }

    fun wasAdded(draft: CardDraft): Boolean = draft.copy(noteKey = "") in exported

    suspend fun export(chosenDeck: AnkiDeck, draft: CardDraft, onSuccess: () -> Unit) {
        if (isSaving || wasAdded(draft)) return
        isSaving = true
        status.value = null
        try {
            check(withContext(Dispatchers.IO) { anki.isInstalled() }) { "Install AnkiDroid before adding a card." }
            check(anki.hasPermission()) { "Allow Dict·Anki to access AnkiDroid, then try again." }
            val deck = anki.listDecks().firstOrNull { it.id == chosenDeck.id }
                ?: error("The selected deck is no longer available. Refresh and choose a deck.")
            val destination = AnkiDestination(deck, anki.ensureStudyModel(), AnkiDroidClient.STUDY_MODEL_NAME)
            anki.addNote(destination, draft)
            exported = exported + draft.copy(noteKey = "")
            archive.value = archive.value.filterNot(::wasAdded)
            onSuccess()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            status.value = error.message ?: "Could not add the note"
        } finally {
            isSaving = false
        }
    }
}
