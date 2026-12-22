package com.mknlabs.expensetracker.ai

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

data class UnifiedAddPromptEntry(
    val text: String,
    val timestampMillis: Long,
)

/**
 * Stores recent typed prompts from the unified add sheet for [WINDOW_MILLIS] (7 days).
 * Entries are newest-first, deduplicated case-insensitively, and capped at [MAX_ENTRIES].
 */
@Singleton
class UnifiedAddPromptHistory @Inject constructor(
    @AiUsageDataStore private val dataStore: DataStore<Preferences>,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeHistory(now: () -> Long = System::currentTimeMillis): Flow<List<UnifiedAddPromptEntry>> =
        dataStore.data.map { prefs ->
            prune(decode(prefs[KEY_ENTRIES]), now())
        }

    suspend fun record(
        text: String,
        now: Long = System.currentTimeMillis(),
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        dataStore.edit { prefs ->
            val fresh = prune(decode(prefs[KEY_ENTRIES]), now)
                .filterNot { it.text.equals(trimmed, ignoreCase = true) }
            val updated = (listOf(UnifiedAddPromptEntry(trimmed, now)) + fresh)
                .take(MAX_ENTRIES)
            prefs[KEY_ENTRIES] = encode(updated)
        }
    }

    suspend fun delete(
        text: String,
        now: Long = System.currentTimeMillis(),
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        dataStore.edit { prefs ->
            val updated = prune(decode(prefs[KEY_ENTRIES]), now)
                .filterNot { it.text.equals(trimmed, ignoreCase = true) }
            if (updated.isEmpty()) {
                prefs.remove(KEY_ENTRIES)
            } else {
                prefs[KEY_ENTRIES] = encode(updated)
            }
        }
    }

    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ENTRIES)
        }
    }

    private fun prune(entries: List<UnifiedAddPromptEntry>, now: Long): List<UnifiedAddPromptEntry> =
        entries.filter { now - it.timestampMillis in 0..WINDOW_MILLIS }

    private fun encode(entries: List<UnifiedAddPromptEntry>): String =
        buildJsonArray {
            entries.forEach { entry ->
                add(
                    buildJsonObject {
                        put(FIELD_TEXT, entry.text)
                        put(FIELD_TIMESTAMP, entry.timestampMillis)
                    }
                )
            }
        }.toString()

    private fun decode(raw: String?): List<UnifiedAddPromptEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray.mapNotNull { element ->
                val obj = element.jsonObject
                val text = obj[FIELD_TEXT]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val timestamp = obj[FIELD_TIMESTAMP]?.jsonPrimitive?.longOrNull
                    ?: return@mapNotNull null
                UnifiedAddPromptEntry(text = text, timestampMillis = timestamp)
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        const val WINDOW_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L
        const val MAX_ENTRIES: Int = 50
        private const val FIELD_TEXT = "text"
        private const val FIELD_TIMESTAMP = "timestampMillis"
        private val KEY_ENTRIES = stringPreferencesKey("unified_add_prompt_history")
    }
}
