package com.quicknotes.evernote

import com.evernote.auth.EvernoteAuth
import com.evernote.auth.EvernoteService as EvernoteApiService
import com.evernote.clients.ClientFactory
import com.evernote.clients.NoteStoreClient
import com.evernote.edam.notestore.NoteFilter
import com.evernote.edam.type.Note
import com.evernote.edam.type.Notebook
import com.quicknotes.model.NoteModel
import com.quicknotes.state.QuickNotesAppState

/**
 * Handles all Evernote API operations against the "QuickNotes" notebook.
 *
 * Uses the high-level [NoteStoreClient] from the Evernote Java SDK which
 * wraps the raw Apache Thrift client and manages the authentication token.
 *
 * This class is intentionally thin — it translates between [NoteModel] and
 * Evernote's [Note] type, and delegates all network calls to the SDK.
 */
class EvernoteNoteService private constructor() {

    companion object {
        const val NOTEBOOK_NAME = "QuickNotes"

        /** Cached GUID of the "QuickNotes" notebook to avoid repeated list calls. */
        @Volatile
        private var cachedNotebookGuid: String? = null

        private val instance = EvernoteNoteService()

        @JvmStatic
        fun getInstance(): EvernoteNoteService = instance
    }

    // ── Client factory ─────────────────────────────────────────────────────────

    /**
     * Creates a [NoteStoreClient] using credentials from [QuickNotesAppState].
     * Returns null if not authenticated.
     */
    private fun buildClient(): NoteStoreClient? {
        val state = QuickNotesAppState.getInstance()
        if (!state.hasEvernoteToken()) return null

        val auth = EvernoteAuth(EvernoteApiService.PRODUCTION, state.evernoteToken).also {
            if (state.hasNoteStoreUrl()) it.setNoteStoreUrl(state.evernoteNoteStoreUrl)
        }
        return ClientFactory(auth).createNoteStoreClient()
    }

    // ── Notebook ───────────────────────────────────────────────────────────────

    /**
     * Ensures the "QuickNotes" notebook exists in Evernote.
     * Returns the notebook GUID, or null on failure.
     */
    fun ensureNotebook(): String? {
        cachedNotebookGuid?.let { return it }
        val client = buildClient() ?: return null

        val existing = client.listNotebooks().find { it.name == NOTEBOOK_NAME }
        val guid = existing?.guid ?: run {
            client.createNotebook(Notebook().apply { name = NOTEBOOK_NAME }).guid
        }
        cachedNotebookGuid = guid
        return guid
    }

    /** Invalidates the cached notebook GUID (e.g., after disconnect). */
    fun resetCache() {
        cachedNotebookGuid = null
    }

    // ── Push (local → Evernote) ────────────────────────────────────────────────

    /**
     * Creates or updates an Evernote note for [note].
     * Sets [NoteModel.evernoteGuid] on success.
     * @return the Evernote GUID, or null on failure.
     */
    fun pushNote(note: NoteModel): String? {
        val client       = buildClient()       ?: return null
        val notebookGuid = ensureNotebook()    ?: return null
        val enml         = toEnml(note.content)

        return if (note.hasEvernoteGuid()) {
            tryUpdate(client, note, enml) ?: create(client, note, notebookGuid, enml)
        } else {
            create(client, note, notebookGuid, enml)
        }
    }

    private fun tryUpdate(client: NoteStoreClient, note: NoteModel, enml: String): String? {
        return try {
            val enNote = Note().apply {
                guid    = note.evernoteGuid
                title   = sanitise(note.title)
                content = enml
            }
            client.updateNote(enNote)
            note.evernoteGuid
        } catch (_: Exception) {
            null  // Note may have been deleted — caller will create a fresh one
        }
    }

    private fun create(
        client: NoteStoreClient,
        note: NoteModel,
        notebookGuid: String,
        enml: String
    ): String? {
        return try {
            val enNote = Note().apply {
                title            = sanitise(note.title)
                content          = enml
                this.notebookGuid = notebookGuid
            }
            client.createNote(enNote).guid
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    // ── Fetch (Evernote → local) ───────────────────────────────────────────────

    /**
     * Returns all notes from the "QuickNotes" notebook as [NoteModel] objects.
     */
    fun fetchAllNotes(): List<NoteModel> {
        val client       = buildClient()    ?: return emptyList()
        val notebookGuid = ensureNotebook() ?: return emptyList()

        val filter    = NoteFilter().apply { this.notebookGuid = notebookGuid }
        val noteList  = client.findNotes(filter, 0, 250)

        return noteList.notes?.mapNotNull { stub ->
            try {
                val full = client.getNote(stub.guid, true, false, false, false)
                NoteModel(
                    title        = full.title  ?: "Untitled",
                    content      = fromEnml(full.content ?: ""),
                    evernoteGuid = full.guid   ?: "",
                    createdAt    = full.created,
                    updatedAt    = full.updated
                )
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        } ?: emptyList()
    }

    // ── ENML conversions ───────────────────────────────────────────────────────

    /**
     * Wraps plain text in the Evernote Markup Language envelope.
     * Characters that are illegal in XML are escaped; newlines become `<br/>`.
     */
    private fun toEnml(text: String): String {
        val escaped = text
            .replace("&",  "&amp;")
            .replace("<",  "&lt;")
            .replace(">",  "&gt;")
            .replace("\"", "&quot;")
            .replace("\n", "<br/>")
            .replace("\t", "&nbsp;&nbsp;&nbsp;&nbsp;")

        return """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE en-note SYSTEM "http://xml.evernote.com/pub/enml2.dtd">
<en-note style="font-family:monospace;white-space:pre-wrap;">$escaped</en-note>"""
    }

    /**
     * Converts ENML back to plain text by stripping XML tags and unescaping entities.
     */
    private fun fromEnml(enml: String): String = enml
        .replace(Regex("<br\\s*/?>",            RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<div[^>]*>",            RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<p[^>]*>",              RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"),              "")
        .replace("&amp;",  "&")
        .replace("&lt;",   "<")
        .replace("&gt;",   ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()

    /** Evernote titles must be 1–255 non-whitespace characters. */
    private fun sanitise(title: String): String =
        title.trim().ifEmpty { "Untitled Note" }.take(255)
}
