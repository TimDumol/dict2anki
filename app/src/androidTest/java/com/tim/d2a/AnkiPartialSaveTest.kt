package com.tim.d2a

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tim.d2a.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AnkiPartialSaveTest {
    @Test fun retryAfterCardMoveFailureReusesInsertedNoteAcrossClientInstances() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = Uri.parse("content://com.tim.d2a.anki-fixtures")
        context.contentResolver.call(root, "reset", null, android.os.Bundle().apply { putString("fields", AnkiStudyNoteSpec.fields.joinToString(AnkiStudyNoteSpec.FIELD_SEPARATOR)) })
        val noteKey = "partial-save-${System.nanoTime()}"
        val card = CardDraft("tarde", "Llegué [[tarde]].", "late", "", "", "", "", "I arrived [[late]].", "tarde", noteKey = noteKey, imageFilename = "dictanki_${java.util.UUID.randomUUID()}.png")
        val destination = AnkiDestination(AnkiDeck(101, "Spanish"), 42, AnkiStudyNoteSpec.MODEL_NAME)
        fun client() = object : AnkiDroidClient(context, "com.tim.d2a.anki-fixtures") {
            override fun isInstalled() = true
            override fun hasPermission() = true
        }
        val image = java.io.File(context.filesDir, "images/${card.imageFilename}")
        image.parentFile?.mkdirs()
        image.writeBytes(byteArrayOf(1, 2, 3))
        try {
            val failure = runCatching { client().addNote(destination, card) }.exceptionOrNull()
            assertTrue(failure?.message.orEmpty().contains("could not move every card"))
            assertTrue(image.delete())

            assertEquals(9001L, client().addNote(destination, card))
            val stats = context.contentResolver.call(root, "stats", null, null)!!
            assertEquals(1, stats.getInt("inserted"))
            assertEquals(1, stats.getInt("mediaImports"))
        } finally {
            image.delete()
            context.getSharedPreferences("anki_save_receipts", Context.MODE_PRIVATE)
                .edit().remove(noteKey).commit()
        }
        Unit
    }
}
