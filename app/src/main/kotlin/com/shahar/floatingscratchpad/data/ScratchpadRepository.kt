package com.shahar.floatingscratchpad.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shahar.floatingscratchpad.domain.ScratchpadDocument
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.scratchpadDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "floating_scratchpad_prefs",
)

/**
 * Abstraction over local scratchpad persistence supporting one or more independent
 * floating notes identified by `noteId`.
 */
interface ScratchpadStore {
    val documentFlow: Flow<ScratchpadDocument>
    val ephemeralModeFlow: Flow<Boolean>

    suspend fun getDocument(noteId: String = DEFAULT_NOTE_ID): ScratchpadDocument

    suspend fun isEphemeralModeEnabled(): Boolean

    suspend fun saveDocument(
        document: ScratchpadDocument,
        noteId: String = DEFAULT_NOTE_ID,
    )

    suspend fun clearDocument(
        clearedAtEpochMillis: Long,
        noteId: String = DEFAULT_NOTE_ID,
    )

    suspend fun clearAllDocuments(clearedAtEpochMillis: Long)

    suspend fun setEphemeralMode(enabled: Boolean)

    companion object {
        const val DEFAULT_NOTE_ID = "default"
    }
}

/**
 * Jetpack DataStore implementation storing scratchpad notes (keyed by `noteId`),
 * inline rich spans, and midnight ephemeral preference as lightweight local preferences.
 */
class DataStoreScratchpadRepository private constructor(
    private val dataStore: DataStore<Preferences>,
) : ScratchpadStore {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    override val documentFlow: Flow<ScratchpadDocument> =
        dataStore.data.map { prefs ->
            decodeDocument(
                prefs[noteKey(ScratchpadStore.DEFAULT_NOTE_ID)] ?: prefs[KEY_LEGACY_DOCUMENT_JSON],
            )
        }

    override val ephemeralModeFlow: Flow<Boolean> =
        dataStore.data.map { prefs -> prefs[KEY_EPHEMERAL_MODE] ?: false }

    override suspend fun getDocument(noteId: String): ScratchpadDocument {
        val prefs = dataStore.data.first()
        val raw =
            prefs[noteKey(noteId)]
                ?: if (noteId == ScratchpadStore.DEFAULT_NOTE_ID) {
                    prefs[KEY_LEGACY_DOCUMENT_JSON]
                } else {
                    null
                }
        return decodeDocument(raw)
    }

    override suspend fun isEphemeralModeEnabled(): Boolean = ephemeralModeFlow.first()

    override suspend fun saveDocument(
        document: ScratchpadDocument,
        noteId: String,
    ) {
        val encoded = json.encodeToString(document)
        dataStore.edit { prefs ->
            prefs[noteKey(noteId)] = encoded
            val ids = (prefs[KEY_NOTE_IDS] ?: emptySet()) + noteId
            prefs[KEY_NOTE_IDS] = ids
        }
    }

    override suspend fun clearDocument(
        clearedAtEpochMillis: Long,
        noteId: String,
    ) {
        saveDocument(
            document =
                ScratchpadDocument(
                    text = "",
                    spans = emptyList(),
                    updatedAtEpochMillis = clearedAtEpochMillis,
                ),
            noteId = noteId,
        )
    }

    override suspend fun clearAllDocuments(clearedAtEpochMillis: Long) {
        val emptyEncoded =
            json.encodeToString(
                ScratchpadDocument(
                    text = "",
                    spans = emptyList(),
                    updatedAtEpochMillis = clearedAtEpochMillis,
                ),
            )
        dataStore.edit { prefs ->
            val allIds = (prefs[KEY_NOTE_IDS] ?: emptySet()) + ScratchpadStore.DEFAULT_NOTE_ID
            for (id in allIds) {
                prefs[noteKey(id)] = emptyEncoded
            }
            prefs[KEY_LEGACY_DOCUMENT_JSON] = emptyEncoded
        }
    }

    override suspend fun setEphemeralMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_EPHEMERAL_MODE] = enabled
        }
    }

    private fun decodeDocument(rawJson: String?): ScratchpadDocument {
        if (rawJson.isNullOrBlank()) return ScratchpadDocument()
        return runCatching { json.decodeFromString<ScratchpadDocument>(rawJson) }
            .getOrDefault(ScratchpadDocument())
    }

    companion object {
        private val KEY_LEGACY_DOCUMENT_JSON = stringPreferencesKey("scratchpad_document_json")
        private val KEY_NOTE_IDS = stringSetPreferencesKey("scratchpad_note_ids")
        private val KEY_EPHEMERAL_MODE = booleanPreferencesKey("ephemeral_mode_enabled")

        private fun noteKey(noteId: String): Preferences.Key<String> =
            stringPreferencesKey("scratchpad_document_json_$noteId")

        @Volatile
        private var instance: DataStoreScratchpadRepository? = null

        fun getInstance(context: Context): DataStoreScratchpadRepository {
            return instance ?: synchronized(this) {
                instance ?: DataStoreScratchpadRepository(
                    context.applicationContext.scratchpadDataStore,
                ).also { instance = it }
            }
        }
    }
}
