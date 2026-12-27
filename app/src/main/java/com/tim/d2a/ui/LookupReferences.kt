package com.tim.d2a.ui

import com.tim.d2a.data.DictionaryEntry
import org.json.JSONArray
import org.json.JSONObject

/** Save the selected word's references independently of the input and generation queue. */
internal object LookupReferences {
    fun encode(entries: List<DictionaryEntry>): String = JSONArray().apply {
        entries.filterNot { it.definition.trim().startsWith("@@@LINK=", true) }.distinct().forEach { entry ->
            put(JSONObject().put("word", entry.headword).put("pos", entry.partOfSpeech)
                .put("definition", entry.definition).put("example", entry.example).put("source", entry.source))
        }
    }.toString()

    fun decode(encoded: String): List<DictionaryEntry> {
        val array = JSONArray(encoded)
        return (0 until array.length()).map { index ->
            val entry = array.getJSONObject(index)
            DictionaryEntry(entry.getString("word"), entry.getString("pos"), entry.getString("definition"),
                entry.getString("example"), entry.getString("source"))
        }
    }
}
