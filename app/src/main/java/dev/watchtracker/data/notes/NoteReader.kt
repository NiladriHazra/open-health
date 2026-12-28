package dev.watchtracker.data.notes

import android.content.Context
import dev.watchtracker.data.AiGatewayClient
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.domain.notes.NoteDoc
import dev.watchtracker.domain.notes.NoteFacts
import dev.watchtracker.domain.notes.NoteParsing

/** Why a note can't be read by the AI right now. */
enum class ReaderBlock { NO_CONSENT, NO_KEY }

/** Reads a note with the AI coach model and returns structured facts. Respects the AI consent setting. */
class NoteReader(context: Context) {
    private val settings = SettingsStore(context.applicationContext)
    private val client = AiGatewayClient.forApp(context)

    /** Null when the AI may be used; otherwise why not. */
    fun blocked(): ReaderBlock? = when {
        !settings.aiConsent -> ReaderBlock.NO_CONSENT
        !client.isConfigured -> ReaderBlock.NO_KEY
        else -> null
    }

    suspend fun read(doc: NoteDoc): NoteFacts {
        val json = client.generateJson(NoteParsing.SYSTEM_PROMPT, NoteParsing.prompt(doc.date, doc.plainText()), "note_facts", NoteParsing.SCHEMA)
        return NoteParsing.parse(json)
    }
}
