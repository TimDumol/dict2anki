package com.tim.d2a

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tim.d2a.data.*
import com.tim.d2a.ui.securePreferences
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.withLock

/** Owns deferred work only. Android can sleep or kill this process while connectivity is absent. */
internal data class DeferredGenerationEnvironment(
    val store: GenerationQueueStore,
    val apiKey: () -> String,
    val runner: CardGenerationRunner,
)

class DeferredGenerationWorker internal constructor(
    context: Context,
    parameters: WorkerParameters,
    private val environment: suspend () -> DeferredGenerationEnvironment,
) : CoroutineWorker(context, parameters) {
    constructor(context: Context, parameters: WorkerParameters) : this(context, parameters, {
        withContext(Dispatchers.IO) {
            OpenRouterNetwork.initialize(context.applicationContext)
            val prefs = securePreferences(context.applicationContext)
            DeferredGenerationEnvironment(GenerationQueueStore(prefs),
                { prefs.getString("openrouter_key", "").orEmpty() },
                CardGenerationRunner(context.applicationContext,
                    // Fixed basename in the private app directory; no external path input.
                    // foxguard: ignore[kt/no-path-traversal]
                    MdxDictionary(context.contentResolver, File(context.filesDir, "dictionary-index.sqlite")),
                    OpenRouterClient(), FlashcardImageClient()))
        }
    })

    override suspend fun doWork(): Result {
        val id = inputData.getString("requestId") ?: return Result.failure()
        val dependencies = environment()
        val store = dependencies.store
        // Serialize generation with immediate foreground work, including Anki decisions.
        return GenerationQueueStore.executionMutex.withLock {
            if (id in CardGenerationService.state.value.scheduledSavedIds) return@withLock Result.retry()
            val request = store.read().firstOrNull { it.id == id } ?: return@withLock Result.success()
            if (request.stage != GenerationStage.WAITING || !request.autoResume) return@withLock Result.success()
            if (request.notBefore > System.currentTimeMillis()) return@withLock Result.retry()
            val key = dependencies.apiKey()
            if (key.isBlank()) return@withLock Result.retry()
            val runner = dependencies.runner
            GenerationQueueStore.backgroundActiveIds.add(id)
            active.value = request
            var claimed = false
            try {
                store.checkConnectionBackoff()
                val result = withTimeout(10 * 60 * 1000L) {
                    runner.generate(request, key, store.readDrafts().current,
                        checkpoint = { result ->
                            withContext(NonCancellable) {
                                store.checkpoint(id, result.draft, pendingImage = !request.imageOnly && request.autoImages &&
                                    request.imageModel.isNotBlank() && result.draft.imageFilename.isBlank())
                                completed.value = result
                            }
                        },
                        beforeGenerate = { store.connectionRestored(); store.activate(id); claimed = true },
                        prepareImage = { store.prepareImage(id, it); claimed = false },
                        savedText = if (request.imageOnly) store.draftFor(request.draftKey) else null,
                        recordFailure = { store.recordFailure(id, it) })
                }
                currentCoroutineContext().ensureActive()
                val deckId = store.claimDeck(id)
                if (deckId != null) {
                    check(result.message?.contains("Image generation failed") != true) {
                        "Image failed. Review the saved text draft before adding to Anki."
                    }
                    val anki = AnkiDroidClient(applicationContext)
                    val deck = anki.listDecks().firstOrNull { it.id == deckId }
                        ?: error("Selected deck unavailable. Review the saved draft to add it.")
                    anki.addNote(AnkiDestination(deck, anki.ensureStudyModel(), AnkiDroidClient.STUDY_MODEL_NAME), result.draft)
                    store.markExported(result.draft)
                }
                store.remove(id)
                completed.value = result
                notifyReady(applicationContext, result.draft.word)
                Result.success()
            } catch (deferred: GenerationDeferredException) {
                withContext(NonCancellable) {
                    val delay = if (deferred.connectionFailure) store.connectionUnavailable(deferred.delayMillis) else deferred.delayMillis
                    store.defer(id, delay)
                }
                Result.retry()
            } catch (cancelled: CancellationException) {
                // A stopped worker may have sent a paid request. Never replay an uncertain outcome.
                if (claimed) withContext(NonCancellable) { store.interrupted(id) }
                throw cancelled
            } catch (failure: Exception) {
                withContext(NonCancellable) { store.failed(id, failure.message ?: "Could not generate card.", allowWaiting = true) }
                Result.failure()
            } finally {
                active.value = null
                GenerationQueueStore.backgroundActiveIds.remove(id)
            }
        }
    }

    companion object {
        private const val TAG = "deferred-card-generation"
        private val active = MutableStateFlow<SavedGenerationRequest?>(null)
        internal val current = active.asStateFlow()
        private val completed = MutableStateFlow<GenerationResult?>(null)
        internal val result = completed.asStateFlow()
        internal fun acknowledge(result: GenerationResult) { completed.compareAndSet(result, null) }

        private fun notifyReady(context: Context, word: String) {
            val manager = androidx.core.app.NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) {
                return
            }
            val system = context.getSystemService(android.app.NotificationManager::class.java)
            system.createNotificationChannel(android.app.NotificationChannel(
                "review", "Cards ready for review", android.app.NotificationManager.IMPORTANCE_DEFAULT))
            val open = android.app.PendingIntent.getActivity(context, 0,
                android.content.Intent(context, MainActivity::class.java).apply {
                    action = CardGenerationService.REVIEW
                    addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
            try {
                manager.notify(1002, androidx.core.app.NotificationCompat.Builder(context, "review")
                    .setSmallIcon(R.drawable.ic_logo_monochrome).setContentTitle("Card ready for review")
                    .setContentText("$word · Tap to review saved drafts.").setContentIntent(open)
                    .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).build())
            } catch (_: SecurityException) { /* Notification permission may be revoked. */ }
        }

        internal fun schedule(context: Context, request: SavedGenerationRequest) {
            val work = OneTimeWorkRequestBuilder<DeferredGenerationWorker>()
                .setInputData(workDataOf("requestId" to request.id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInitialDelay((request.notBefore - System.currentTimeMillis()).coerceAtLeast(30_000), TimeUnit.MILLISECONDS)
                .addTag(TAG)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("$TAG:${request.id}", ExistingWorkPolicy.KEEP, work)
        }

        internal fun cancel(context: Context) { WorkManager.getInstance(context).cancelAllWorkByTag(TAG) }
        internal fun cancel(context: Context, id: String) {
            WorkManager.getInstance(context).cancelUniqueWork("$TAG:$id")
        }
    }
}
