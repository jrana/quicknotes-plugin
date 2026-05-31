package com.quicknotes.ui

import com.intellij.icons.AllIcons
import com.intellij.openapi.ui.Messages
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.SearchTextField
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.quicknotes.model.NoteModel
import com.quicknotes.state.QuickNotesAppState
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Font
import javax.swing.*
import javax.swing.event.DocumentEvent

/**
 * Left panel of the QuickNotes split view.
 *
 * Contains only:
 *  - A [SearchTextField] for live filtering (searches title + content)
 *  - A [JBList] showing all matching notes with title + preview
 *
 * Add / Delete / Prev / Next actions are now surfaced in the shared
 * [NoteEditorPanel] toolbar and routed here via public methods so that
 * [QuickNotesPanel] can wire them without introducing a circular dependency.
 */
class NoteListPanel(private val editorPanel: NoteEditorPanel) : JPanel(BorderLayout()) {

    private val listModel   = DefaultListModel<NoteModel>()
    private val noteList    = JBList(listModel)
    private val searchField = SearchTextField()

    /** Full, unfiltered list of notes — updated whenever state changes. */
    private var allNotes: List<NoteModel> = emptyList()

    init {
        setupUI()
        loadNotes()
    }

    // ── UI setup ───────────────────────────────────────────────────────────────

    private fun setupUI() {
        // Live search
        searchField.addDocumentListener(object : DocumentAdapter() {
            override fun textChanged(e: DocumentEvent) = filterNotes()
        })

        // Note list
        noteList.cellRenderer  = NoteListCellRenderer()
        noteList.selectionMode = ListSelectionModel.SINGLE_SELECTION
        noteList.addListSelectionListener { e ->
            if (!e.valueIsAdjusting) {
                noteList.selectedValue?.let { editorPanel.loadNote(it) }
            }
        }

        add(searchField,            BorderLayout.NORTH)
        add(JBScrollPane(noteList), BorderLayout.CENTER)
    }

    // ── Data operations ────────────────────────────────────────────────────────

    /** Reloads notes from persistent state and re-filters. Called on init and after sync. */
    fun loadNotes() {
        allNotes = QuickNotesAppState.getInstance().notes.toList()
        filterNotes()
        if (listModel.size > 0 && noteList.selectedIndex == -1) {
            noteList.selectedIndex = 0
        }
    }

    /** Refresh list, keeping the currently selected note selected if it still exists. */
    fun refreshList() {
        val selectedId = noteList.selectedValue?.id
        loadNotes()
        if (selectedId != null) {
            for (i in 0 until listModel.size) {
                if (listModel.getElementAt(i).id == selectedId) {
                    noteList.selectedIndex = i
                    return
                }
            }
        }
    }

    private fun filterNotes() {
        val query      = searchField.text.trim().lowercase()
        val selectedId = noteList.selectedValue?.id

        val filtered = if (query.isEmpty()) allNotes else allNotes.filter {
            it.title.lowercase().contains(query) || it.content.lowercase().contains(query)
        }

        listModel.clear()
        filtered.sortedBy { it.title.lowercase() }.forEach { listModel.addElement(it) }

        if (selectedId != null) {
            for (i in 0 until listModel.size) {
                if (listModel.getElementAt(i).id == selectedId) {
                    noteList.selectedIndex = i
                    return
                }
            }
        }
        if (listModel.size > 0 && noteList.selectedIndex == -1) noteList.selectedIndex = 0
    }

    // ── Public actions (called by QuickNotesPanel toolbar callbacks) ───────────

    fun addNote() {
        val state      = QuickNotesAppState.getInstance()
        val noteNumber = state.notes.size + 1
        val newNote    = NoteModel(title = "Note $noteNumber")
        state.notes.add(0, newNote)
        allNotes = state.notes.toList()
        filterNotes()
        for (i in 0 until listModel.size) {
            if (listModel.getElementAt(i).id == newNote.id) {
                noteList.selectedIndex = i
                break
            }
        }
    }

    fun deleteNote() {
        val selected = noteList.selectedValue ?: return
        val answer   = Messages.showYesNoDialog(
            "Delete \"${selected.title}\"?\nThis cannot be undone.",
            "Delete Note",
            Messages.getWarningIcon()
        )
        if (answer == Messages.YES) {
            QuickNotesAppState.getInstance().notes.removeAll { it.id == selected.id }
            allNotes = QuickNotesAppState.getInstance().notes.toList()
            filterNotes()
            if (listModel.size == 0) editorPanel.clearNote()
        }
    }

    fun navigatePrev() {
        val idx = noteList.selectedIndex
        if (idx > 0) {
            noteList.selectedIndex = idx - 1
            noteList.ensureIndexIsVisible(idx - 1)
        }
    }

    fun navigateNext() {
        val idx = noteList.selectedIndex
        if (idx < listModel.size - 1) {
            noteList.selectedIndex = idx + 1
            noteList.ensureIndexIsVisible(idx + 1)
        }
    }

    // ── Cell renderer ──────────────────────────────────────────────────────────

    private inner class NoteListCellRenderer : DefaultListCellRenderer() {
        override fun getListCellRendererComponent(
            list: JList<*>?, value: Any?, index: Int,
            isSelected: Boolean, cellHasFocus: Boolean
        ): Component {
            val label = super.getListCellRendererComponent(
                list, value, index, isSelected, cellHasFocus
            ) as JLabel

            if (value is NoteModel) {
                val preview = value.content.lines()
                    .firstOrNull { it.isNotBlank() }?.trim()?.take(55) ?: ""
                val previewHtml = if (preview.isNotEmpty())
                    "<br/><font color='#808080' size='2'>${escapeHtml(preview)}</font>"
                else ""
                val syncIcon = if (value.hasEvernoteGuid()) " ☁" else ""
                label.text   = "<html><b>${escapeHtml(value.title)}$syncIcon</b>$previewHtml</html>"
                label.font   = Font("JetBrains Mono", Font.PLAIN, 12)
                label.border = BorderFactory.createEmptyBorder(6, 8, 6, 8)
                label.icon   = null
            }
            return label
        }

        private fun escapeHtml(s: String) =
            s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }
}
