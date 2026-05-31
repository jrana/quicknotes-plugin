package com.quicknotes.state

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.RoamingType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.util.xmlb.XmlSerializerUtil
import com.intellij.util.xmlb.annotations.XCollection
import com.quicknotes.model.NoteModel
import com.quicknotes.ui.QuickNotesSettingsPanel

/**
 * Application-level persistent state for QuickNotes.
 *
 * Stored in: <IDE config dir>/options/quicknotes.xml
 * Shared across all open projects.
 *
 * Global formatting settings (fontSize, fontColor, showLineNumbers) apply to
 * the editor for all notes — there is no per-note formatting.
 */
@State(
    name = "QuickNotesAppState",
    storages = [Storage("quicknotes.xml", roamingType = RoamingType.DISABLED)]
)
@Service(Service.Level.APP)
class QuickNotesAppState : PersistentStateComponent<QuickNotesAppState> {

    /** All notes, ordered by most recently updated first after loading. */
    @get:XCollection(style = XCollection.Style.v2)
    var notes: MutableList<NoteModel> = mutableListOf()

    // ── Global formatting ──────────────────────────────────────────────────────

    /** Editor font size in points (8–72). */
    var fontSize: Int    = QuickNotesSettingsPanel.DEFAULT_FONT_SIZE

    /**
     * Editor text colour as a CSS hex string, e.g. "#BBBBBB".
     * Default is a light grey that works well in both Darcula and Light themes.
     */
    var fontColor: String = QuickNotesSettingsPanel.DEFAULT_FONT_COLOR

    /** Whether the line-number gutter is visible. */
    var showLineNumbers: Boolean = QuickNotesSettingsPanel.DEFAULT_SHOW_LINE_NUMBERS

    /** Paint every other line with a distinct background colour. */
    var showAlternateLineBackground: Boolean = QuickNotesSettingsPanel.DEFAULT_SHOW_ALT_BG

    /**
     * Background colour for even-indexed lines when [showAlternateLineBackground] is true.
     * Stored as a CSS hex string (e.g. "#2A2A2E").
     */
    var alternateLineColor: String = QuickNotesSettingsPanel.DEFAULT_ALT_BG_COLOR

    /**
     * When true the editor pane renders with [editorBackgroundColor] instead of
     * the IDE-theme default.
     */
    var useCustomEditorBackground: Boolean = QuickNotesSettingsPanel.DEFAULT_CUSTOM_EDITOR_BG

    /**
     * Custom editor background colour as a CSS hex string (e.g. "#1E1E1E").
     * Only applied when [useCustomEditorBackground] is true.
     */
    var editorBackgroundColor: String = QuickNotesSettingsPanel.DEFAULT_EDITOR_BG_COLOR

    // ── Evernote credentials ───────────────────────────────────────────────────

    /** OAuth 1.0a access token. Empty = not connected. */
    var evernoteToken: String = ""

    /** Evernote NoteStore URL returned during OAuth. */
    var evernoteNoteStoreUrl: String = ""

    // ── Helpers ────────────────────────────────────────────────────────────────

    fun hasEvernoteToken(): Boolean = evernoteToken.isNotEmpty()
    fun hasNoteStoreUrl(): Boolean = evernoteNoteStoreUrl.isNotEmpty()

    // ── PersistentStateComponent ───────────────────────────────────────────────

    override fun getState(): QuickNotesAppState = this

    override fun loadState(state: QuickNotesAppState) {
        XmlSerializerUtil.copyBean(state, this)
    }

    companion object {
        @JvmStatic
        fun getInstance(): QuickNotesAppState =
            ApplicationManager.getApplication().getService(QuickNotesAppState::class.java)
    }
}
