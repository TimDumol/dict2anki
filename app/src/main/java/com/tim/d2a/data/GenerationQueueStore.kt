package com.tim.d2a.data

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class DraftSnapshot(
    val current: CardDraft? = null,
    val exported: Set<CardDraft> = emptySet(),
    val archived: List<CardDraft> = emptyList(),
)

internal enum class GenerationStage { WAITING, ACTIVE, TEXT_READY, ADDING, INTERRUPTED, FAILED }

/** No credentials are copied into a request. Resuming uses the currently validated key. */
internal data class SavedGenerationRequest(
    val query: String,
    val context: String,
    val direction: LookupDirection,
    val model: String,
    val language: String,
    val imageModel: String,
    val autoImages: Boolean,
    val entry: DictionaryEntry? = null,
    val id: String = UUID.randomUUID().toString(),
    val stage: GenerationStage = GenerationStage.WAITING,
    val error: String = "",
    val draftKey: String = UUID.randomUUID().toString(),
    val addToDeck: Long? = null,
    val failedAttempts: Int = 0,
    val autoResume: Boolean = false,
    val notBefore: Long = 0,
    val imageOnly: Boolean = false,
    val imagePrompt: String = "",
)

/** A synchronous preference commit is the durability boundary, always on the I/O dispatcher.
 * Text + archive + queue checkpoint share one commit, so recovery never replays saved text.
 */
internal class GenerationQueueStore(private val prefs: SharedPreferences) {
    suspend fun read(): List<SavedGenerationRequest> = locked { readLocked() }

    suspend fun recover(shouldRecover: () -> Boolean = { true }): List<SavedGenerationRequest> = locked {
        val previous = readLocked()
        // Recheck under the persistence lock: a service may have started while we waited.
        if (!shouldRecover()) return@locked previous
        val recovered = previous.mapNotNull { request ->
            if (request.id in backgroundActiveIds) return@mapNotNull request
            when (request.stage) {
                GenerationStage.ACTIVE -> request.copy(stage = GenerationStage.INTERRUPTED,
                    error = "Interrupted before the result was saved. Check drafts before retrying; the provider may have charged for this request.")
                GenerationStage.ADDING, GenerationStage.TEXT_READY -> null // Its draft was saved in the same commit.
                else -> request
            }
        }
        if (recovered != previous) writeLocked(recovered)
        recovered
    }

    suspend fun add(request: SavedGenerationRequest, replacesId: String? = null) = locked {
        val records = readLocked()
        check(records.none { it.id == request.id }) { "This phrase is already queued." }
        val waiting = request.copy(stage = GenerationStage.WAITING, error = "")
        if (replacesId == null) writeLocked(records + waiting)
        else {
            check(records.any { it.id == replacesId && it.stage in setOf(GenerationStage.WAITING, GenerationStage.INTERRUPTED, GenerationStage.FAILED) }) {
                "The saved phrase changed. Reopen it before editing."
            }
            writeLocked(records.map { if (it.id == replacesId) waiting else it })
        }
    }

    suspend fun addImage(request: SavedGenerationRequest, text: CardDraft) = locked {
        val records = readLocked()
        check(records.none { it.draftKey == request.draftKey && it.stage in setOf(GenerationStage.WAITING, GenerationStage.ACTIVE, GenerationStage.TEXT_READY) }) {
            "An image is already queued for this card."
        }
        val drafts = readDraftsLocked()
        val archive = (drafts.archived + listOfNotNull(drafts.current?.takeIf { it.noteKey != text.noteKey }))
            .distinctBy { it.noteKey }
        commit(writeDrafts(prefs.edit(), drafts.copy(current = text, archived = archive))
            .putString(KEY, encode(records.filterNot { it.imageOnly && it.draftKey == request.draftKey } + request)))
    }

    suspend fun activate(id: String) = locked {
        val records = readLocked()
        check(records.any { it.id == id && it.stage == GenerationStage.WAITING }) { "This request is no longer waiting." }
        writeLocked(records.map { if (it.id == id) it.copy(stage = GenerationStage.ACTIVE) else it })
    }

    suspend fun retry(id: String) = locked {
        val records = readLocked()
        check(records.any { it.id == id && it.stage in setOf(GenerationStage.INTERRUPTED, GenerationStage.FAILED) }) {
            "This request cannot be retried."
        }
        writeLocked(records.map { if (it.id == id) it.copy(stage = GenerationStage.WAITING, error = "", failedAttempts = 0, notBefore = 0) else it })
    }

    suspend fun enableAutoResume(id: String) = locked {
        val records = readLocked()
        writeLocked(records.map { if (it.id == id && it.stage == GenerationStage.WAITING) it.copy(autoResume = true) else it })
    }

    /** Shared across phrases so a router outage causes one probe per backoff window. */
    suspend fun checkConnectionBackoff() = locked {
        val remaining = prefs.getLong("router_not_before", 0) - System.currentTimeMillis()
        if (remaining > 0) throw GenerationDeferredException(remaining,
            java.io.IOException("OpenRouter connectivity check is backing off."))
    }

    suspend fun connectionUnavailable(minimumDelay: Long): Long = locked {
        val failures = prefs.getInt("router_connection_failures", 0).coerceIn(0, 10)
        val delay = maxOf(minimumDelay, (30_000L * (1L shl failures)).coerceAtMost(5 * 60 * 60 * 1000L))
        val now = System.currentTimeMillis()
        commit(prefs.edit().putInt("router_connection_failures", failures + 1)
            .putLong("router_not_before", now + delay.coerceIn(0, Long.MAX_VALUE - now)), queueChanged = false)
        delay
    }

    suspend fun connectionRestored() = locked {
        if (prefs.contains("router_not_before")) commit(prefs.edit()
            .remove("router_not_before").remove("router_connection_failures"), queueChanged = false)
    }

    suspend fun prepareImage(id: String, prompt: String) = locked {
        val records = readLocked()
        check(records.any { it.id == id && (it.stage == GenerationStage.TEXT_READY || (it.stage == GenerationStage.WAITING && it.imageOnly)) }) { "Text draft must be saved before generating an image." }
        writeLocked(records.map { if (it.id == id) it.copy(imageOnly = true, imagePrompt = prompt,
            stage = GenerationStage.WAITING, failedAttempts = 0, notBefore = 0) else it })
    }

    suspend fun draftFor(key: String): CardDraft? = locked {
        val drafts = readDraftsLocked()
        (listOfNotNull(drafts.current) + drafts.archived).firstOrNull { it.noteKey == key }
    }

    suspend fun recordFailure(id: String, count: Int) = locked {
        val records = readLocked()
        check(records.any { it.id == id && it.stage == GenerationStage.ACTIVE }) { "Phrase is no longer active." }
        writeLocked(records.map { if (it.id == id) it.copy(failedAttempts = count) else it })
    }

    suspend fun defer(id: String, delayMillis: Long) = locked {
        val records = readLocked()
        writeLocked(records.map { request ->
            if (request.id == id && request.stage in setOf(GenerationStage.WAITING, GenerationStage.ACTIVE)) request.copy(
                stage = GenerationStage.WAITING, autoResume = true,
                notBefore = System.currentTimeMillis().let { now -> now + delayMillis.coerceIn(0, Long.MAX_VALUE - now) },
                error = "Waiting for OpenRouter. Will retry automatically when connected.",
            ) else request
        })
    }

    suspend fun cancelWaiting() = locked {
        writeLocked(readLocked().filterNot { it.stage == GenerationStage.WAITING })
    }

    suspend fun failed(id: String, message: String, allowWaiting: Boolean = false) =
        finishUnsuccessfully(id, GenerationStage.FAILED, message, allowWaiting)

    suspend fun interrupted(id: String) = finishUnsuccessfully(
        id,
        GenerationStage.INTERRUPTED,
        "Interrupted. Check drafts before retrying; the provider may have charged for this request.",
    )

    private suspend fun finishUnsuccessfully(id: String, stage: GenerationStage, message: String,
        allowWaiting: Boolean = false) = locked {
        val records = readLocked()
        val updated = records.mapNotNull { request ->
            when {
                request.id != id -> request
                request.stage in setOf(GenerationStage.TEXT_READY, GenerationStage.ADDING) -> null
                request.stage == GenerationStage.ACTIVE ||
                    (allowWaiting && request.stage == GenerationStage.WAITING && stage == GenerationStage.FAILED) -> request.copy(stage = stage, error = message)
                else -> request
            }
        }
        if (updated != records) writeLocked(updated)
    }

    suspend fun discard(id: String) = locked {
        val records = readLocked()
        check(records.none { it.id == id && it.stage in setOf(GenerationStage.ACTIVE, GenerationStage.TEXT_READY) }) {
            "This phrase is already in progress. Use Cancel All to stop it safely."
        }
        writeLocked(records.filterNot { it.id == id })
    }

    suspend fun chooseDeck(id: String, deckId: Long?) = locked {
        val records = readLocked()
        check(records.any { it.id == id && it.stage != GenerationStage.ADDING }) { "This phrase has finished or is being added. Open its draft instead." }
        writeLocked(records.map { if (it.id == id) it.copy(addToDeck = deckId) else it })
    }

    suspend fun claimDeck(id: String): Long? = locked {
        val records = readLocked()
        val request = records.firstOrNull { it.id == id } ?: error("Phrase was discarded.")
        request.addToDeck?.also {
            writeLocked(records.map { if (it.id == id) it.copy(stage = GenerationStage.ADDING) else it })
        }
    }

    suspend fun reject(id: String) = locked {
        val records = readLocked()
        check(records.none { it.id == id && it.stage == GenerationStage.ADDING }) { "This card is already being added to Anki." }
        val key = records.firstOrNull { it.id == id }?.draftKey
        val drafts = readDraftsLocked()
        commit(writeDrafts(prefs.edit(), drafts.copy(
            current = drafts.current?.takeUnless { it.noteKey == key },
            archived = drafts.archived.filterNot { it.noteKey == key },
        )).putString(KEY, encode(records.filterNot { it.id == id })))
    }

    suspend fun discardDraft(key: String) = locked {
        val previous = readDraftsLocked()
        commit(writeDrafts(prefs.edit(), previous.copy(
            current = previous.current?.takeUnless { it.noteKey == key },
            archived = previous.archived.filterNot { it.noteKey == key },
        )), queueChanged = false)
    }

    suspend fun markExported(draft: CardDraft) = locked {
        val previous = readDraftsLocked()
        commit(writeDrafts(prefs.edit(), previous.copy(
            current = previous.current?.takeUnless { it.noteKey == draft.noteKey },
            archived = previous.archived.filterNot { it.noteKey == draft.noteKey },
            exported = previous.exported + draft.copy(noteKey = ""),
        )))
    }

    suspend fun remove(id: String) = locked { writeLocked(readLocked().filterNot { it.id == id }) }

    suspend fun readDrafts(): DraftSnapshot = locked {
        readDraftsLocked()
    }

    suspend fun saveDrafts(snapshot: DraftSnapshot, canSave: () -> Boolean) = locked {
        if (canSave()) commit(writeDrafts(prefs.edit(), snapshot), queueChanged = false)
    }

    suspend fun checkpoint(id: String, draft: CardDraft, pendingImage: Boolean = false) = locked {
        val records = readLocked()
        check(records.any { it.id == id && it.stage in setOf(GenerationStage.ACTIVE, GenerationStage.TEXT_READY) }) { "The generation request is no longer active. Your result has not been saved." }
        val previous = readDraftsLocked()
        val saved = previous.exported.map { it.copy(noteKey = "") }.toSet()
        val archive = (previous.archived + listOfNotNull(previous.current))
            .filterNot { it.noteKey == draft.noteKey || it.copy(noteKey = "") in saved }
            .distinctBy { it.noteKey }
        val updated = records.map { if (it.id == id) it.copy(
            stage = if (pendingImage) GenerationStage.WAITING else GenerationStage.TEXT_READY,
            imageOnly = it.imageOnly || pendingImage,
            imagePrompt = if (pendingImage) FlashcardImagePrompt.build(draft) else it.imagePrompt,
            failedAttempts = if (pendingImage) 0 else it.failedAttempts,
            autoResume = it.autoResume || pendingImage,
        ) else it }
        commit(writeDrafts(prefs.edit(), previous.copy(current = draft, archived = archive))
            .putString(KEY, encode(updated)))
    }

    private fun readDraftsLocked() = DraftSnapshot(
        current = draftsLocked("draft").firstOrNull(),
        exported = draftsLocked("saved_drafts").toSet(),
        archived = draftsLocked("draft_archive"),
    )

    private fun writeDrafts(editor: SharedPreferences.Editor, snapshot: DraftSnapshot) = editor
        .putString("draft", DraftStorage.encode(listOfNotNull(snapshot.current)))
        .putString("saved_drafts", DraftStorage.encode(snapshot.exported.toList()))
        .putString("draft_archive", DraftStorage.encode(snapshot.archived))

    private fun draftsLocked(key: String): List<CardDraft> =
        prefs.getString(key, null)?.takeIf { it.isNotBlank() }?.let(DraftStorage::decode).orEmpty()

    private fun readLocked(): List<SavedGenerationRequest> {
        val json = prefs.getString(KEY, null)?.takeIf { it.isNotBlank() } ?: return emptyList()
        val items = JSONArray(json)
        return (0 until items.length()).map { index ->
            val item = items.getJSONObject(index)
            val entry = item.optJSONObject("entry")?.let {
                DictionaryEntry(it.getString("headword"), it.getString("partOfSpeech"),
                    it.getString("definition"), it.getString("example"), it.getString("source"))
            }
            SavedGenerationRequest(item.getString("query"), item.getString("context"),
                LookupDirection.valueOf(item.getString("direction")), item.getString("model"),
                item.getString("language"), item.getString("imageModel"), item.getBoolean("autoImages"), entry,
                item.getString("id"), GenerationStage.valueOf(item.getString("stage")),
                item.optString("error"), item.getString("draftKey"),
                if (item.has("addToDeck")) item.getLong("addToDeck") else null,
                item.optInt("failedAttempts", 0), item.optBoolean("autoResume", false), item.optLong("notBefore", 0),
                item.optBoolean("imageOnly", false), item.optString("imagePrompt"))
        }
    }

    private fun encode(records: List<SavedGenerationRequest>): String = JSONArray().apply {
        records.forEach { request -> put(JSONObject().apply {
            request.addToDeck?.let { put("addToDeck", it) }
            put("id", request.id); put("draftKey", request.draftKey); put("query", request.query)
            put("context", request.context); put("direction", request.direction.name)
            put("model", request.model); put("language", request.language)
            put("imageModel", request.imageModel); put("autoImages", request.autoImages)
            put("stage", request.stage.name); put("error", request.error)
            put("failedAttempts", request.failedAttempts); put("autoResume", request.autoResume); put("notBefore", request.notBefore)
            put("imageOnly", request.imageOnly); put("imagePrompt", request.imagePrompt)
            request.entry?.let { entry -> put("entry", JSONObject().apply {
                put("headword", entry.headword); put("partOfSpeech", entry.partOfSpeech)
                put("definition", entry.definition); put("example", entry.example); put("source", entry.source)
            }) }
        }) }
    }.toString()

    private fun writeLocked(records: List<SavedGenerationRequest>) = commit(prefs.edit().putString(KEY, encode(records)))

    private fun commit(editor: SharedPreferences.Editor, queueChanged: Boolean = true) {
        if (!editor.commit()) {
            // Android updates the in-memory preferences even when the disk write fails.
            // Never treat that cache as a durable receipt or send another paid request.
            failedPreferences.add(prefs)
            error("Could not save the generation queue. Free device storage and restart the app before resuming saved phrases.")
        }
        if (queueChanged) changes.value += 1
    }

    private suspend fun <T> locked(block: () -> T): T = mutex.withLock {
        withContext(Dispatchers.IO) {
            check(prefs !in failedPreferences) {
                "Could not save the generation queue. Restart the app after freeing device storage; saved phrases need to be read from disk."
            }
            block()
        }
    }

    companion object {
        private const val KEY = "generation_queue_v1"
        private val failedPreferences = java.util.Collections.newSetFromMap(
            java.util.WeakHashMap<SharedPreferences, Boolean>())
        // Shared with draft/settings writers, including across Activity recreation.
        val mutex = Mutex()
        val executionMutex = Mutex()
        val backgroundActiveIds: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        val changes = MutableStateFlow(0L)
    }
}
