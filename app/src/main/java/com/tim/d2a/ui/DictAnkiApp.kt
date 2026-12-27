package com.tim.d2a.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import com.tim.d2a.TextCapture
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import com.tim.d2a.R
import com.tim.d2a.data.AnkiDeck
import com.tim.d2a.data.AnkiDroidClient
import com.tim.d2a.data.AnkiDroidOperations
import com.tim.d2a.data.AnkiStudyNoteSpec
import com.tim.d2a.data.StudyContext
import com.tim.d2a.data.CardDraft
import com.tim.d2a.data.CardGenerationRunner
import com.tim.d2a.data.DraftSnapshot
import com.tim.d2a.data.DraftStorage
import com.tim.d2a.data.GenerationQueueStore
import com.tim.d2a.data.SavedGenerationRequest
import com.tim.d2a.data.GenerationStage
import com.tim.d2a.data.DictionaryEntry
import com.tim.d2a.data.DictionaryImportProgress
import com.tim.d2a.data.DictionaryInfo
import com.tim.d2a.data.LookupDirection
import com.tim.d2a.data.LookupResult
import com.tim.d2a.data.MdxDictionary
import com.tim.d2a.data.OpenRouterClient
import com.tim.d2a.data.OpenRouterModel
import com.tim.d2a.data.OpenRouterService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

private val processSessionId = java.util.UUID.randomUUID().toString()

private enum class AppScreen { LOOKUP, CARD_EDITOR, SETTINGS }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DictAnkiApp(
    capture: TextCapture? = null,
    reviewRequest: Long = 0,
    onExitCapture: () -> Unit = {},
    openRouterService: OpenRouterService? = null,
    persistSettings: Boolean = true,
    preferencesOverride: SharedPreferences? = null,
    dictionaryOverride: MdxDictionary? = null,
    dictionaryPickerOverride: (((Uri?) -> Unit) -> Unit)? = null,
    ankiOperationsOverride: AnkiDroidOperations? = null,
    imageServiceOverride: com.tim.d2a.data.FlashcardImageService? = null,
) {
    val context = LocalContext.current.applicationContext
    var startup by remember(preferencesOverride, dictionaryOverride, persistSettings) {
        mutableStateOf<AppStartup?>(null)
    }
    var startupError by remember { mutableStateOf<String?>(null) }
    var startupAttempt by remember { mutableStateOf(0) }
    LaunchedEffect(preferencesOverride, dictionaryOverride, persistSettings, startupAttempt) {
        startupError = null
        try {
            startup = withContext(Dispatchers.IO) {
                val prefs = preferencesOverride ?: securePreferences(context)
                val dictionary = dictionaryOverride ?: MdxDictionary(
                    context.contentResolver, File(context.filesDir, "dictionary-index.sqlite"),
                )
                var queueError: String? = null
                var recoveryNotice: String? = null
                val requests = if (persistSettings) try {
                    val store = GenerationQueueStore(prefs)
                    val stored = store.read()
                    if (!com.tim.d2a.CardGenerationService.state.value.running) {
                        if (stored.any { it.stage == GenerationStage.TEXT_READY }) {
                            recoveryNotice = "Recovered your saved text draft. Review it whenever you’re ready; images can be added later."
                        }
                        store.recover { !com.tim.d2a.CardGenerationService.state.value.running }
                    } else stored
                } catch (error: Exception) {
                    queueError = "Could not read saved phrases. Your drafts are still available. ${error.message.orEmpty()}"
                    emptyList()
                } else emptyList()
                val drafts = if (persistSettings) GenerationQueueStore(prefs).readDrafts() else DraftSnapshot()
                if (persistSettings && !com.tim.d2a.CardGenerationService.state.value.running &&
                    com.tim.d2a.DeferredGenerationWorker.current.value == null) {
                    val referenced = (listOfNotNull(drafts.current) + drafts.archived + drafts.exported)
                        .map { it.imageFilename }.filter { it.isNotBlank() }.toSet()
                    com.tim.d2a.data.cleanupOrphanedImages(context.filesDir, referenced)
                }
                AppStartup(
                    prefs, dictionary, dictionary.info(), dictionary.importedInfos(),
                    if (persistSettings) prefs.getString(KEY_OPENROUTER, "").orEmpty() else "",
                    prefs.getString(KEY_MODEL, "google/gemini-2.5-flash-lite").orEmpty(),
                    prefs.getString(KEY_LANGUAGE, "English").orEmpty(),
                    drafts.current,
                    drafts.exported,
                    drafts.archived,
                    if (persistSettings) prefs.getString(KEY_ANKI_DECK, null) else null,
                    prefs.getString("image_model", "").orEmpty(),
                    prefs.getString("image_sort", "cost").orEmpty(),
                    prefs.getString("auto_generate_images", "true") != "false",
                    requests, queueError, recoveryNotice,
                )
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            startupError = error.message ?: "Could not load the app."
        }
    }
    val loaded = startup
    if (loaded == null) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (startupError == null) {
                    CircularProgressIndicator()
                } else {
                    Text(startupError.orEmpty())
                    TextButton(onClick = { startupAttempt++ }) { Text("Retry") }
                }
            }
        }
        return
    }
    LoadedDictAnkiApp(loaded, openRouterService, persistSettings, dictionaryPickerOverride, ankiOperationsOverride, capture, onExitCapture, imageServiceOverride, reviewRequest)
}

private data class AppStartup(
    val prefs: SharedPreferences,
    val dictionary: MdxDictionary,
    val dictionaryInfo: DictionaryInfo,
    val importedDictionaries: List<DictionaryInfo>,
    val apiKey: String,
    val model: String,
    val targetLanguage: String,
    val draft: CardDraft?,
    val savedDrafts: Set<CardDraft>,
    val archivedDrafts: List<CardDraft>,
    val selectedDeckId: String?,
    val imageModel: String,
    val imageSort: String,
    val autoGenerateImages: Boolean,
    val generationRequests: List<SavedGenerationRequest>,
    val queueError: String?,
    val recoveryNotice: String?,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LoadedDictAnkiApp(
    startup: AppStartup,
    openRouterService: OpenRouterService?,
    persistSettings: Boolean,
    dictionaryPickerOverride: (((Uri?) -> Unit) -> Unit)?,
    ankiOperationsOverride: AnkiDroidOperations?,
    capture: TextCapture?,
    onExitCapture: () -> Unit,
    imageServiceOverride: com.tim.d2a.data.FlashcardImageService?,
    reviewRequest: Long,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = startup.prefs
    // Serialize blocking commits so an older snapshot cannot overwrite a newer one.
    val persistenceMutex = GenerationQueueStore.mutex
    val generationStore = remember(prefs) { GenerationQueueStore(prefs) }
    val dictionary = startup.dictionary
    val anki = ankiOperationsOverride ?: remember { AnkiDroidClient(context) }
    val openRouter = openRouterService ?: remember { OpenRouterClient() }
    val imageService = imageServiceOverride ?: remember { com.tim.d2a.data.FlashcardImageClient() }

    var screen by rememberSaveable {
        mutableStateOf(AppScreen.LOOKUP)
    }
    var lookupDirection by rememberSaveable { mutableStateOf(LookupDirection.SPANISH_TO_ENGLISH) }
    val queryInput = rememberTextFieldState()
    var query by queryInput
    val contextInput = rememberTextFieldState()
    var contextText by contextInput
    var contextExpanded by rememberSaveable { mutableStateOf(false) }
    val lookupState = remember(dictionary, scope) { LookupState(dictionary, scope, startup.dictionaryInfo.name) }
    var lookup by lookupState.result
    androidx.compose.runtime.DisposableEffect(lookupState) {
        onDispose { lookupState.cancel() }
    }
    var dictionaryInfo by remember { mutableStateOf(startup.dictionaryInfo) }
    var importedDictionaries by remember { mutableStateOf(startup.importedDictionaries) }
    val importProgressState = remember { MutableStateFlow<DictionaryImportProgress?>(null) }
    val importProgress by importProgressState.collectAsState()
    var draft by rememberSaveable(saver = androidx.compose.runtime.saveable.Saver(
        save = { state: androidx.compose.runtime.MutableState<CardDraft?> -> org.json.JSONObject()
            .put("process", processSessionId).put("cards", DraftStorage.encode(listOfNotNull(state.value))).toString() },
        restore = { saved ->
            // A surviving service may have saved a newer draft after Android captured Activity
            // state. Across process death, durable storage wins over that older UI snapshot.
            val restored = runCatching {
                val snapshot = org.json.JSONObject(saved)
                if (snapshot.getString("process") == processSessionId) DraftStorage.decode(snapshot.getString("cards")).firstOrNull()
                else startup.draft
            }.getOrDefault(startup.draft)
            mutableStateOf(restored)
        },
    )) { mutableStateOf(startup.draft?.takeUnless { it.copy(noteKey = "") in startup.savedDrafts }) }
    val generation by com.tim.d2a.CardGenerationService.state.collectAsState()
    val backgroundGeneration by com.tim.d2a.DeferredGenerationWorker.current.collectAsState()
    val backgroundResult by com.tim.d2a.DeferredGenerationWorker.result.collectAsState()
    val isGenerating = generation.running || backgroundGeneration != null
    var readingKey by rememberSaveable { mutableStateOf(startup.draft?.noteKey.orEmpty()) }
    var readingPhrase by rememberSaveable { mutableStateOf(startup.draft?.word.orEmpty()) }
    var readingEncoded by rememberSaveable { mutableStateOf(DraftStorage.encode(listOfNotNull(startup.draft))) }
    var readingReferences by rememberSaveable { mutableStateOf("[]") }
    val readingCard = remember(readingEncoded) { DraftStorage.decode(readingEncoded).firstOrNull() }
    LaunchedEffect(generation.result) {
        generation.result?.draft?.takeIf { it.noteKey == readingKey }?.let {
            readingEncoded = DraftStorage.encode(listOf(it))
            generation.result?.lookup?.entries?.let { entries -> readingReferences = LookupReferences.encode(entries) }
        }
    }
    var statusMessage by remember { mutableStateOf(startup.recoveryNotice) }
    var editingRequestId by rememberSaveable { mutableStateOf<String?>(null) }
    var keepCapturing by rememberSaveable { mutableStateOf(false) }
    var queueLoadError by remember { mutableStateOf(startup.queueError) }
    var queueReadAttempt by remember { mutableStateOf(0) }
    var savedRequests by remember { mutableStateOf(startup.generationRequests) }
    val isQueueing = generation.submitting > 0
    val recoverableRequests = savedRequests.filter {
        it.id != editingRequestId && it.id !in generation.scheduledSavedIds &&
            it.stage in setOf(GenerationStage.WAITING, GenerationStage.FAILED, GenerationStage.INTERRUPTED)
    }
    var savingNewPhrase by remember { mutableStateOf(false) }
    val queueRevision by GenerationQueueStore.changes.collectAsState()
    LaunchedEffect(queueRevision, generation.running, queueReadAttempt) {
        if (persistSettings) try {
            savedRequests = if (generation.running) generationStore.read() else generationStore.recover { !com.tim.d2a.CardGenerationService.state.value.running }
            queueLoadError = null
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) { queueLoadError = "Could not read saved phrases. Your drafts are still available. ${error.message.orEmpty()}" }
    }
    var recentGenerationCards by remember { mutableStateOf(listOfNotNull(startup.draft) + startup.archivedDrafts) }
    LaunchedEffect(queueRevision, generation.running) {
        if (persistSettings) {
            try {
                val snapshot = generationStore.readDrafts()
                recentGenerationCards = (listOfNotNull(snapshot.current) + snapshot.archived).distinctBy { it.noteKey }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) { statusMessage = error.message ?: "Could not load recent words." }
        }
    }
    var handledGeneration by remember { mutableStateOf(0L) }
    val reviewState = remember(anki) { ReviewState(anki, startup.savedDrafts, startup.archivedDrafts) }
    val isSaving = reviewState.isSaving
    var cardStatus by reviewState.status
    val savedDrafts = reviewState.exported
    var archivedDrafts by reviewState.archive
    var showDrafts by remember { mutableStateOf(false) }
    var editorVersion by rememberSaveable { mutableStateOf(0) }
    var captureHandled by rememberSaveable { mutableStateOf<String?>(null) }
    var persistenceError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(draft, savedDrafts, archivedDrafts, isGenerating, generation.result, backgroundResult) {
        if (isGenerating || generation.result != null || backgroundResult != null) return@LaunchedEffect
        if (screen == AppScreen.CARD_EDITOR) delay(300)
        val snapshot = DraftSnapshot(
            draft?.takeUnless { it.copy(noteKey = "") in savedDrafts },
            savedDrafts,
            archivedDrafts,
        )
        if (persistSettings) try {
            generationStore.saveDrafts(snapshot) {
                val latest = com.tim.d2a.CardGenerationService.state.value
                !latest.running && latest.result == null &&
                    com.tim.d2a.DeferredGenerationWorker.current.value == null &&
                    com.tim.d2a.DeferredGenerationWorker.result.value == null
            }
            persistenceError = null
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) { persistenceError = error.message ?: "Could not store drafts." }
    }
    suspend fun refreshDraftArchive(): Boolean = try {
        val stored = generationStore.readDrafts()
        reviewState.includeExported(stored.exported)
        archivedDrafts = stored.archived.filterNot { it.copy(noteKey = "") in savedDrafts }
        true
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        persistenceError = error.message ?: "Could not read archived drafts."
        false
    }
    fun wasAdded(card: CardDraft) = reviewState.wasAdded(card)
    LaunchedEffect(backgroundGeneration, backgroundResult) {
        val result = backgroundResult ?: return@LaunchedEffect
        if (backgroundGeneration != null) return@LaunchedEffect
        try {
            val stored = generationStore.readDrafts()
            reviewState.includeExported(stored.exported)
            draft = stored.current?.takeUnless(::wasAdded)
            archivedDrafts = stored.archived.filterNot(::wasAdded)
            result.draft.takeIf { it.noteKey == readingKey }?.let {
                readingEncoded = DraftStorage.encode(listOf(it))
                readingReferences = LookupReferences.encode(result.lookup.entries)
            }
            statusMessage = "Card ready: ${result.draft.word}."
            com.tim.d2a.DeferredGenerationWorker.acknowledge(result)
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) { persistenceError = error.message ?: "Could not load background results." }
    }
    LaunchedEffect(generation.id, generation.result, generation.running) {
        if (generation.running) return@LaunchedEffect
        if (persistSettings && generation.id > 0) {
            if (!refreshDraftArchive()) return@LaunchedEffect
            if (draft?.let(::wasAdded) == true) draft = null
        }
        if (generation.id > handledGeneration) {
            generation.result?.let { result ->
                result.previousDraft?.let { archivedDrafts = (archivedDrafts + it).distinctBy { card -> card.noteKey } }
                if (persistSettings && !refreshDraftArchive()) return@LaunchedEffect
                handledGeneration = generation.id
                val sameCard = draft?.noteKey == result.draft.noteKey
                draft = result.draft.takeUnless(::wasAdded)
                if (!sameCard) editorVersion++
                if (!keepCapturing) lookup = result.lookup
                cardStatus = result.message
                if (keepCapturing) statusMessage = "Card ready: ${result.draft.word}. Continue adding phrases or review your drafts when the queue finishes."
                if (!keepCapturing) screen = AppScreen.CARD_EDITOR
                com.tim.d2a.CardGenerationService.acknowledgeResult(generation)
            }
        } else if (!generation.running && generation.result != null) {
            // The service can publish its last result again when it stops.
            com.tim.d2a.CardGenerationService.acknowledgeResult(generation)
        }
    }
    LaunchedEffect(reviewRequest) {
        if (reviewRequest != 0L) {
            val currentGen = com.tim.d2a.CardGenerationService.state.value
            if (currentGen.running) {
                screen = AppScreen.LOOKUP
            } else {
                currentGen.result?.let { result ->
                    handledGeneration = currentGen.id
                    result.previousDraft?.let { archivedDrafts = (archivedDrafts + it).distinctBy { card -> card.noteKey } }
                    if (persistSettings && !refreshDraftArchive()) return@LaunchedEffect
                    draft = result.draft.takeUnless(::wasAdded)
                    editorVersion++
                    if (!keepCapturing) lookup = result.lookup
                    cardStatus = result.message
                    com.tim.d2a.CardGenerationService.acknowledgeResult(currentGen)
                }
                if (draft != null) screen = AppScreen.CARD_EDITOR
                else screen = AppScreen.LOOKUP
            }
        }
    }
    var isUpdatingTemplates by remember { mutableStateOf(false) }
    var selectedDeckId by rememberSaveable {
        mutableStateOf(startup.selectedDeckId)
    }
    var decks by remember { mutableStateOf(emptyList<AnkiDeck>()) }
    var loadingDecks by remember { mutableStateOf(true) }
    var deckError by remember { mutableStateOf<String?>(null) }
    var deckRefresh by remember { mutableStateOf(0) }
    var ankiInstalled by remember { mutableStateOf(false) }
    var ankiHasPermission by remember { mutableStateOf(false) }
    val selectedDeck = decks.firstOrNull { it.id.toString() == selectedDeckId }

    LifecycleResumeEffect(Unit) {
        deckRefresh += 1
        onPauseOrDispose { }
    }
    LaunchedEffect(anki, deckRefresh) {
        loadingDecks = true
        deckError = null
        try {
            val availability = withContext(Dispatchers.IO) { anki.isInstalled() to anki.hasPermission() }
            ankiInstalled = availability.first
            ankiHasPermission = availability.second
            decks = when {
                !ankiInstalled -> error("Install AnkiDroid to choose a deck.")
                !ankiHasPermission -> error("Allow AnkiDroid access to choose a deck.")
                else -> anki.listDecks()
            }
            if (decks.isEmpty()) deckError = "Create a deck in AnkiDroid, then refresh."
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            decks = emptyList()
            deckError = error.message ?: "Could not load AnkiDroid decks."
        } finally {
            loadingDecks = false
        }
    }
    val apiKeyInput = rememberTextFieldState(startup.apiKey)
    val apiKey by apiKeyInput
    var model by rememberSaveable { mutableStateOf(startup.model) }
    var imageModel by rememberSaveable { mutableStateOf(startup.imageModel) }
    var imageSort by rememberSaveable { mutableStateOf(startup.imageSort) }
    var autoGenerateImages by rememberSaveable { mutableStateOf(startup.autoGenerateImages) }
    val languageInput = rememberTextFieldState(startup.targetLanguage)
    val targetLanguage by languageInput
    val aiConnection = remember(openRouter) { AiConnectionState(openRouter, startup.apiKey) }
    val checkingSavedKey = aiConnection.checking
    val aiConnected = aiConnection.isConnected(apiKey, model)

    LaunchedEffect(openRouter) {
        aiConnection.checkSavedKey(apiKey, currentKey = { apiKey }) { statusMessage = it }
    }

    LaunchedEffect(aiConnected) {
        if (aiConnected && persistSettings) try {
            generationStore.connectionRestored()
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) { statusMessage = error.message ?: "Could not save connection state." }
    }

    fun saveSetting(key: String, value: String) {
        if (persistSettings) scope.launch {
            try {
                persistenceMutex.withLock { withContext(Dispatchers.IO) {
                    check(prefs.edit().putString(key, value).commit()) { "Could not store settings." }
                } }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) { persistenceError = error.message ?: "Could not store settings." }
        }
    }

    LaunchedEffect(apiKeyInput) {
        snapshotFlow { apiKeyInput.text.toString() }.drop(1).collect {
            aiConnection.clear()
            saveSetting(KEY_OPENROUTER, it)
        }
    }
    LaunchedEffect(languageInput) {
        snapshotFlow { languageInput.text.toString() }.drop(1).collect {
            saveSetting(KEY_LANGUAGE, it.ifBlank { "English" })
        }
    }

    val selectDeck: (AnkiDeck) -> Unit = { deck ->
        selectedDeckId = deck.id.toString()
        saveSetting(KEY_ANKI_DECK, deck.id.toString())
    }

    fun importDictionary(uri: Uri?, persistPermission: Boolean) {
        if (uri == null || importProgressState.value != null) return
        importProgressState.value = DictionaryImportProgress("Preparing dictionary import…")
        scope.launch {
            try {
                runCatching { withContext(Dispatchers.IO) {
                    if (persistPermission) {
                        runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    }
                    val imported = dictionary.import(uri) { progress -> importProgressState.value = progress }
                    val savedName = if (persistSettings) prefs.getString(dictionaryNamePreferenceKey(uri.toString()), null) else null
                    savedName?.takeIf { it.isNotBlank() }?.let { dictionary.rename(uri.toString(), it) } ?: imported
                } }.onSuccess { imported ->
                    dictionaryInfo = withContext(Dispatchers.IO) { dictionary.info() }
                    importedDictionaries = withContext(Dispatchers.IO) { dictionary.importedInfos() }
                    lookup = withContext(Dispatchers.IO) { dictionary.lookup(query, contextText, lookupDirection) }
                    if (persistSettings) withContext(Dispatchers.IO) {
                        val savedUris = prefs.getStringSet(KEY_MDX_URIS, null)?.toMutableSet()
                            ?: prefs.getString(KEY_MDX_URI_LEGACY, null)?.let { mutableSetOf(it) }
                            ?: mutableSetOf()
                        savedUris += uri.toString()
                        prefs.edit().putStringSet(KEY_MDX_URIS, savedUris).remove(KEY_MDX_URI_LEGACY).apply()
                    }
                    statusMessage = "Imported ${imported.name}"
                }.onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    statusMessage = it.message ?: "Could not import this dictionary"
                }
            } finally {
                importProgressState.value = null
            }
        }
    }

    fun renameDictionary(info: DictionaryInfo, name: String) {
        val uri = info.uri ?: return
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { dictionary.rename(uri, name) } }.onSuccess { renamed ->
                if (renamed == null) return@onSuccess
                saveSetting(dictionaryNamePreferenceKey(uri), renamed.name)
                dictionaryInfo = withContext(Dispatchers.IO) { dictionary.info() }
                importedDictionaries = withContext(Dispatchers.IO) { dictionary.importedInfos() }
                lookup = withContext(Dispatchers.IO) { dictionary.lookup(query, contextText, lookupDirection) }
                statusMessage = "Renamed to ${renamed.name}"
            }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; statusMessage = it.message ?: "Could not rename this dictionary" }
        }
    }

    fun removeDictionary(info: DictionaryInfo) {
        val uri = info.uri ?: return
        scope.launch {
            try {
                if (!withContext(Dispatchers.IO) { dictionary.remove(uri) }) return@launch
                if (persistSettings) withContext(Dispatchers.IO) {
                    val savedUris = prefs.getStringSet(KEY_MDX_URIS, null)?.toMutableSet() ?: mutableSetOf()
                    savedUris.remove(uri)
                    prefs.edit()
                        .putStringSet(KEY_MDX_URIS, savedUris)
                        .remove(KEY_MDX_URI_LEGACY)
                        .remove(dictionaryNamePreferenceKey(uri))
                        .apply()
                    runCatching {
                        context.contentResolver.releasePersistableUriPermission(
                            Uri.parse(uri),
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
                dictionaryInfo = withContext(Dispatchers.IO) { dictionary.info() }
                importedDictionaries = withContext(Dispatchers.IO) { dictionary.importedInfos() }
                lookup = withContext(Dispatchers.IO) { dictionary.lookup(query, contextText, lookupDirection) }
                statusMessage = "Removed ${info.name}"
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) { statusMessage = error.message ?: "Could not remove this dictionary." }
        }
    }

    LaunchedEffect(Unit) {
        if (persistSettings) {
            importProgressState.value = DictionaryImportProgress("Restoring dictionaries…")
            try {
                val restored = withContext(Dispatchers.IO) {
                    val persistedUris = prefs.getStringSet(KEY_MDX_URIS, null)?.toList()
                        ?: prefs.getString(KEY_MDX_URI_LEGACY, null)?.let(::listOf)
                        ?: emptyList()
                    val indexed = startup.importedDictionaries.associateBy { it.uri }
                    val failed = mutableListOf<String>()
                    var restoreError: String? = null
                    persistedUris.forEach { persistedUri ->
                        try {
                            val existing = indexed[persistedUri]
                            if (existing == null) {
                                importProgressState.value = DictionaryImportProgress("Restoring dictionaries…")
                            }
                            val info = existing ?: dictionary.import(Uri.parse(persistedUri)) {
                                importProgressState.value = it
                            }
                            prefs.getString(dictionaryNamePreferenceKey(persistedUri), null)
                                ?.takeIf { it.isNotBlank() && it != info.name }
                                ?.let { dictionary.rename(persistedUri, it) }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            failed += persistedUri
                            restoreError = "Could not restore dictionary: ${error.message}. You can add it again."
                        }
                    }
                    if (failed.isNotEmpty() || prefs.contains(KEY_MDX_URI_LEGACY)) {
                        prefs.edit().putStringSet(KEY_MDX_URIS, (persistedUris - failed.toSet()).toSet())
                            .remove(KEY_MDX_URI_LEGACY).apply()
                    }
                    Triple(dictionary.info(), dictionary.importedInfos(), restoreError)
                }
                dictionaryInfo = restored.first
                importedDictionaries = restored.second
                restored.third?.let { statusMessage = it }
                // Startup never searches a saved or placeholder query. Lookup is explicitly requested.
                lookup = lookup.copy(dictionaryName = dictionaryInfo.name)
            } finally {
                importProgressState.value = null
            }
        }
    }

    val dictionaryPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        importDictionary(uri, persistPermission = true)
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        deckRefresh += 1
        statusMessage = if (granted) "AnkiDroid access granted" else "AnkiDroid access is still needed to add cards"
    }

    fun lookupWord() {
        statusMessage = null
        lookupState.search(
            LookupInput(query, contextText, lookupDirection),
            currentInput = { LookupInput(query, contextText, lookupDirection) },
            onError = { statusMessage = it },
        )
    }

    LaunchedEffect(queryInput) {
        var previous = query
        snapshotFlow { queryInput.text.toString() }.collect { text ->
            if (previous != text) {
                if (previous.isBlank() && text.isNotBlank() && readingPhrase != text) {
                    readingKey = ""; readingEncoded = "[]"; readingPhrase = ""
                }
                lookup = lookup.copy(query = "", entries = emptyList())
                previous = text
            }
        }
    }
    LaunchedEffect(query, contextText, lookupDirection) {
        lookupState.cancel()
        if (query.isBlank()) return@LaunchedEffect
        delay(100)
        lookupWord()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) statusMessage = "Generation continues. Enable notifications in Android Settings for completion alerts."
    }
    LaunchedEffect(isGenerating, keepCapturing) {
        // Hand off work while Lookup is still in the foreground, before opening the permission dialog.
        if (isGenerating && keepCapturing && android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !prefs.getBoolean("notification_permission_requested", false)) {
            prefs.edit().putBoolean("notification_permission_requested", true).apply()
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(generation.error) { generation.error?.let { statusMessage = it; cardStatus = it } }

    fun enqueueCard(request: SavedGenerationRequest, fresh: Boolean, retry: Boolean = false, replacesId: String? = null) {
            val requestedQuery = request.query
            val requestedContext = request.context
            val requestedReferences = (listOfNotNull(request.entry) + lookup.entries).distinct()
            val requestedKey = apiKey
            val requestedCapture = captureHandled
            val appContext = context.applicationContext
            val runner = CardGenerationRunner(appContext, dictionary, openRouter, imageService)
            val fallbackDraft = draft?.takeUnless(::wasAdded)
            val submissionStopVersion = com.tim.d2a.CardGenerationService.state.value.stopVersion
            com.tim.d2a.CardGenerationService.submissionStarted()
            keepCapturing = true
            if (fresh) savingNewPhrase = true
            scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                try {
                    // Commit + hand-off must finish together even across Activity recreation.
                    withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) {
                        if (persistSettings) {
                            if (fresh) generationStore.add(request.copy(autoResume = true), replacesId)
                            else if (retry) generationStore.retry(request.id)
                            generationStore.enableAutoResume(request.id)
                            val queuedRequest = generationStore.read().first { it.id == request.id }
                            com.tim.d2a.DeferredGenerationWorker.schedule(appContext, queuedRequest)
                            try {
                                if (aiConnection.isConnected(requestedKey, request.model) && queuedRequest.notBefore <= System.currentTimeMillis()) {
                                    com.tim.d2a.CardGenerationService.startSaved(appContext, queuedRequest, generationStore, submissionStopVersion, runner, requestedKey)
                                    statusMessage = "Queued: $requestedQuery. Your phrase is saved; enter the next one."
                                } else {
                                    statusMessage = "Saved: $requestedQuery. Waiting to resume automatically; enter the next phrase."
                                }
                            } catch (error: Exception) {
                                statusMessage = "Phrase saved. ${error.message ?: "Resume it from the saved queue."}"
                            }
                        } else {
                            com.tim.d2a.CardGenerationService.startTransient(appContext, request, runner, requestedKey, fallbackDraft)
                            statusMessage = "Queued: $requestedQuery. Enter the next phrase."
                        }
                        if (fresh) {
                            readingKey = request.draftKey
                            readingPhrase = request.query
                            readingEncoded = "[]"
                            readingReferences = LookupReferences.encode(requestedReferences)
                        }
                        if (fresh && captureHandled == requestedCapture && editingRequestId == replacesId) {
                            editingRequestId = null
                            if (query == requestedQuery && contextText == requestedContext && lookupDirection == request.direction) {
                                query = ""
                                if (capture?.shared == true && contextText == capture.text) {
                                    contextExpanded = true
                                } else {
                                    contextText = ""
                                    contextExpanded = false
                                }
                                lookup = LookupResult("", emptyList(), "", dictionaryInfo.name)
                            }
                        }
                    }
                } catch (error: Exception) {
                    statusMessage = error.message ?: "Could not save your phrase. It is still in the input field."
                } finally {
                    if (fresh) savingNewPhrase = false
                    com.tim.d2a.CardGenerationService.submissionFinished()
                }
            }
    }

    fun generateCard() {
        when {
            savingNewPhrase -> statusMessage = "Saving your phrase. Please wait."
            generation.cancelling -> statusMessage = "The queue is stopping. Try again when cancellation finishes."
            query.isBlank() -> statusMessage = "Enter a word or phrase before generating a card."
            apiKey.isBlank() || model.isBlank() -> {
                statusMessage = "Add an AI key and choose a model in Settings before queueing cards."
                screen = AppScreen.SETTINGS
            }
            query.length > 200 || contextText.length > 12_000 ->
                statusMessage = "Use a word or phrase up to 200 characters and a surrounding passage up to 12,000 characters."
            query.isNotBlank() -> {
                val savedEntry = savedRequests.firstOrNull {
                    it.id == editingRequestId && it.query == query && it.direction == lookupDirection
                }?.entry
                enqueueCard(SavedGenerationRequest(query, contextText, lookupDirection, model,
                    targetLanguage.ifBlank { "English" }, imageModel, autoGenerateImages, savedEntry ?: lookup.entries.firstOrNull { it.headword.equals(query.trim(), true) }),
                    fresh = true, replacesId = editingRequestId)
            }
        }
    }

    fun resumeRequest(request: SavedGenerationRequest) {
        val latest = com.tim.d2a.CardGenerationService.state.value
        if (latest.cancelling || request.id in latest.scheduledSavedIds) return
        enqueueCard(request, fresh = false, retry = request.stage != GenerationStage.WAITING)
    }

    // Reconcile durable intent after a process restart or a crash between commit and scheduling.
    LaunchedEffect(savedRequests, generation.scheduledSavedIds) {
        savedRequests.filter { it.autoResume && it.stage == GenerationStage.WAITING &&
            it.id !in generation.scheduledSavedIds && it.id != editingRequestId }.forEach {
            com.tim.d2a.DeferredGenerationWorker.schedule(context.applicationContext, it)
        }
    }

    var captureGenerationPending by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(capture?.id, aiConnected, checkingSavedKey, savingNewPhrase, generation.cancelling) {
        if (capture != null && capture.id != captureHandled) {
            val text = capture.text
            editingRequestId = null
            showDrafts = false
            if (!capture.shared && text.length <= 100 && text.split(Regex("\\s+")).size <= 8) {
                query = text
                contextText = ""
            } else {
                query = ""
                contextText = text
                contextExpanded = true
            }
            lookup = LookupResult("", emptyList(), "", dictionaryInfo.name)
            screen = AppScreen.LOOKUP
            captureHandled = capture.id
            captureGenerationPending = query.isNotBlank()
            if (captureGenerationPending && !aiConnected) generateCard()
        }
        if (captureGenerationPending && aiConnected && !savingNewPhrase && !generation.cancelling) {
            captureGenerationPending = false
            if (query == capture?.text && contextText.isBlank()) {
                screen = AppScreen.LOOKUP
                generateCard()
            }
        }
    }
    fun navigateBack() {
        if (capture != null && screen != AppScreen.SETTINGS) onExitCapture() else screen = AppScreen.LOOKUP
    }

    BackHandler(enabled = capture != null || screen != AppScreen.LOOKUP) {
        navigateBack()
    }

    val reviewableDrafts = archivedDrafts.filterNot(::wasAdded)
    val firstDraft = reviewableDrafts.firstOrNull() ?: draft
    val canReview = !isGenerating && !isQueueing && !isSaving && generation.result == null

    fun clearReadingSelection() {
        readingKey = ""; readingPhrase = ""; readingEncoded = "[]"; readingReferences = "[]"
    }

    fun clearInputAndReading() {
        clearReadingSelection()
        query = ""; contextText = ""
        lookup = LookupResult("", emptyList(), "", dictionaryInfo.name)
    }

    fun advanceReading(completedKey: String) {
        clearReadingSelection()
        val next = (recentGenerationCards + listOfNotNull(draft) + archivedDrafts)
            .firstOrNull { it.noteKey != completedKey && !wasAdded(it) &&
                    savedRequests.none { request -> request.draftKey == it.noteKey && request.addToDeck != null } }
        if (next != null) {
            readingKey = next.noteKey; readingPhrase = next.word
            readingEncoded = DraftStorage.encode(listOf(next))
        } else {
            savedRequests.firstOrNull { it.draftKey != completedKey && it.addToDeck == null }?.let {
                readingKey = it.draftKey; readingPhrase = it.query
            }
        }
    }

    LaunchedEffect(savedDrafts) {
        if (!readingKey.startsWith("added:") && readingCard?.let(::wasAdded) == true) advanceReading(readingKey)
    }

    fun editDraft(card: CardDraft): CardDraft {
        val previous = draft
        val previousKey = previous?.noteKey
        val needsNewKey = card.noteKey.isBlank() || (previous != null && (wasAdded(previous) || cardStatus != null))
        val edited = if (needsNewKey) card.copy(noteKey = java.util.UUID.randomUUID().toString()) else card
        if (readingKey == previousKey) {
            readingKey = edited.noteKey; readingPhrase = edited.word
            readingEncoded = DraftStorage.encode(listOf(edited))
        }
        recentGenerationCards = recentGenerationCards.map { if (it.noteKey == previousKey) edited else it }
        draft = edited
        if (needsNewKey) cardStatus = null
        return edited
    }

    fun queueImage(card: CardDraft, selected: com.tim.d2a.data.ImageModel, prompt: String) {
        val text = card.copy(noteKey = card.noteKey.ifBlank { java.util.UUID.randomUUID().toString() })
        val request = SavedGenerationRequest(text.word, text.context, lookupDirection, model,
            targetLanguage, selected.id, true, draftKey = text.noteKey, autoResume = true,
            imageOnly = true, imagePrompt = prompt)
        savingNewPhrase = true
        scope.launch {
            try {
                if (persistSettings) generationStore.addImage(request, text)
                draft = text
                cardStatus = "Image queued. It will resume automatically when connected."
                enqueueCard(request, fresh = false)
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) { cardStatus = error.message ?: "Could not save the image request." }
            finally { savingNewPhrase = false }
        }
    }

    fun openDraft(card: CardDraft) {
        val previous = draft
        archivedDrafts = archivedDrafts.filterNot { it.noteKey == card.noteKey }
        if (previous != null && previous.noteKey != card.noteKey && !wasAdded(previous)) {
            archivedDrafts = archivedDrafts + previous
        }
        draft = card
        cardStatus = null
        editorVersion++
        keepCapturing = false
        screen = AppScreen.CARD_EDITOR
    }

    if (showDrafts) AlertDialog(
        onDismissRequest = { showDrafts = false },
        title = { Text("Unfinished drafts") },
        text = { LazyColumn { itemsIndexed(archivedDrafts) { index, card ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    if (canReview) openDraft(card)
                    showDrafts = false
                }, enabled = canReview, modifier = Modifier.weight(1f)) { Text(card.word) }
                IconButton(
                    enabled = canReview,
                    onClick = {
                        val deleted = archivedDrafts[index]
                        archivedDrafts = archivedDrafts.filterIndexed { i, _ -> i != index }
                        recentGenerationCards = recentGenerationCards.filterNot { it.noteKey == deleted.noteKey }
                        if (readingKey == deleted.noteKey) clearReadingSelection()
                    },
                ) { Icon(Icons.Default.Delete, "Delete draft") }
            }
        } } },
        confirmButton = { TextButton(onClick = { showDrafts = false }) { Text("Close") } },
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        AnimatedContent(
            // A restored Review route may outlive its draft. Render the real Lookup route,
            // including its actions, rather than a second form with placeholder callbacks.
            targetState = if (screen == AppScreen.CARD_EDITOR && draft == null) AppScreen.LOOKUP else screen,
            // Scaffold already reserves safe drawing space, including the IME.
            // Mark it consumed so child imePadding does not reserve it again.
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen",
        ) { target ->
            when (target) {
                AppScreen.LOOKUP -> LookupScreen(
                    lookupDirection = lookupDirection,
                    onDirectionChange = { lookupDirection = it; lookup = lookup.copy(query = "", entries = emptyList()); statusMessage = null },
                    queryInput = queryInput,
                    contextInput = contextInput,
                    contextExpanded = contextExpanded,
                    onContextExpandedChange = { contextExpanded = it },
                    dictionaryInfo = dictionaryInfo,
                    result = lookup,
                    pendingPhrases = savedRequests.filter { it.id in generation.scheduledSavedIds || it.id == backgroundGeneration?.id },
                    pendingText = readingCard,
                    referenceEntries = remember(readingReferences) { LookupReferences.decode(readingReferences) },
                    recentCards = (listOfNotNull(draft) + archivedDrafts + recentGenerationCards + savedDrafts.map { card ->
                        card.copy(noteKey = "added:" + java.util.UUID.nameUUIDFromBytes(
                            DraftStorage.encode(listOf(card)).toByteArray(Charsets.UTF_8)))
                    }).distinctBy { it.copy(noteKey = "") },
                    wasCardAdded = ::wasAdded,
                    onSelectCard = { card ->
                        clearReadingSelection()
                        readingKey = card.noteKey; readingPhrase = card.word
                        readingReferences = "[]"
                        readingEncoded = DraftStorage.encode(listOf(card))
                        scope.launch {
                            try {
                                val found = withContext(Dispatchers.IO) { dictionary.lookup(card.word, direction = LookupDirection.SPANISH_TO_ENGLISH) }
                                if (readingKey == card.noteKey) readingReferences = LookupReferences.encode(found.entries)
                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                            catch (error: Exception) { statusMessage = error.message ?: "Could not load dictionary references." }
                        }
                    },
                    readingKey = readingKey,
                    readingPhrase = readingPhrase,
                    readingAdded = readingCard?.let(::wasAdded) == true,
                    onNextWord = { clearInputAndReading() },
                    onSelectPhrase = { request ->
                        clearReadingSelection()
                        readingKey = request.draftKey; readingPhrase = request.query
                        readingReferences = LookupReferences.encode(
                            generation.result?.takeIf { it.draft.noteKey == request.draftKey }?.lookup?.entries
                                ?: listOfNotNull(request.entry))
                        val card = generation.result?.draft?.takeIf { it.noteKey == request.draftKey }
                            ?: (listOfNotNull(draft) + archivedDrafts).firstOrNull { it.noteKey == request.draftKey }
                        readingEncoded = DraftStorage.encode(listOfNotNull(card))
                    },
                    onOpenReading = ::openDraft,
                    isAdding = isSaving,
                    onAddReading = { readingCard?.let { card ->
                        val deck = selectedDeck
                        if (deck == null) statusMessage = "Choose an AnkiDroid deck in Settings first."
                        else scope.launch {
                            reviewState.export(deck, card) {
                                if (persistSettings) scope.launch {
                                    try { generationStore.markExported(card) }
                                    catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                    catch (error: Exception) { persistenceError = error.message ?: "Could not save exported card status." }
                                }
                                if (draft?.noteKey == card.noteKey) draft = null
                                advanceReading(card.noteKey)
                                statusMessage = "Added ${card.word} to ${deck.name}"
                            }
                            cardStatus?.let { statusMessage = it }
                        }
                    } },
                    onRejectReading = { readingCard?.let { card -> scope.launch {
                        try {
                            generationStore.discardDraft(card.noteKey)
                            recentGenerationCards = recentGenerationCards.filterNot { it.noteKey == card.noteKey }
                            if (draft?.noteKey == card.noteKey) draft = null
                            archivedDrafts = archivedDrafts.filterNot { it.noteKey == card.noteKey }
                            readingKey = ""; readingEncoded = "[]"; readingPhrase = ""
                        } catch (error: Exception) { statusMessage = error.message }
                    } } },
                    onPhraseDecision = { request, add -> scope.launch {
                        try {
                            val deck = selectedDeck
                            if (add && deck == null) {
                                statusMessage = "Choose an AnkiDroid deck in Settings first."
                            } else {
                                generationStore.chooseDeck(request.id, if (add) deck?.id else null)
                                if (add && readingKey == request.draftKey) {
                                    advanceReading(request.draftKey)
                                    statusMessage = "${request.query} will be added to Anki when ready."
                                }
                            }
                        } catch (error: Exception) { statusMessage = error.message }
                    } },
                    onRejectPhrase = { request -> scope.launch {
                        try {
                            generationStore.reject(request.id)
                            com.tim.d2a.CardGenerationService.reject(context, request.id)
                            com.tim.d2a.DeferredGenerationWorker.cancel(context, request.id)
                            if (draft?.noteKey == request.draftKey) draft = null
                            archivedDrafts = archivedDrafts.filterNot { it.noteKey == request.draftKey }
                            if (readingKey == request.draftKey) { readingKey = ""; readingEncoded = "[]"; readingPhrase = "" }
                        } catch (error: Exception) { statusMessage = error.message }
                    } },
                    isGenerating = isGenerating,
                    isQueueing = savingNewPhrase || generation.cancelling,
                    recoveryEnabled = !isQueueing && !generation.cancelling,
                    canReview = canReview,
                    isConnecting = checkingSavedKey,
                    editingSavedPhrase = editingRequestId != null,
                    onCancelEditing = {
                        editingRequestId = null
                        query = ""
                        contextText = ""
                        lookup = LookupResult("", emptyList(), "", dictionaryInfo.name)
                        statusMessage = "Your original phrase is still saved."
                    },
                    queueError = queueLoadError,
                    onRetryQueue = { queueReadAttempt++ },
                    savedRequests = recoverableRequests,
                    onResumeRequest = ::resumeRequest,
                    onResumeWaiting = { recoverableRequests.filter { it.stage == GenerationStage.WAITING }.forEach(::resumeRequest) },
                    onDiscardRequest = { request -> scope.launch {
                        try {
                            generationStore.discard(request.id)
                            com.tim.d2a.DeferredGenerationWorker.cancel(context, request.id)
                        }
                        catch (error: Exception) { statusMessage = error.message ?: "Could not discard this phrase." }
                    } },
                    onEditRequest = { request ->
                        if (request.imageOnly) scope.launch {
                            try {
                                generationStore.discard(request.id)
                                com.tim.d2a.DeferredGenerationWorker.cancel(context, request.id)
                                generationStore.draftFor(request.draftKey)?.let(::openDraft)
                                cardStatus = "Choose an image model or visual direction, then generate again."
                            } catch (error: Exception) { statusMessage = error.message }
                        } else {
                            editingRequestId = request.id
                            query = request.query; contextText = request.context; lookupDirection = request.direction
                            lookup = LookupResult("", emptyList(), "", dictionaryInfo.name)
                            contextExpanded = request.context.isNotBlank()
                            statusMessage = "Editing your saved phrase. Submit to replace it, or cancel to keep the original."
                        }
                    },
                    queueSummary = if (isGenerating) "Generating ${backgroundGeneration?.query ?: generation.activePhrase.ifBlank { "card" }} · ${generation.queued.size} waiting" else null,
                    statusMessage = persistenceError ?: statusMessage,
                    onSettings = { screen = AppScreen.SETTINGS },
                    draftWord = firstDraft?.word,
                    onResumeDraft = { if (canReview) firstDraft?.let(::openDraft) },
                    onLookup = ::lookupWord,
                    aiConnected = aiConnected,
                    onDrafts = { showDrafts = true },
                    draftCount = archivedDrafts.size,
                    onCancelGeneration = {
                        com.tim.d2a.CardGenerationService.cancel(context)
                        scope.launch {
                            try {
                                generationStore.cancelWaiting()
                                com.tim.d2a.DeferredGenerationWorker.cancel(context)
                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                            catch (error: Exception) { statusMessage = error.message ?: "Could not cancel waiting phrases." }
                        }
                    },
                    onGenerate = ::generateCard,
                    autoGenerateImages = autoGenerateImages,
                    onAutoGenerateImages = { autoGenerateImages = it; saveSetting("auto_generate_images", it.toString()) },
                )

                AppScreen.CARD_EDITOR -> draft?.let { current ->
                    val nextDraft = reviewableDrafts.firstOrNull { it.copy(noteKey = "") != current.copy(noteKey = "") }
                    androidx.compose.runtime.key(editorVersion) {
                        CardEditorScreen(
                            draft = current,
                            hasNextDraft = nextDraft != null,
                            imageService = imageService,
                            isGenerating = isGenerating || savingNewPhrase,
                            onGenerateImage = ::queueImage,
                            apiKey = apiKey, imageModel = imageModel, imageSort = imageSort,
                            onImageModel = { imageModel = it; saveSetting("image_model", it) },
                            onImageSort = { imageSort = it; saveSetting("image_sort", it) },
                            isSaving = isSaving,
                            alreadyAdded = wasAdded(current),
                            decks = decks,
                            selectedDeck = selectedDeck,
                            missingDeck = selectedDeckId != null && selectedDeck == null,
                            loadingDecks = loadingDecks,
                            deckError = deckError,
                            onSelectDeck = selectDeck,
                            onRefreshDecks = { deckRefresh += 1 },
                            onGrantAnki = { permissionLauncher.launch(ANKI_PERMISSION) },
                            needsAnkiPermission = ankiInstalled && !ankiHasPermission,
                            onAnkiSettings = { screen = AppScreen.SETTINGS },
                            statusMessage = persistenceError ?: cardStatus,
                            onBack = { navigateBack() },
                            onDraftChange = { editDraft(it) },
                            onReject = {
                                if (!canReview || wasAdded(current)) return@CardEditorScreen
                                // Clear first so opening the next draft cannot archive the rejected card.
                                archivedDrafts = archivedDrafts.filterNot {
                                    it.noteKey == current.noteKey || it.copy(noteKey = "") == current.copy(noteKey = "")
                                }
                                if (readingKey == current.noteKey) { readingKey = ""; readingEncoded = "[]"; readingPhrase = "" }
                                recentGenerationCards = recentGenerationCards.filterNot { it.noteKey == current.noteKey }
                                draft = null
                                cardStatus = null
                                if (nextDraft != null) openDraft(nextDraft)
                                else screen = AppScreen.LOOKUP
                                statusMessage = "Rejected ${current.word}"
                            },
                            onSave = { submitted ->
                                // Read the form directly at submission, even if its observer has
                                // not yet published the final keystroke to durable draft storage.
                                val current = if (submitted != draft) editDraft(submitted) else submitted
                                val chosenDeck = selectedDeck
                                if (chosenDeck == null || isSaving || wasAdded(current)) return@CardEditorScreen
                                scope.launch {
                                    reviewState.export(chosenDeck, current) {
                                        if (persistSettings) scope.launch {
                                            try { generationStore.markExported(current) }
                                            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                            catch (error: Exception) { persistenceError = error.message ?: "Could not save exported card status." }
                                        }
                                        if (nextDraft != null && screen == AppScreen.CARD_EDITOR && draft == current) {
                                            openDraft(nextDraft)
                                            cardStatus = "Added ${current.word} to ${chosenDeck.name}"
                                        } else if (screen == AppScreen.CARD_EDITOR && draft == current) {
                                            draft = null
                                            advanceReading(current.noteKey)
                                            screen = AppScreen.LOOKUP
                                            statusMessage = "Added ${current.word} to ${chosenDeck.name}"
                                        }
                                        if (readingKey == current.noteKey) advanceReading(current.noteKey)
                                    }
                                }
                            },
                        )
                    }
                }

                AppScreen.SETTINGS -> SettingsScreen(
                    dictionaryInfo = dictionaryInfo,
                    importedDictionaries = importedDictionaries,
                    openRouter = openRouter,
                    apiKeyInput = apiKeyInput,
                    model = model,
                    languageInput = languageInput,
                    decks = decks,
                    selectedDeck = selectedDeck,
                    missingDeck = selectedDeckId != null && selectedDeck == null,
                    loadingDecks = loadingDecks,
                    deckError = deckError,
                    onSelectDeck = selectDeck,
                    onRefreshDecks = { deckRefresh += 1 },
                    isUpdatingTemplates = isUpdatingTemplates,
                    onUpdateTemplates = {
                        if (!isUpdatingTemplates) {
                            isUpdatingTemplates = true
                            scope.launch {
                                try {
                                    anki.updateStudyTemplates()
                                    statusMessage = "Updated the v2 card layout. Existing note content and review progress are preserved."
                                } catch (error: Exception) {
                                    if (error is kotlinx.coroutines.CancellationException) throw error
                                    statusMessage = error.message ?: "Could not update the card layout."
                                } finally {
                                    isUpdatingTemplates = false
                                }
                            }
                        }
                    },
                    ankiInstalled = ankiInstalled,
                    ankiHasPermission = ankiHasPermission,
                    statusMessage = persistenceError ?: statusMessage,
                    importProgress = importProgress,
                    onBack = { navigateBack() },
                    onKeyValidated = { key -> if (apiKey == key) aiConnection.validatedKey = key },
                    aiConnected = aiConnected,
                    onModelChange = { model = it; saveSetting(KEY_MODEL, it) },
                    onImportDictionary = {
                        if (dictionaryPickerOverride != null) {
                            dictionaryPickerOverride { uri -> importDictionary(uri, persistPermission = false) }
                        } else {
                            dictionaryPickerLauncher.launch(arrayOf("application/octet-stream", "*/*"))
                        }
                    },
                    onRenameDictionary = ::renameDictionary,
                    onRemoveDictionary = ::removeDictionary,
                    onDictionaryDirection = { info, direction -> scope.launch {
                        try {
                            withContext(Dispatchers.IO) { dictionary.setDirection(info.uri.orEmpty(), direction) }
                            importedDictionaries = withContext(Dispatchers.IO) { dictionary.importedInfos() }
                            lookup = lookup.copy(query = "", entries = emptyList())
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (error: Exception) { statusMessage = error.message ?: "Could not update dictionary direction." }
                    } },
                    onPreviewDictionary = { info -> withContext(Dispatchers.IO) { dictionary.preview(info.uri.orEmpty()) } },
                    onGrantAnki = { permissionLauncher.launch(ANKI_PERMISSION) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookupScreen(
    lookupDirection: LookupDirection,
    onDirectionChange: (LookupDirection) -> Unit,
    queryInput: TextFieldState,
    contextInput: TextFieldState,
    contextExpanded: Boolean,
    onContextExpandedChange: (Boolean) -> Unit,
    dictionaryInfo: DictionaryInfo,
    result: LookupResult,
    isGenerating: Boolean,
    statusMessage: String?,
    onSettings: () -> Unit,
    onLookup: () -> Unit,
    onGenerate: () -> Unit,
    draftWord: String? = null,
    onResumeDraft: () -> Unit = {},
    aiConnected: Boolean = true,
    onDrafts: () -> Unit = {},
    draftCount: Int = 0,
    isQueueing: Boolean = false,
    recoveryEnabled: Boolean = true,
    canReview: Boolean = true,
    isConnecting: Boolean = false,
    editingSavedPhrase: Boolean = false,
    onCancelEditing: () -> Unit = {},
    savedRequests: List<SavedGenerationRequest> = emptyList(),
    queueError: String? = null,
    onRetryQueue: () -> Unit = {},
    onResumeRequest: (SavedGenerationRequest) -> Unit = {},
    onResumeWaiting: () -> Unit = {},
    onDiscardRequest: (SavedGenerationRequest) -> Unit = {},
    onEditRequest: (SavedGenerationRequest) -> Unit = {},
    queueSummary: String? = null,
    onCancelGeneration: () -> Unit = {},
    pendingPhrases: List<SavedGenerationRequest> = emptyList(),
    pendingText: CardDraft? = null,
    referenceEntries: List<DictionaryEntry> = emptyList(),
    recentCards: List<CardDraft> = emptyList(),
    wasCardAdded: (CardDraft) -> Boolean = { false },
    isAdding: Boolean = false,
    onAddReading: () -> Unit = {},
    onSelectCard: (CardDraft) -> Unit = {},
    readingKey: String = "",
    readingPhrase: String = "",
    readingAdded: Boolean = false,
    onNextWord: () -> Unit = {},
    onSelectPhrase: (SavedGenerationRequest) -> Unit = {},
    onOpenReading: (CardDraft) -> Unit = {},
    onRejectReading: () -> Unit = {},
    onPhraseDecision: (SavedGenerationRequest, Boolean) -> Unit = { _, _ -> },
    onRejectPhrase: (SavedGenerationRequest) -> Unit = {},
    autoGenerateImages: Boolean = true,
    onAutoGenerateImages: (Boolean) -> Unit = {},
) {
    val wordListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val wordListScope = rememberCoroutineScope()
    var query by queryInput
    var contextText by contextInput
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var showAddedWords by rememberSaveable { mutableStateOf(false) }
    val dictionaryEntries = if (query.isNotBlank()) result.entries else referenceEntries
    val dictionaryQuery = if (query.isNotBlank()) result.query else readingPhrase
    var showDictionary by rememberSaveable(dictionaryQuery) { mutableStateOf(false) }
    var showImage by rememberSaveable(readingKey) { mutableStateOf(false) }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val activeRequest = pendingPhrases.firstOrNull { it.draftKey == readingKey }
    val queuedDraftKeys = (pendingPhrases + savedRequests).map { it.draftKey }.toSet()
    fun revealSelectedWord() {
        wordListScope.launch {
            var index = 0
            if (query.isBlank() && readingKey.isBlank() && contextText.isBlank()) index += 1
            index += 1 // phrase-input
            if (dictionaryQuery.isNotBlank() && dictionaryEntries.isNotEmpty()) index += 1
            if (showDictionary) index += dictionaryEntries.size
            if (query.isNotBlank() && result.query.isNotBlank() && dictionaryEntries.isEmpty()) index += 1
            wordListState.animateScrollToItem(index)
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text("dict·anki", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("lookup-screen-list"),
            state = wordListState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (query.isBlank() && readingKey.isBlank() && contextText.isBlank()) item(key = "lookup-welcome") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("What did you discover?", style = MaterialTheme.typography.headlineSmall)
                    Text("Look up a word offline, or turn a phrase into an Anki card. Add context for a more precise meaning.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item(key = "phrase-input") {
                LookupPanel {
                    LookupSectionLabel("LOOK UP A WORD", Icons.Default.Search)
                    FormTextField(
                        state = queryInput,
                        modifier = Modifier.fillMaxWidth().then(Modifier.focusRequester(focusRequester)),
                        singleLine = true, label = { Text("Word or phrase") },
                        trailingIcon = { if (query.isNotBlank()) IconButton(onClick = {
                            query = ""
                        }) { Icon(Icons.Default.Close, "Clear word or phrase") } },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = { onLookup(); keyboard?.hide() },
                    )
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            onDirectionChange(
                                if (lookupDirection == LookupDirection.SPANISH_TO_ENGLISH) LookupDirection.ENGLISH_TO_SPANISH
                                else LookupDirection.SPANISH_TO_ENGLISH,
                            )
                        }) { Text(lookupDirection.label) }
                        TextButton(onClick = { onContextExpandedChange(!contextExpanded) }) {
                            Text(if (contextText.isBlank()) "+ Context" else "Context included")
                        }
                        TextButton(onClick = { showOptions = !showOptions }) { Text("Options") }
                    }
                    if (contextExpanded) {
                        if (contextText.isNotBlank()) {
                            ContextWordPicker(
                                contextText = contextText,
                                selectedQuery = query,
                                onSelectPhrase = { query = it },
                            )
                        }
                        FormTextField(
                            state = contextInput,
                            modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
                            label = { Text("Where did you hear it?") },
                            trailingIcon = {
                                if (contextText.isNotBlank()) IconButton(onClick = { contextText = "" }) {
                                    Icon(Icons.Default.Close, "Clear context")
                                }
                            },
                        )
                        val selected = contextText.substring(contextInput.selection.min, contextInput.selection.max).trim()
                        TextButton(onClick = { query = selected }, enabled = selected.isNotBlank(),
                            modifier = Modifier.testTag("use-selected-phrase")) { Text("Use selected phrase") }
                    }
                }
            }
            if (dictionaryQuery.isNotBlank() && dictionaryEntries.isNotEmpty()) item(key = "dictionary:${dictionaryQuery}") {
                LookupPanel {
                    val entry = dictionaryEntries.first()
                    LookupSectionLabel("Dictionary · ${entry.headword}", Icons.AutoMirrored.Filled.MenuBook)
                    if (entry.headword != dictionaryQuery) Text("Related headword for “${dictionaryQuery}”", style = MaterialTheme.typography.bodySmall)
                    if (!showDictionary) Text(entry.definition, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    TextButton(onClick = { showDictionary = !showDictionary }) {
                        Text(if (showDictionary) "Hide dictionary entries" else "Full dictionary entry · ${dictionaryEntries.size}")
                    }
                }
            }
            if (showDictionary) itemsIndexed(dictionaryEntries, key = { index, _ -> "dictionary-entry:$dictionaryQuery:$index" }) { index, entry ->
                var expanded by rememberSaveable(dictionaryQuery, entry.source, entry.headword, index) { mutableStateOf(index == 0) }
                DefinitionCard(entry = entry, expanded = expanded, onExpandedChange = { expanded = !expanded }, index = index)
            }
            if (query.isNotBlank() && result.query.isNotBlank() && dictionaryEntries.isEmpty()) item {
                Text("No dictionary match. Generate meaning and context with AI.")
            }
            // Stable key and ownership: queue completion only changes status, never removes this item.
            if (readingKey.isNotBlank()) item(key = "reading:$readingKey") {
                LookupPanel(Modifier.testTag("reading-result"), prominent = true) {
                    LookupSectionLabel("YOUR STUDY CARD", Icons.Default.AutoAwesome)
                    Text(readingPhrase, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary)
                    if (pendingText != null) {
                        Text(pendingText.meaning, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
                        ReadingContext(pendingText.context, pendingText.translation)
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { WordStatusBadge(when {
                                readingAdded -> "Added to Anki"
                                activeRequest?.stage == GenerationStage.ADDING -> "Adding to Anki…"
                                pendingText.imageFilename.isNotBlank() && activeRequest == null -> "Ready to add · Image ready"
                                activeRequest?.stage == GenerationStage.TEXT_READY && activeRequest.autoImages -> "Image generating…"
                                activeRequest != null -> "Finishing card…"
                                else -> "Ready to add"
                            }, added = readingAdded) }
                            if (pendingText.imageFilename.isNotBlank()) TextButton(onClick = { showImage = !showImage }) {
                                Text(if (showImage) "Hide image" else "View image")
                            }
                        }
                        if (showImage) ReadingImage(pendingText.imageFilename)
                        TextButton(onClick = { onOpenReading(pendingText) }, enabled = canReview) { Text("More examples · Edit card") }
                    } else {
                        Text(when {
                            activeRequest?.stage == GenerationStage.WAITING -> "Waiting in queue"
                            activeRequest == null && !isGenerating && !isQueueing -> "Generation stopped. Check your words below."
                            else -> "Generating meaning and context…"
                        })
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    OutlinedButton(onClick = { onNextWord(); focusRequester.requestFocus(); keyboard?.show() }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Enter another word")
                    }
                }
            }
            if (statusMessage != null) item { StatusBanner(statusMessage) }
            if (queueError != null) item {
                Text(queueError, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRetryQueue) { Text("Retry loading saved phrases") }
            }
            if (draftWord != null) item {
                TextButton(onClick = onResumeDraft, enabled = canReview, modifier = Modifier.testTag("resume-draft")) {
                    Text("Continue draft: $draftWord")
                }
            }
            if (draftCount > 0) item { TextButton(onClick = onDrafts, enabled = canReview) { Text("Other drafts · $draftCount") } }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Your words", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val count = (pendingPhrases + savedRequests).distinctBy { it.id }.size + recentCards.count { card -> card.noteKey !in queuedDraftKeys }
                    WordStatusBadge(count.toString())
                }
            }
            if (savedRequests.isNotEmpty()) item {
                GenerationRecoveryControls(savedRequests, enabled = recoveryEnabled,
                    onResumeWaiting = { onResumeWaiting() },
                    onResume = { onResumeRequest(it) },
                    onDiscard = onDiscardRequest, onEdit = { onEditRequest(it) })
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !showAddedWords, onClick = { showAddedWords = false }, label = { Text("Needs attention") })
                    FilterChip(selected = showAddedWords, onClick = { showAddedWords = true }, label = { Text("Added to Anki") }, modifier = Modifier.testTag("show-added-words"))
                }
            }
            if (isGenerating) item { Text(queueSummary ?: "Generating cards…", Modifier.testTag("generation-queue")) }
            items(if (showAddedWords) emptyList() else (pendingPhrases + savedRequests).distinctBy { it.id }, key = { it.id }) { request ->
                WordQueueCard(
                    word = request.query,
                    status = when (request.stage) {
                        GenerationStage.WAITING -> "Waiting"
                        GenerationStage.ACTIVE -> "Generating"
                        GenerationStage.TEXT_READY -> "Finishing image"
                        GenerationStage.ADDING -> "Adding to Anki"
                        GenerationStage.INTERRUPTED -> "Interrupted"
                        GenerationStage.FAILED -> "Failed"
                    },
                    selected = request.draftKey == readingKey,
                    error = request.stage in setOf(GenerationStage.INTERRUPTED, GenerationStage.FAILED),
                    detail = if (request.addToDeck != null) "Will add to Anki" else "Needs review",
                    onClick = { onSelectPhrase(request); revealSelectedWord() },
                )
            }
            val visibleRecentCards = recentCards.filter { card -> wasCardAdded(card) == showAddedWords && card.noteKey !in queuedDraftKeys }
            items(visibleRecentCards, key = { "ready:${it.noteKey}" }) { card ->
                WordQueueCard(word = card.word, status = if (wasCardAdded(card)) "Added to Anki" else "Ready to add",
                    selected = card.noteKey == readingKey, added = wasCardAdded(card), onClick = { onSelectCard(card); revealSelectedWord() })
            }
            if (!showAddedWords && !isGenerating && savedRequests.isEmpty()) item { Text("No pending generations") }
            if (showAddedWords && visibleRecentCards.isEmpty()) item { Text("No words added yet") }
            if (isGenerating || savedRequests.any { it.stage == GenerationStage.WAITING && it.autoResume }) item { TextButton(onClick = onCancelGeneration, enabled = !isQueueing) { Text("Cancel all pending generations") } }
            if (!aiConnected) item { TextButton(onClick = onSettings) { Text("Connect AI · dictionary works offline") } }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (query.isNotBlank() || readingKey.isBlank()) Button(
                    onClick = { keyboard?.hide(); onGenerate() }, enabled = query.isNotBlank() && !isQueueing,
                    modifier = Modifier.fillMaxWidth().testTag("generate-card"),
                ) { Text(if (isQueueing) "Saving phrase…" else if (isConnecting) "Reconnecting AI…" else "Generate meaning & card") }
                if (activeRequest != null) {
                    Text(if (activeRequest.addToDeck != null) "Will add to Anki when ready" else "Saved for review before adding", style = MaterialTheme.typography.bodySmall)
                    if (activeRequest.stage != GenerationStage.ADDING) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { onPhraseDecision(activeRequest, true) }, enabled = activeRequest.addToDeck == null) { Text("Add when ready") }
                        TextButton(onClick = { onPhraseDecision(activeRequest, false) }, enabled = activeRequest.addToDeck != null) { Text("Review later") }
                        TextButton(onClick = { onRejectPhrase(activeRequest) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Reject") }
                    }
                } else if (pendingText != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { onOpenReading(pendingText) }, enabled = canReview) { Text(if (readingAdded) "View card" else "Review & edit card") }
                        if (!readingAdded) {
                            Button(onClick = onAddReading, enabled = !isAdding) { Text(if (isAdding) "Adding to Anki…" else "Add to Anki") }
                            TextButton(onClick = onRejectReading, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Reject") }
                        }
                    }
                }
            }
        }
    }
    if (showOptions) AlertDialog(
        onDismissRequest = { showOptions = false }, title = { Text("Lookup options") },
        text = { Column {
            LookupDirection.entries.forEach { direction ->
                FilterChip(selected = lookupDirection == direction, onClick = { onDirectionChange(direction) },
                    label = { Text(direction.label) }, modifier = Modifier.testTag("lookup-direction:${direction.name}"))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Generate images automatically", Modifier.weight(1f))
                Switch(autoGenerateImages, onAutoGenerateImages, modifier = Modifier.testTag("auto-generate-images"))
            }
            Text("Images use your saved model and cost extra.", style = MaterialTheme.typography.bodySmall)
            if (editingSavedPhrase) TextButton(onClick = { onCancelEditing(); showOptions = false }) { Text("Cancel editing saved phrase") }
        } }, confirmButton = { TextButton(onClick = { showOptions = false }) { Text("Done") } },
    )


}

@Composable
private fun CardEditorScreen(
    draft: CardDraft,
    hasNextDraft: Boolean,
    imageService: com.tim.d2a.data.FlashcardImageService?,
    isGenerating: Boolean,
    onGenerateImage: (CardDraft, com.tim.d2a.data.ImageModel, String) -> Unit,
    apiKey: String,
    imageModel: String,
    imageSort: String,
    onImageModel: (String) -> Unit,
    onImageSort: (String) -> Unit,
    isSaving: Boolean,
    alreadyAdded: Boolean,
    decks: List<AnkiDeck>,
    selectedDeck: AnkiDeck?,
    missingDeck: Boolean,
    loadingDecks: Boolean,
    deckError: String?,
    onSelectDeck: (AnkiDeck) -> Unit,
    onRefreshDecks: () -> Unit,
    onGrantAnki: () -> Unit,
    needsAnkiPermission: Boolean,
    onAnkiSettings: () -> Unit,
    statusMessage: String?,
    onBack: () -> Unit,
    onDraftChange: (CardDraft) -> Unit,
    onSave: (CardDraft) -> Unit,
    onReject: () -> Unit,
) {
    val fields = rememberSaveable(saver = CardTextForm.saver(draft, processSessionId)) { CardTextForm(draft) }
    val latestDraft by androidx.compose.runtime.rememberUpdatedState(draft)
    val latestChange by androidx.compose.runtime.rememberUpdatedState(onDraftChange)
    var confirmReject by rememberSaveable { mutableStateOf(false) }
    BackHandler {
        val edited = fields.applyTo(latestDraft)
        if (edited != latestDraft) latestChange(edited)
        onBack()
    }
    LaunchedEffect(fields) {
        snapshotFlow { fields.applyTo(latestDraft) }.collect { edited ->
            if (edited != latestDraft) latestChange(edited)
        }
    }
    val editedDraft = fields.applyTo(draft)
    val imageControls = rememberImageControls(editedDraft, apiKey, imageModel, imageSort, !isSaving, onImageModel, onImageSort, onDraftChange, imageService, isGenerating, onGenerateImage)
    val validationError = when {
        editedDraft.word.isBlank() -> "Enter a Spanish word or phrase."
        editedDraft.meaning.isBlank() -> "Enter the English meaning."
        else -> AnkiStudyNoteSpec.validationError(editedDraft)
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalEditorEnabled provides (!isSaving && !isGenerating)) {
    Scaffold(
        topBar = {
            AppTopBar(
                title = "Review card",
                subtitle = "AI-generated · always editable",
                leading = { IconButton(onClick = {
                    val edited = fields.applyTo(latestDraft)
                    if (edited != latestDraft) latestChange(edited)
                    onBack()
                }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        bottomBar = {
            Surface(shadowElevation = 10.dp, tonalElevation = 4.dp) {
                Column(Modifier.imePadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    if (statusMessage != null) StatusBanner(statusMessage)
                    if (alreadyAdded) Text("This card is already saved. Edits create a new note.",
                        style = MaterialTheme.typography.bodySmall)
                    if (isSaving) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (validationError != null) {
                        Text(validationError, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("save-validation-error"))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Production card", style = MaterialTheme.typography.labelMedium)
                            Switch(
                                checked = editedDraft.includeProduction,
                                onCheckedChange = { onDraftChange(editedDraft.copy(includeProduction = it)) },
                                enabled = !isSaving && !isGenerating,
                                modifier = Modifier.testTag("include-production-switch"),
                            )
                        }
                        Button(
                            onClick = { onSave(fields.applyTo(latestDraft)) },
                            enabled = !alreadyAdded && !isSaving && !imageControls.isGenerating && !loadingDecks && selectedDeck != null && validationError == null,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("add-to-anki"),
                            shape = RoundedCornerShape(15.dp),
                        ) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text(when { alreadyAdded -> "Added to AnkiDroid"; isSaving -> "Adding to AnkiDroid…"; hasNextDraft -> "Add to AnkiDroid & review next"; else -> "Add to AnkiDroid" }, fontWeight = FontWeight.Bold)
                        }
                        if (!alreadyAdded) TextButton(
                            onClick = { confirmReject = true },
                            enabled = !isSaving && !imageControls.isGenerating,
                            modifier = Modifier.fillMaxWidth().testTag("reject-word"),
                        ) {
                            Text("Reject word", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets.navigationBars,
    ) { padding ->
        if (confirmReject) AlertDialog(
            onDismissRequest = { confirmReject = false },
            title = { Text("Reject this word?") },
            text = { Text("This discards the generated draft and cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { confirmReject = false; onReject() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm-reject-word"),
                ) { Text("Reject") }
            },
            dismissButton = { TextButton(onClick = { confirmReject = false }) { Text("Cancel") } },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().testTag("card-editor-screen-list"),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                DeckPicker(decks, selectedDeck, missingDeck, loadingDecks, deckError,
                    enabled = !isSaving, onSelectDeck = onSelectDeck, onRefreshDecks = onRefreshDecks)
                if (needsAnkiPermission) TextButton(onClick = onGrantAnki) { Text("Allow AnkiDroid access") }
                if (deckError != null) TextButton(onClick = onAnkiSettings) { Text("AnkiDroid setup") }
            }
            item { CardPreview(editedDraft) }
            item { imageControls.content() }
            item { EditorField("Explanation", fields.explanation, minLines = 2) }
            item {
                var showFields by remember { mutableStateOf(false) }
                TextButton(onClick = { showFields = !showFields }, modifier = Modifier.testTag("preview-fields")) {
                    Text(if (showFields) "Hide card fields" else "Preview card fields")
                }
                if (showFields) Column(Modifier.testTag("card-fields-preview"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val savedFields = runCatching { AnkiStudyNoteSpec.buildFields(editedDraft) }.getOrNull()
                    if (savedFields == null) Text(AnkiStudyNoteSpec.validationError(editedDraft).orEmpty())
                    else AnkiStudyNoteSpec.fields.zip(savedFields).forEach { (name, value) -> Text("$name: $value") }
                }
            }
            item {
                SectionTitle("Recognition card", "The Spanish phrase becomes its English meaning when you flip.")
            }
            item {
                EditorField("Spanish word or phrase", fields.word, testTag = "spanish-word-field")
                Text("Changing the expression also requires updating it in every example below.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                EditorField("Meaning", fields.meaning, minLines = 2)
            }
            item {
                EditorField("Translation", fields.translation, placeholder = "Optional full-sentence translation", minLines = 2)
            }
            item {
                EditorField("Spanish recognition sentence · mark the phrase with [[…]]", fields.context, minLines = 2, testTag = "recognition-context-field")
            }
            if (editedDraft.recognitionAlternatives.isNotEmpty()) item {
                ContextAlternativesEditor("Other recognition examples", fields.recognitionAlternatives)
            }
            item {
                EditorField("Dictionary notes", fields.definitions, minLines = 3, testTag = "dictionary-notes-field")
            }
            if (editedDraft.includeProduction) {
                item { EditorField("Spanish production sentence · mark the phrase with [[…]]", fields.productionContext, minLines = 2, testTag = "production-context-field") }
                item { EditorField("Production sentence translation", fields.productionTranslation, minLines = 2) }
                if (editedDraft.productionAlternatives.isNotEmpty()) item {
                    ContextAlternativesEditor("Other production examples", fields.productionAlternatives)
                }
                item {
                    var expanded by remember { mutableStateOf(true) }
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide English cue" else "Edit English cue") }
                    if (expanded) EditorField("English cue · mark the phrase with [[…]]", fields.productionPrompt, minLines = 2)
                }
            }
            item { EditorField("Tags", fields.tags, placeholder = "language, tv-show, phrase", minLines = 1) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text("Review before sending. Your card is only written to AnkiDroid after you tap the button.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(
    dictionaryInfo: DictionaryInfo,
    importedDictionaries: List<DictionaryInfo>,
    openRouter: OpenRouterService,
    apiKeyInput: TextFieldState,
    model: String,
    languageInput: TextFieldState,
    decks: List<AnkiDeck>,
    selectedDeck: AnkiDeck?,
    missingDeck: Boolean,
    loadingDecks: Boolean,
    deckError: String?,
    onSelectDeck: (AnkiDeck) -> Unit,
    onRefreshDecks: () -> Unit,
    isUpdatingTemplates: Boolean,
    onUpdateTemplates: () -> Unit,
    ankiInstalled: Boolean,
    ankiHasPermission: Boolean,
    statusMessage: String?,
    importProgress: DictionaryImportProgress?,
    onBack: () -> Unit,
    onKeyValidated: (String) -> Unit,
    aiConnected: Boolean,
    onModelChange: (String) -> Unit,
    onImportDictionary: () -> Unit,
    onRenameDictionary: (DictionaryInfo, String) -> Unit,
    onRemoveDictionary: (DictionaryInfo) -> Unit,
    onDictionaryDirection: (DictionaryInfo, LookupDirection?) -> Unit,
    onPreviewDictionary: suspend (DictionaryInfo) -> List<DictionaryEntry>,
    onGrantAnki: () -> Unit,
) {
    val apiKey by apiKeyInput
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var models by remember { mutableStateOf(emptyList<OpenRouterModel>()) }
    var loadingModels by remember { mutableStateOf(true) }
    var modelLoadError by remember { mutableStateOf<String?>(null) }
    var modelListVersion by remember { mutableStateOf(0) }
    var unavailableModelWarning by remember(openRouter, apiKey, modelListVersion) { mutableStateOf<String?>(null) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    val modelSearchInput = rememberTextFieldState()
    var modelSearch by modelSearchInput
    var validatingKey by remember { mutableStateOf(false) }
    var showApiKey by remember { mutableStateOf(false) }
    val latestApiKey by androidx.compose.runtime.rememberUpdatedState(apiKey)
    var keyValidationMessage by remember(apiKey) { mutableStateOf<String?>(null) }
    var keyValidationSucceeded by remember(apiKey) { mutableStateOf(false) }
    var editingDictionary by remember { mutableStateOf<DictionaryInfo?>(null) }
    val dictionaryNameInput = rememberTextFieldState()
    var dictionaryNameDraft by dictionaryNameInput
    var removingDictionary by remember { mutableStateOf<DictionaryInfo?>(null) }
    var preview by remember { mutableStateOf<Pair<DictionaryInfo, List<DictionaryEntry>>?>(null) }
    var dictionaryPreviewError by remember { mutableStateOf<String?>(null) }
    val matchingModels = remember(models, modelSearch) {
        models.filter { candidate ->
            candidate.supportsJsonResponseFormat &&
                (modelSearch.isBlank() || candidate.id.contains(modelSearch, ignoreCase = true) || candidate.name.contains(modelSearch, ignoreCase = true))
        }
    }
    val selectedModel = models.firstOrNull { it.id == model }
    var standardPrices by remember(openRouter, apiKey, model, modelListVersion) { mutableStateOf<List<OpenRouterModel>?>(null) }
    var standardPriceError by remember(openRouter, apiKey, model, modelListVersion) { mutableStateOf(false) }
    LaunchedEffect(openRouter, apiKey, model, modelListVersion) {
        if (apiKey.isBlank() || model.isBlank()) return@LaunchedEffect
        delay(400)
        try {
            standardPrices = com.tim.d2a.data.OpenRouterNetwork.read { openRouter.standardTierPrices(apiKey, model) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { standardPriceError = true }
    }

    LaunchedEffect(openRouter, modelListVersion, apiKey) {
        if (apiKey.isBlank()) {
            models = emptyList()
            loadingModels = false
            modelLoadError = null
            return@LaunchedEffect
        }
        loadingModels = true
        modelLoadError = null
        unavailableModelWarning = null
        delay(400)
        try {
            models = com.tim.d2a.data.OpenRouterNetwork.read { openRouter.listJsonCapableModels(apiKey) }
            if (models.isNotEmpty() && model.isNotBlank() && models.none { it.id == model }) {
                unavailableModelWarning = "Your selected model is unavailable. Choose a replacement and check its price."
                onModelChange("")
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) { modelLoadError = error.message ?: "Could not load models from OpenRouter." }
        loadingModels = false
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = "Settings",
                subtitle = "local sources + your own AI key",
                leading = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().testTag("settings-screen-list"),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!aiConnected) item(key = "ai-required") {
                Text("Connect AI to generate cards", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Dict·Anki requires OpenRouter. Enter and validate your API key, then choose a model to create cards. Local dictionary lookup and saved drafts work offline.")
            }
            if (statusMessage != null) item { StatusBanner(statusMessage) }
            item(key = "dictionaries") {
                SettingsSection("Dictionaries", "Choose the headword language for each dictionary. Dictionaries assigned to the current lookup direction are searched on this device.", Icons.AutoMirrored.Filled.MenuBook) {
                    if (importedDictionaries.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(dictionaryInfo.name, fontWeight = FontWeight.Bold)
                                Text("Demo entries · ready to try", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.secondary)
                        }
                    } else {
                        importedDictionaries.forEach { dictionary ->
                            Row(
                                modifier = Modifier.fillMaxWidth().testTag("dictionary-option:${dictionary.name}"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(dictionary.name, fontWeight = FontWeight.Bold)
                                    Text("${dictionary.entryCount} entries · local MDX", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(
                                    onClick = { dictionaryPreviewError = null; scope.launch { runCatching { onPreviewDictionary(dictionary) }.onSuccess { preview = dictionary to it }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; dictionaryPreviewError = it.message ?: "Could not preview dictionary." } } },
                                    modifier = Modifier.size(40.dp),
                                ) { Icon(Icons.Default.Visibility, "Preview ${dictionary.name}", tint = MaterialTheme.colorScheme.primary) }
                                IconButton(
                                    onClick = { editingDictionary = dictionary; dictionaryNameDraft = dictionary.name },
                                    modifier = Modifier.size(40.dp),
                                ) { Icon(Icons.Default.Edit, "Rename ${dictionary.name}") }
                                IconButton(
                                    onClick = { removingDictionary = dictionary },
                                    modifier = Modifier.size(40.dp),
                                ) { Icon(Icons.Default.Delete, "Remove ${dictionary.name}", tint = MaterialTheme.colorScheme.error) }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = dictionary.lookupDirection == null,
                                    onClick = { onDictionaryDirection(dictionary, null) }, label = { Text("Both directions") })
                                LookupDirection.entries.forEach { direction ->
                                    FilterChip(selected = dictionary.lookupDirection == direction,
                                        onClick = { onDictionaryDirection(dictionary, direction) }, label = { Text(direction.label) })
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .35f))
                        }
                    }
                    dictionaryPreviewError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (importProgress != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(importProgress.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (importProgress.fraction == null) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(
                                    progress = { importProgress.fraction.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = onImportDictionary, enabled = importProgress == null, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.Book, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (importProgress == null) "Add an .mdx dictionary" else "Importing dictionary…")
                    }
                    Text("The prototype parses common raw/zlib MDX blocks and reports encrypted or unsupported bundles when they cannot be read.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item(key = "openrouter") {
                SettingsSection("OpenRouter · bring your own key", "AI is required to create study cards. The key is stored on this device and sent only to the endpoint below.", Icons.Default.AutoAwesome) {
                    FormTextField(
                        state = apiKeyInput,
                        modifier = Modifier.fillMaxWidth().testTag("openrouter-api-key"),
                        singleLine = true,
                        label = { Text("OpenRouter API key") },
                        placeholder = { Text("sk-or-v1-…") },
                        leadingIcon = { Icon(Icons.Default.Key, null) },
                        secure = true, showSecret = showApiKey,
                        trailingIcon = { IconButton(onClick = { showApiKey = !showApiKey }) { Icon(Icons.Default.Visibility, if (showApiKey) "Hide API key" else "Show API key") } },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                            autoCorrectEnabled = false, imeAction = ImeAction.Done,
                        ),
                        onKeyboardAction = { focusManager.clearFocus() },
                        shape = RoundedCornerShape(12.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                validatingKey = true
                                keyValidationMessage = null
                                keyValidationSucceeded = false
                                val keyToValidate = apiKey
                                scope.launch {
                                    runCatching { com.tim.d2a.data.OpenRouterNetwork.read { openRouter.validateApiKey(keyToValidate) } }
                                        .onSuccess {
                                            if (latestApiKey == keyToValidate) {
                                                keyValidationMessage = "OpenRouter API key is valid."
                                                keyValidationSucceeded = true
                                                onKeyValidated(keyToValidate)
                                            }
                                        }
                                        .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; if (latestApiKey == keyToValidate) keyValidationMessage = it.message ?: "Could not validate this key." }
                                    validatingKey = false
                                }
                            },
                            enabled = apiKey.isNotBlank() && !validatingKey,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            if (validatingKey) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (validatingKey) "Validating…" else "Validate key")
                        }
                    }
                    keyValidationMessage?.let {
                        Text(
                            it,
                            modifier = Modifier.testTag("key-validation-result"),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (keyValidationSucceeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    OutlinedButton(
                        onClick = {
                            modelSearch = ""
                            modelMenuExpanded = true
                        },
                        modifier = Modifier.fillMaxWidth().testTag("model-picker-button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Default.Cloud, null)
                        Spacer(Modifier.width(8.dp))
                        Text(selectedModel?.name ?: model.ifBlank { "Choose a model" }, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ExpandMore, "Choose model")
                    }
                    when {
                        apiKey.isBlank() -> Text("Enter an OpenRouter key to load models that support structured output.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        loadingModels -> Text("Loading models that support structured output…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        modelLoadError != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(modelLoadError.orEmpty(), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { modelListVersion += 1 }) { Text("Retry") }
                        }
                        else -> Text("Only models that support structured JSON output are listed. Speed is ranked by recent OpenRouter throughput.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    unavailableModelWarning?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (apiKey.isNotBlank() && model.isNotBlank()) {
                        val rates = standardPrices
                        Text(when {
                            standardPriceError || rates?.isEmpty() == true -> "Standard-tier price unavailable. Check this model on OpenRouter before generating."
                            rates == null -> "Loading standard-tier prices…"
                            else -> "Standard tier · " + tokenPriceRange(rates)
                        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    FormTextField(
                        state = languageInput,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Full-sentence translation language") },
                        shape = RoundedCornerShape(12.dp),
                    )
                    Text("Card cues remain English and answers Spanish. This setting changes full-sentence translations only. Card generation uses the standard service tier. Picker prices are catalog minimums per million tokens and may include Flex; standard prices can be higher and vary by provider. Reasoning tokens also count as output.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                SettingsSection("AnkiDroid", "Dict·Anki creates a custom note type with Recognition and Vocabulary Production templates.", Icons.Default.ContentCopy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (ankiInstalled) "AnkiDroid detected" else "AnkiDroid not detected", fontWeight = FontWeight.Bold)
                            Text(if (ankiHasPermission) "Database access granted" else "Database access required", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (ankiInstalled && !ankiHasPermission) {
                            TextButton(onClick = onGrantAnki) { Text("Allow") }
                        }
                    }
                    if (!ankiInstalled) {
                        val localContext = LocalContext.current
                        TextButton(onClick = {
                            val browser = android.content.Intent(android.content.Intent.ACTION_VIEW,
                                Uri.parse("https://play.google.com/store/apps/details?id=com.ichi2.anki"))
                            runCatching { localContext.startActivity(browser) }
                        }) { Text("Install AnkiDroid") }
                    }
                    DeckPicker(decks, selectedDeck, missingDeck, loadingDecks, deckError,
                        onSelectDeck = onSelectDeck, onRefreshDecks = onRefreshDecks)
                    Text("Layout updates apply to existing v2 cards without regenerating their content. They replace manual template edits.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onUpdateTemplates,
                        enabled = ankiInstalled && ankiHasPermission && !isUpdatingTemplates,
                        modifier = Modifier.testTag("update-card-layout")) {
                        Text(if (isUpdatingTemplates) "Updating layout…" else "Update card layout")
                    }
                }
            }
        }
    }

    editingDictionary?.let { dictionary ->
        AlertDialog(
            onDismissRequest = { editingDictionary = null },
            title = { Text("Rename dictionary") },
            text = {
                FormTextField(
                    state = dictionaryNameInput,
                    modifier = Modifier.fillMaxWidth().testTag("dictionary-name-field"),
                    singleLine = true,
                    label = { Text("Dictionary name") },
                    shape = RoundedCornerShape(12.dp),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameDictionary(dictionary, dictionaryNameDraft)
                        editingDictionary = null
                    },
                    enabled = dictionaryNameDraft.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingDictionary = null }) { Text("Cancel") } },
        )
    }

    removingDictionary?.let { dictionary ->
        AlertDialog(
            onDismissRequest = { removingDictionary = null },
            title = { Text("Remove dictionary?") },
            text = { Text("${dictionary.name} will be removed from Dict·Anki. The original MDX file stays unchanged.") },
            confirmButton = {
                TextButton(
                    onClick = { onRemoveDictionary(dictionary); removingDictionary = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removingDictionary = null }) { Text("Cancel") } },
        )
    }

    preview?.let { (dictionary, entries) ->
        ModalBottomSheet(onDismissRequest = { preview = null }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(dictionary.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Sample entries · ${dictionary.entryCount} total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (entries.isEmpty()) {
                    Text("No entries are available to preview.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(entries, key = { index, _ -> index }) { _, entry ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(entry.headword, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    if (entry.partOfSpeech.isNotBlank()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(entry.partOfSpeech, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text(entry.definition, style = MaterialTheme.typography.bodyMedium)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .35f))
                        }
                    }
                }
            }
        }
    }

    if (modelMenuExpanded) {
        ModalBottomSheet(onDismissRequest = { modelMenuExpanded = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Choose a model", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (apiKey.isNotBlank()) {
                    FormTextField(
                        state = modelSearchInput,
                        modifier = Modifier.fillMaxWidth().testTag("model-search-field"),
                        singleLine = true,
                        label = { Text("Search models") },
                        placeholder = { Text("Name or model ID") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        shape = RoundedCornerShape(12.dp),
                    )
                }
                when {
                    apiKey.isBlank() -> Text("Enter an API key to load models.", style = MaterialTheme.typography.bodyMedium)
                    loadingModels -> Text("Loading models that support structured output…", style = MaterialTheme.typography.bodyMedium)
                    modelLoadError != null -> TextButton(onClick = { modelListVersion += 1 }) {
                        Text("Could not load models. Tap to retry.")
                    }
                    matchingModels.isEmpty() -> Text("No matching models with structured output.", style = MaterialTheme.typography.bodyMedium)
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        items(matchingModels, key = { it.id }) { item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onModelChange(item.id)
                                        unavailableModelWarning = null
                                        modelSearch = ""
                                        modelMenuExpanded = false
                                        focusManager.clearFocus()
                                    }
                                    .testTag("model-option:${item.id}")
                                    .padding(vertical = 12.dp),
                            ) {
                                Text(item.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${item.speedLabel} · ${modelCost(item)} per 1M tokens",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(item.id, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .35f))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DeckPicker(
    decks: List<AnkiDeck>,
    selectedDeck: AnkiDeck?,
    missingDeck: Boolean,
    loadingDecks: Boolean,
    deckError: String?,
    enabled: Boolean = true,
    onSelectDeck: (AnkiDeck) -> Unit,
    onRefreshDecks: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val searchInput = rememberTextFieldState()
    var search by searchInput
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Destination deck", fontWeight = FontWeight.SemiBold)
        OutlinedButton(
            onClick = { search = ""; expanded = true },
            enabled = enabled && !loadingDecks && decks.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().testTag("deck-picker-button"),
        ) {
            Text(selectedDeck?.name ?: "Choose a deck", modifier = Modifier.weight(1f))
            Icon(Icons.Default.ExpandMore, null)
        }
        when {
            loadingDecks -> Text("Loading AnkiDroid decks…")
            deckError != null -> Text(deckError, style = MaterialTheme.typography.bodySmall)
            missingDeck -> Text("Your saved deck is no longer available. Choose a destination.", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onRefreshDecks, enabled = enabled && !loadingDecks,
            modifier = Modifier.testTag("refresh-decks")) { Text("Refresh decks") }
    }
    if (expanded && enabled) ModalBottomSheet(onDismissRequest = { expanded = false }) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Choose a deck", style = MaterialTheme.typography.titleLarge)
            FormTextField(state = searchInput, singleLine = true,
                label = { Text("Search decks") }, modifier = Modifier.fillMaxWidth().testTag("deck-search-field"))
            val matchingDecks = remember(decks, search) { decks.filter { it.name.contains(search, ignoreCase = true) } }
            if (matchingDecks.isEmpty()) Text("No matching decks.")
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(matchingDecks, key = { it.id }) { deck ->
                    Row(Modifier.fillMaxWidth().clickable { onSelectDeck(deck); expanded = false }
                        .testTag("deck-option:${deck.id}").padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(deck.name, modifier = Modifier.weight(1f))
                        if (deck.id == selectedDeck?.id) Icon(Icons.Default.Check, "Selected")
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextAlternativesEditor(title: String, contexts: List<ContextInputs>) {
    var expanded by remember { mutableStateOf(true) }
    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide $title" else "$title · ${contexts.size}") }
    if (expanded) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        contexts.forEachIndexed { index, context ->
            EditorField("Example ${index + 2} · mark the phrase with [[…]]", context.sentence, minLines = 2)
            EditorField("Example ${index + 2} translation", context.translation)
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun CardPreview(draft: CardDraft) {
    var production by remember { mutableStateOf(false) }
    var reveal by remember { mutableStateOf(false) }
    var draw by remember { mutableStateOf(0) }
    val showProduction = production && draft.includeProduction
    val night = isSystemInDarkTheme()
    val error = AnkiStudyNoteSpec.validationError(draft)
    Card(Modifier.fillMaxWidth().testTag("card-preview"), shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .8f))) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showProduction, onClick = { production = false; reveal = false },
                    label = { Text("Recognition") }, modifier = Modifier.testTag("preview-recognition"))
                if (draft.includeProduction) FilterChip(selected = showProduction,
                    onClick = { production = true; reveal = false }, label = { Text("Production") },
                    modifier = Modifier.testTag("preview-production"))
            }
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("card-validation-error"))
            else {
                var html by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(draft, showProduction, reveal, night) {
                    if (html != null) delay(200)
                    html = withContext(Dispatchers.IO) {
                        val source = PreviewImageClient.imageUrl(draft.imageFilename)
                        AnkiStudyNoteSpec.previewHtml(draft, showProduction, reveal, night, source)
                    }
                }
                AndroidView(
                    factory = { context -> WebView(context).apply {
                        webViewClient = PreviewImageClient(context.filesDir)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                    } },
                    modifier = Modifier.fillMaxWidth().height((260 * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)).dp).testTag("card-preview-webview"),
                    update = { web ->
                        val content = html
                        val revision = content to draw
                        if (content != null && web.tag != revision) {
                            web.tag = revision
                            web.loadDataWithBaseURL("https://dict-anki-preview.invalid/", content, "text/html", "UTF-8", null)
                        }
                    },
                    onRelease = { it.destroy() },
                )
                Row {
                    TextButton(onClick = { reveal = !reveal }, modifier = Modifier.testTag("preview-flip")) {
                        Text(if (reveal) "Show front" else "Show answer")
                    }
                    TextButton(onClick = { reveal = false; draw += 1 }, modifier = Modifier.testTag("preview-next-context")) {
                        Text("Next example")
                    }
                }
                Text("${1 + if (showProduction) draft.productionAlternatives.size else draft.recognitionAlternatives.size} saved examples · context varies on each draw",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun DefinitionCard(
    entry: DictionaryEntry,
    expanded: Boolean,
    onExpandedChange: () -> Unit,
    index: Int = 0,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .46f)),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onExpandedChange)
                    .testTag("dictionary-entry-toggle:$index")
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.source, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(entry.headword, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (entry.partOfSpeech.isNotBlank()) Text(entry.partOfSpeech,
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    if (expanded) "Collapse entry" else "Expand entry")
            }
            if (expanded) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SelectionContainer {
                        Text(entry.definition, style = MaterialTheme.typography.bodyLarge, lineHeight = 26.sp)
                    }
                    if (entry.example.isNotBlank()) Text("“${entry.example}”",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun EditorField(
    label: String,
    state: TextFieldState,
    placeholder: String = "",
    minLines: Int = 1,
    testTag: String? = null,
) {
    FormTextField(
        state = state,
        enabled = LocalEditorEnabled.current,
        modifier = Modifier.fillMaxWidth().then(testTag?.let { Modifier.testTag(it) } ?: Modifier),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        minLines = minLines,
        maxLines = 6,
        shape = RoundedCornerShape(14.dp),
    )
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingsSection(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .7f)),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(10.dp)) {
                    Icon(icon, null, modifier = Modifier.padding(8.dp).size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(4.dp))
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AppTopBar(title: String, subtitle: String, leading: @Composable (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    TopAppBar(
        title = {
            Column {
                Text(title, fontWeight = FontWeight.ExtraBold, letterSpacing = (-.3).sp)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        navigationIcon = { leading?.invoke() },
        actions = { trailing?.invoke() },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
    )
}

@Composable
private fun ResultHeader(query: String, count: Int) {
    Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text("Meaning", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(query.ifBlank { "Your lookup" }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Text("$count ${if (count == 1) "result" else "results"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatusBanner(message: String) {
    Surface(
        modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(8.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

private fun tokenPriceRange(rates: List<OpenRouterModel>): String {
    fun range(values: List<Double>): String {
        val low = values.min()
        val high = values.max()
        return com.tim.d2a.data.usd(low) + if (low != high) "–" + com.tim.d2a.data.usd(high) else ""
    }
    return "input ${range(rates.map { it.promptPricePerMillion })} · output ${range(rates.map { it.completionPricePerMillion })} /M tokens"
}

private fun modelCost(model: OpenRouterModel): String {
    fun price(amount: Double): String {
        if (!amount.isFinite() || amount < 0) return "unavailable"
        if (amount == 0.0) return "free"
        val decimals = when {
            amount >= 0.01 -> 2
            amount >= 0.0001 -> 4
            else -> 6
        }
        return "\$${String.format(java.util.Locale.US, "%.$decimals" + "f", amount)}"
    }
    return "Catalog min · input ${price(model.promptPricePerMillion)} · output ${price(model.completionPricePerMillion)}"
}

@Composable
private fun AssistChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(5.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private var cachedPreferences: SharedPreferences? = null

@Synchronized
internal fun securePreferences(context: Context): SharedPreferences {
    cachedPreferences?.let { return it }
    return createSecurePreferences(context.applicationContext).also { cachedPreferences = it }
}

private fun createSecurePreferences(context: Context): SharedPreferences = runCatching {
    val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
    EncryptedSharedPreferences.create(
        context,
        "dict_anki_secure",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
}.getOrElse { failure ->
    // Never downgrade API keys or saved study data to plaintext on Keystore failure.
    // Startup displays this error and offers Retry without deleting existing data.
    throw IllegalStateException("Could not unlock encrypted settings. Unlock your device and retry. " +
        "If this persists, restore access to your device Keystore before continuing.", failure)
}

private const val KEY_ANKI_DECK = "anki_deck_id"
private const val KEY_OPENROUTER = "openrouter_key"
private const val KEY_MODEL = "openrouter_model"
private const val KEY_LANGUAGE = "target_language"
private const val KEY_MDX_URIS = "mdx_uris"
private const val KEY_MDX_URI_LEGACY = "mdx_uri"
private fun dictionaryNamePreferenceKey(uri: String): String = "mdx_name:$uri"
private const val ANKI_PERMISSION = "com.ichi2.anki.permission.READ_WRITE_DATABASE"

private val LocalEditorEnabled = androidx.compose.runtime.compositionLocalOf { true }
