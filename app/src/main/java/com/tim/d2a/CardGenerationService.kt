package com.tim.d2a

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.tim.d2a.data.CardDraft
import com.tim.d2a.data.CardGenerationRunner
import com.tim.d2a.data.GenerationDeferredException
import com.tim.d2a.data.LookupResult
import com.tim.d2a.data.GenerationQueueStore
import com.tim.d2a.data.SavedGenerationRequest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class GenerationResult(
    val draft: CardDraft, val lookup: LookupResult, val message: String?, val previousDraft: CardDraft?,
)
internal data class GenerationState(
    val id: Long = 0, val running: Boolean = false,
    val result: GenerationResult? = null, val error: String? = null,
    val queued: List<String> = emptyList(), val activePhrase: String = "",
    val cancelling: Boolean = false, val submitting: Int = 0, val stopVersion: Long = 0,
    val scheduledSavedIds: Set<String> = emptySet(),
)

/** Owns immediate user-requested API work independently of Activity/Compose lifetime.
 * Persisted waiting requests can be resumed; an uncertain paid request requires an explicit retry.
 */
class CardGenerationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var activeTask: Deferred<GenerationResult>? = null
    private var activeSavedId: String? = null
    private val rejected = mutableSetOf<String>()
    private var latestStartId = 0
    private var cancellationRequested = false
    private var storageFailure: String? = null
    private var cancelledRequests = emptyList<Request>()

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        if (intent?.action == REJECT) {
            val id = intent.getStringExtra("requestId")
            if (id != null) {
                rejected.add(id)
                pendingTasks.removeAll { it.savedId == id }
                if (activeSavedId == id) activeTask?.cancel()
                mutableState.update { it.copy(queued = pendingTasks.map { task -> task.phrase }, scheduledSavedIds = it.scheduledSavedIds - id) }
            }
            if (job == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action == CANCEL) {
            // Notification cancellation must also remove work handed to WorkManager.
            scope.launch(NonCancellable) {
                try {
                    val prefs = withContext(Dispatchers.IO) { com.tim.d2a.ui.securePreferences(applicationContext) }
                    GenerationQueueStore(prefs).cancelWaiting()
                    DeferredGenerationWorker.cancel(applicationContext)
                } catch (error: Exception) {
                    mutableState.update { it.copy(error = error.message ?: "Could not cancel saved waiting phrases.") }
                }
            }
            if (!state.value.running) {
                stopSelf(startId)
                return START_NOT_STICKY
            }
            if (cancellationRequested) return START_NOT_STICKY
            cancellationRequested = true
            cancelledRequests = (cancelledRequests + pendingTasks.toList()).distinctBy { it.id }
            pendingTasks.clear()
            mutableState.value = state.value.copy(queued = emptyList(), cancelling = true, stopVersion = state.value.stopVersion + 1,
                error = "Cancelling the queue. Completed text drafts are preserved.")
            val currentJob = job
            if (currentJob != null && !currentJob.isCompleted) currentJob.cancel()
            else scope.launch {
                withContext(NonCancellable) { discardCancelledRequests() }
                mutableState.value = state.value.copy(running = false, cancelling = false, scheduledSavedIds = emptySet(),
                    error = storageFailure ?: "Queue cancelled. Completed drafts are preserved.")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(latestStartId)
            }
            return START_NOT_STICKY
        }
        if (job != null) {
            if (!cancellationRequested) updateProgress()
            return START_NOT_STICKY
        }
        if (pendingTasks.isEmpty()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            channels()
            getSystemService(NotificationManager::class.java).cancel(FINISHED)
            ServiceCompat.startForeground(this, PROGRESS, notification("Generating cards", "Requests run in order. You can keep adding phrases.", true),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        } catch (error: Exception) {
            pendingTasks.clear()
            mutableState.value = state.value.copy(running = false, queued = emptyList(), scheduledSavedIds = emptySet(), error = "Could not start generation: ${error.message}")
            stopSelf(startId)
            return START_NOT_STICKY
        }
        foregroundService = this
        cancellationRequested = false
        storageFailure = null
        val launchedJob = scope.launch(start = CoroutineStart.LAZY) {
            // Keep the ID paired with the newest saved result even if later work fails.
            var resultId = state.value.id
            var latestResult = state.value.result
            try {
                while (pendingTasks.isNotEmpty()) {
                    coroutineContext.ensureActive()
                    val request = pendingTasks.removeFirst()
                    mutableState.value = state.value.copy(activePhrase = request.phrase, queued = pendingTasks.map { it.phrase })
                    updateProgress()
                    GenerationQueueStore.executionMutex.lock()
                    try {
                        if (request.activateOnStart) request.store?.activate(requireNotNull(request.savedId))
                        activeSavedId = request.savedId
                        val result = supervisorScope {
                            activeTask = async {
                                withTimeout(10 * 60 * 1000L) {
                                    request.task { checkpoint ->
                                        resultId = request.id
                                        latestResult = checkpoint
                                        mutableState.update { it.copy(id = request.id, result = checkpoint) }
                                    }
                                }
                            }
                            activeTask!!.await()
                        }
                        if (request.savedId in rejected) continue
                        val deckId = request.store?.claimDeck(requireNotNull(request.savedId))
                        if (deckId != null) {
                            check(result.message?.contains("Image generation failed") != true) {
                                "Image failed. Review the saved text draft before adding to Anki."
                            }
                            val anki = com.tim.d2a.data.AnkiDroidClient(this@CardGenerationService)
                            val deck = anki.listDecks().firstOrNull { it.id == deckId }
                                ?: error("Selected deck unavailable. Review the saved draft to add it.")
                            anki.addNote(com.tim.d2a.data.AnkiDestination(deck, anki.ensureStudyModel(), com.tim.d2a.data.AnkiDroidClient.STUDY_MODEL_NAME), result.draft)
                            request.store?.markExported(result.draft)
                        }
                        resultId = request.id
                        latestResult = result
                        mutableState.update { it.copy(id = request.id, result = latestResult) }
                        request.store?.remove(requireNotNull(request.savedId))
                        request.savedId?.let { DeferredGenerationWorker.cancel(this@CardGenerationService, it) }
                        notifyFinished("Card ready for review", "${request.phrase.ifBlank { "Card" }} · Tap to review saved drafts.")
                    } catch (deferred: GenerationDeferredException) {
                        val store = request.store
                        val id = request.savedId
                        if (store != null && id != null) {
                            try {
                                withContext(NonCancellable) {
                                    val delay = if (deferred.connectionFailure) store.connectionUnavailable(deferred.delayMillis) else deferred.delayMillis
                                    store.defer(id, delay)
                                }
                                store.read().firstOrNull { it.id == id }?.let { DeferredGenerationWorker.schedule(this@CardGenerationService, it) }
                                mutableState.update { it.copy(error = "${request.phrase}: waiting for OpenRouter. Will retry automatically.") }
                            } catch (error: Exception) {
                                storageFailure = error.message ?: "Could not save deferred phrases."
                                mutableState.update { it.copy(error = storageFailure) }
                                break
                            }
                        } else {
                            mutableState.update { it.copy(error = deferred.message) }
                        }
                    } catch (error: Exception) {
                        if (request.savedId in rejected) {
                            latestResult = null
                            mutableState.update { it.copy(result = null) }
                            continue
                        }
                        withContext(NonCancellable) {
                            try {
                                request.store?.let { store ->
                                    val savedId = requireNotNull(request.savedId)
                                    when {
                                        cancellationRequested -> store.remove(savedId)
                                        error is CancellationException -> store.interrupted(savedId)
                                        else -> store.failed(savedId, error.message ?: "Could not generate this card.", allowWaiting = !request.activateOnStart)
                                    }
                                }
                            } catch (storageError: Exception) {
                                storageFailure = storageError.message ?: "Could not update saved phrases. Check the saved queue before retrying."
                                mutableState.value = state.value.copy(error = storageFailure)
                            }
                        }
                        if (error is CancellationException && error !is TimeoutCancellationException) throw error
                        mutableState.value = state.value.copy(id = request.id, result = state.value.result ?: latestResult,
                            error = storageFailure ?: "${request.phrase.ifBlank { "Card" }}: ${if (error is TimeoutCancellationException) "Generation timed out. Check drafts before retrying." else error.message ?: "Could not generate card."}")
                        notifyFinished("Card generation failed", "Open Dict·Anki to check drafts. Remaining requests continue.")
                    } finally {
                        GenerationQueueStore.executionMutex.unlock()
                        activeTask = null
                        activeSavedId = null
                        request.savedId?.let { id ->
                            mutableState.update { it.copy(scheduledSavedIds = it.scheduledSavedIds - id) }
                        }
                    }
                }
            } finally {
                withContext(NonCancellable) { discardCancelledRequests() }
                pendingTasks.clear()
                foregroundService = null
                mutableState.value = state.value.copy(id = resultId, result = latestResult, scheduledSavedIds = emptySet(),
                    running = false, cancelling = false, queued = emptyList(), activePhrase = "",
                    error = storageFailure ?: if (cancellationRequested) "Queue cancelled. Completed drafts are preserved." else state.value.error)
                job = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(latestStartId)
            }
        }
        job = launchedJob
        launchedJob.start()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        if (job?.isActive == true) {
            mutableState.value = state.value.copy(cancelling = true, stopVersion = state.value.stopVersion + 1, error = "Android stopped generation. Saved phrases can be resumed from Lookup.")
        }
        job?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        if (job?.isActive == true) mutableState.value = state.value.copy(cancelling = true, stopVersion = state.value.stopVersion + 1)
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun discardCancelledRequests() {
        while (cancelledRequests.isNotEmpty()) {
            val request = cancelledRequests.first()
            cancelledRequests = cancelledRequests.drop(1)
            try { request.store?.remove(requireNotNull(request.savedId)) }
            catch (error: Exception) {
                storageFailure = error.message ?: "Could not discard saved phrases. They remain in the saved queue."
                mutableState.value = state.value.copy(error = storageFailure)
            }
        }
    }

    private fun updateProgress() {
        try {
            getSystemService(NotificationManager::class.java).notify(PROGRESS,
                notification("Generating ${state.value.activePhrase.ifBlank { "card" }}",
                    "${pendingTasks.size} waiting · Keep adding phrases in the app.", true))
        } catch (_: SecurityException) { /* Notification permission can change during work. */ }
    }

    private fun channels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("generation", "Card generation", NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel("review", "Cards ready for review", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun notification(title: String, text: String, running: Boolean): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).apply {
            action = REVIEW
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, if (running) "generation" else "review")
            .setSmallIcon(R.drawable.ic_logo_monochrome)
            .setContentTitle(title).setContentText(text).setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(running).setAutoCancel(!running).setOnlyAlertOnce(running)
            .apply {
                if (running) {
                    setProgress(0, 0, true)
                    setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                    addAction(0, "Cancel all", PendingIntent.getService(this@CardGenerationService, 1,
                        Intent(this@CardGenerationService, CardGenerationService::class.java).setAction(CANCEL),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                }
            }.build()
    }

    private fun notifyFinished(title: String, message: String) {
        if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            try { NotificationManagerCompat.from(this).notify(FINISHED, notification(title, message, false)) }
            catch (_: SecurityException) { /* Permission may be revoked during generation. */ }
        }
    }

    companion object {
        const val REVIEW = "com.tim.d2a.REVIEW_GENERATED_CARD"
        private const val REJECT = "com.tim.d2a.REJECT_GENERATION"
        internal fun reject(context: Context, id: String) {
            if (state.value.running) {
                context.startService(Intent(context, CardGenerationService::class.java).setAction(REJECT).putExtra("requestId", id))
            }
        }
        private const val CANCEL = "com.tim.d2a.CANCEL_GENERATION"
        private const val PROGRESS = 1001
        private const val FINISHED = 1002
        private val mutableState = MutableStateFlow(GenerationState())
        internal val state = mutableState.asStateFlow()

        internal fun acknowledgeResult(observed: GenerationState) {
            mutableState.update { latest ->
                if (latest.id == observed.id && latest.result == observed.result) latest.copy(result = null)
                else latest
            }
        }

        internal fun submissionStarted() = mutableState.update { it.copy(submitting = it.submitting + 1) }

        internal fun submissionFinished() = mutableState.update { it.copy(submitting = it.submitting - 1) }
        private data class Request(val id: Long, val phrase: String, val task: suspend ((GenerationResult) -> Unit) -> GenerationResult,
            val store: GenerationQueueStore? = null, val savedId: String? = null,
            val activateOnStart: Boolean = true)
        private val pendingTasks = ArrayDeque<Request>()
        private var nextId = 0L
        private var foregroundService: CardGenerationService? = null

        // All queue mutations happen on Android's main thread, including service callbacks.
        internal fun start(context: Context, phrase: String = "", task: suspend () -> GenerationResult) {
            enqueue(context, phrase, { task() })
        }

        internal fun startSaved(context: Context, request: SavedGenerationRequest,
            store: GenerationQueueStore, expectedStopVersion: Long = state.value.stopVersion,
            task: suspend () -> GenerationResult) {
            enqueueSaved(context, request, store, expectedStopVersion) { task() }
        }

        internal fun startSaved(
            context: Context,
            request: SavedGenerationRequest,
            store: GenerationQueueStore,
            expectedStopVersion: Long,
            runner: CardGenerationRunner,
            apiKey: String,
        ) = enqueueSaved(context, request, store, expectedStopVersion, activateOnStart = false) { checkpoint ->
            generate(request, runner, apiKey, store, store.readDrafts().current, checkpoint)
        }

        private fun enqueueSaved(
            context: Context,
            request: SavedGenerationRequest,
            store: GenerationQueueStore,
            expectedStopVersion: Long,
            activateOnStart: Boolean = true,
            task: suspend ((GenerationResult) -> Unit) -> GenerationResult,
        ) {
            check(expectedStopVersion == state.value.stopVersion) { "The queue was stopped. Resume this saved phrase when ready." }
            check(request.id !in state.value.scheduledSavedIds) { "This phrase is already queued." }
            enqueue(context, request.query, task, store, request.id, activateOnStart)
        }

        internal fun startTransient(
            context: Context,
            request: SavedGenerationRequest,
            runner: CardGenerationRunner,
            apiKey: String,
            previousDraft: CardDraft?,
        ) = enqueue(context, request.query, { checkpoint ->
            generate(request, runner, apiKey, null, previousDraft, checkpoint)
        })

        private suspend fun generate(
            request: SavedGenerationRequest,
            runner: CardGenerationRunner,
            apiKey: String,
            store: GenerationQueueStore?,
            previousDraft: CardDraft?,
            checkpoint: (GenerationResult) -> Unit,
        ): GenerationResult {
            store?.checkConnectionBackoff()
            return runner.generate(
                store?.read()?.firstOrNull { it.id == request.id } ?: request,
                apiKey, previousDraft,
                checkpoint = { result ->
                    // Finish saving a received result even if cancellation arrives during disk I/O.
                    withContext(NonCancellable + Dispatchers.Main.immediate) {
                        store?.checkpoint(request.id, result.draft, pendingImage = !request.imageOnly && request.autoImages &&
                            request.imageModel.isNotBlank() && result.draft.imageFilename.isBlank())
                        checkpoint(result)
                    }
                },
                beforeGenerate = { store?.connectionRestored(); store?.activate(request.id) },
                prepareImage = { store?.prepareImage(request.id, it) },
                savedText = if (request.imageOnly) store?.draftFor(request.draftKey) ?: previousDraft else null,
                recordFailure = { store?.recordFailure(request.id, it) },
            )
        }

        private fun enqueue(context: Context, phrase: String, task: suspend ((GenerationResult) -> Unit) -> GenerationResult,
            store: GenerationQueueStore? = null, savedId: String? = null, activateOnStart: Boolean = true) {
            check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { "Queue updates must run on the main thread." }
            check(!state.value.cancelling) { "The queue is stopping. Your saved phrase can be resumed shortly." }
            val request = Request(++nextId, phrase, task, store, savedId, activateOnStart)
            val before = state.value
            pendingTasks.addLast(request)
            mutableState.value = before.copy(running = true, error = null, queued = pendingTasks.map { it.phrase },
                scheduledSavedIds = if (savedId == null) before.scheduledSavedIds else before.scheduledSavedIds + savedId)
            if (before.running) {
                foregroundService?.updateProgress()
                return
            }
            try {
                ContextCompat.startForegroundService(context, Intent(context, CardGenerationService::class.java))
            } catch (error: Exception) {
                pendingTasks.remove(request)
                mutableState.value = before
                throw error
            }
        }
        internal fun cancel(context: Context) {
            if (state.value.running) context.startService(Intent(context, CardGenerationService::class.java).setAction(CANCEL))
        }
    }
}
