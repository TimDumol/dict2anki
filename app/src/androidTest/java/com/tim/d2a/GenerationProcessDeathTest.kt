package com.tim.d2a

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tim.d2a.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run these phases separately with an external force-stop between them (see README).
 * The regular suite skips them; killing our own instrumentation cannot be an in-process test.
 */
@RunWith(AndroidJUnit4::class)
class GenerationProcessDeathTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val prefs get() = context.getSharedPreferences("queue-process-death-fixture", Context.MODE_PRIVATE)

    @Test fun seedBeforeProcessDeath() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("queueProcessDeathPhase") == "seed")
        prefs.edit().clear().commit()
        val store = GenerationQueueStore(prefs)
        fun request(id: String) = SavedGenerationRequest(id, "Context for $id", LookupDirection.ENGLISH_TO_SPANISH,
            "fixture-model", "English", "fixture-image-model", true, id = id, draftKey = "$id-draft")
        val text = request("text-saved")
        store.add(text); store.activate(text.id)
        store.checkpoint(text.id, CardDraft("guardado", "[[guardado]]", "saved", "saved", "", "", "", "saved", "guardado", noteKey = text.draftKey))
        val active = request("in-flight")
        store.add(active); store.activate(active.id)
        store.add(request("still-waiting"))
        assertEquals(3, store.read().size)
    }

    @Test fun recoverAfterProcessDeath() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("queueProcessDeathPhase") == "recover")
        // This assertion also proves there are no surviving in-memory callbacks to replay.
        assertFalse(CardGenerationService.state.value.running)
        val records = GenerationQueueStore(prefs).recover()
        assertEquals(listOf("in-flight", "still-waiting"), records.map { it.id })
        assertEquals(listOf(GenerationStage.INTERRUPTED, GenerationStage.WAITING), records.map { it.stage })
        assertEquals("Context for still-waiting", records[1].context)
        assertEquals("fixture-model", records[1].model)
        assertTrue(records[1].autoImages)
        assertEquals("text-saved-draft", DraftStorage.decode(prefs.getString("draft", "[]")!!).single().noteKey)
        context.deleteSharedPreferences("queue-process-death-fixture")
        Unit
    }
}
