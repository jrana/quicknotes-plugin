package com.quicknotes.evernote

import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.ui.Messages
import com.quicknotes.state.QuickNotesAppState
import javax.swing.SwingUtilities

/**
 * Orchestrates two-way sync between QuickNotes and Evernote.
 *
 * Sync algorithm:
 *  1. Fetch all notes from the "QuickNotes" Evernote notebook
 *  2. For each local note → push to Evernote (create or update)
 *  3. For each Evernote note not present locally → import as new [NoteModel]
 *
 * All network work runs on a [Task.Backgroundable] thread with a visible
 * progress indicator in the IDE status bar. UI callbacks are dispatched back
 * to the Event Dispatch Thread via [SwingUtilities.invokeLater].
 */
class EvernoteSyncManager private constructor() {

    companion object {
        private val instance = EvernoteSyncManager()

        @JvmStatic
        fun getInstance(): EvernoteSyncManager = instance
    }

    /**
     * Entry point. Checks authentication; prompts to connect if needed.
     *
     * @param onComplete Lambda called on the EDT after sync completes (success or failure).
     *                   Typically used to refresh the note-list UI.
     */
    fun sync(onComplete: () -> Unit) {
        if (!EvernoteAuthManager.getInstance().isAuthenticated()) {
            val answer = Messages.showYesNoDialog(
                "QuickNotes is not yet connected to Evernote.\n\n" +
                "Click Yes to authorize in your browser — it takes about 30 seconds.",
                "Connect to Evernote",
                Messages.getQuestionIcon()
            )
            if (answer == Messages.YES) {
                doAuthenticate(onComplete)
            }
            return
        }
        doSync(onComplete)
    }

    // ── Authentication task ────────────────────────────────────────────────────

    private fun doAuthenticate(onComplete: () -> Unit) {
        ProgressManager.getInstance().run(object : Task.Backgroundable(
            null,
            "Connecting to Evernote…",
            false
        ) {
            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                indicator.text = "Waiting for browser authorization…"

                val ok = EvernoteAuthManager.getInstance().authenticate()

                SwingUtilities.invokeLater {
                    if (ok) {
                        Messages.showInfoMessage(
                            "Connected to Evernote successfully! Starting sync…",
                            "QuickNotes"
                        )
                        doSync(onComplete)
                    } else {
                        Messages.showErrorDialog(
                            "Could not connect to Evernote.\n" +
                            "• Make sure you have set your Consumer Key and Secret in EvernoteAuthManager.\n" +
                            "• Check your internet connection and try again.",
                            "Evernote Connection Failed"
                        )
                    }
                }
            }
        })
    }

    // ── Sync task ──────────────────────────────────────────────────────────────

    private fun doSync(onComplete: () -> Unit) {
        ProgressManager.getInstance().run(object : Task.Backgroundable(
            null,
            "Syncing with Evernote…",
            false
        ) {
            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = false

                try {
                    val noteService = EvernoteNoteService.getInstance()
                    val state       = QuickNotesAppState.getInstance()

                    // ── Step 1: Fetch remote notes ─────────────────────────
                    indicator.text     = "Fetching notes from Evernote…"
                    indicator.fraction = 0.05
                    val remoteNotes   = noteService.fetchAllNotes()
                    val remoteByGuid  = remoteNotes.associateBy { it.evernoteGuid }

                    // ── Step 2: Push all local notes ───────────────────────
                    val localCount = state.notes.size.coerceAtLeast(1)
                    state.notes.forEachIndexed { idx, localNote ->
                        indicator.text     = "Uploading: ${localNote.title}"
                        indicator.fraction = 0.1 + 0.65 * (idx.toDouble() / localCount)

                        val guid = noteService.pushNote(localNote)
                        if (guid != null && !localNote.hasEvernoteGuid()) {
                            localNote.evernoteGuid = guid
                        }
                    }

                    // ── Step 3: Import new remote notes ────────────────────
                    indicator.text     = "Importing new notes from Evernote…"
                    indicator.fraction = 0.80
                    val localGuids = state.notes.map { it.evernoteGuid }.toSet()
                    var imported   = 0
                    for (remote in remoteNotes) {
                        if (remote.evernoteGuid !in localGuids) {
                            state.notes.add(0, remote)
                            imported++
                        }
                    }

                    indicator.fraction = 1.0
                    val summary = buildString {
                        append("Sync complete!\n")
                        append("• ${state.notes.size} note(s) in sync\n")
                        if (imported > 0) append("• $imported note(s) imported from Evernote")
                    }

                    SwingUtilities.invokeLater {
                        Messages.showInfoMessage(summary, "Evernote Sync")
                        onComplete()
                    }

                } catch (e: Exception) {
                    e.printStackTrace()
                    SwingUtilities.invokeLater {
                        Messages.showErrorDialog(
                            "Sync failed: ${e.message ?: "Unknown error"}\n\n" +
                            "Please verify your Evernote connection and try again.",
                            "Evernote Sync Error"
                        )
                        onComplete()
                    }
                }
            }
        })
    }
}
