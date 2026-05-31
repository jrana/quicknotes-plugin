package com.quicknotes.ui

import com.intellij.icons.AllIcons
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import com.quicknotes.model.NoteModel
import com.quicknotes.state.QuickNotesAppState
import java.awt.*
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.InputMethodEvent
import java.awt.event.InputMethodListener
import javax.swing.*
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.text.SimpleAttributeSet
import javax.swing.text.StyleConstants

/**
 * Right panel of the QuickNotes split view.
 *
 * **Toolbar (left → right):**
 * [≡ Toggle] | [➕ Add] [🗑 Delete] [◀ Prev] [▶ Next] | [⚙ Settings] | [⟳ Evernote]
 *
 * **Rich text formatting toolbar (below title bar):**
 * [B] [I] [U] [S̶] | [A] [▐] | [Style ▾]
 *
 * ## Storage format
 * Plain text notes: stored verbatim in [NoteModel.content].
 * Rich text notes:  stored as `"RTF:" + Base64(RTFEditorKit output)` in [NoteModel.content].
 *
 * The `"RTF:"` prefix is the discriminant that [loadNote] uses to decide how to
 * deserialise. [isRichContent] is set to `true` the first time the user applies
 * any formatting via [RichTextToolbar] (or when loading an existing RTF note).
 * Once set, every auto-save writes RTF.
 *
 * ## CJK / IME safety
 * The [isComposing] flag is set via an [InputMethodListener]. While composing,
 * auto-save and global attribute writes are suppressed to prevent the composing
 * buffer from being flushed or corrupted.
 */
class NoteEditorPanel(
    private val onNoteUpdated:   () -> Unit,
    private val onSyncRequested: () -> Unit,
    private val onAddNote:       () -> Unit,
    private val onDeleteNote:    () -> Unit,
    private val onPrevNote:      () -> Unit,
    private val onNextNote:      () -> Unit,
    private val onToggleList:    () -> Unit
) : JPanel(BorderLayout()) {

    // ── State ──────────────────────────────────────────────────────────────────

    private var currentNote:    NoteModel? = null
    private var isLoadingNote = false
    /** True once the current note has rich-text formatting baked into its document. */
    private var isRichContent = false
    private var autoSaveTimer: Timer? = null
    /** True while a CJK (or other) IME is composing — guards save and attribute operations. */
    private var isComposing   = false

    // ── Subcomponents ──────────────────────────────────────────────────────────

    private val titleField       = JTextField("Select or create a note")
    private val textPane         = AlternatingLineTextPane()
    private val lineNumberGutter : LineNumberGutter
    private val scrollPane       : JBScrollPane
    private val richTextToolbar  : RichTextToolbar

    /** Toggle button — first in toolbar; icon reflects current list visibility. */
    private val listToggleBtn = JButton(AllIcons.Actions.Collapseall).apply {
        toolTipText         = "Hide note list"
        isBorderPainted     = false
        isContentAreaFilled = false
        isFocusPainted      = false
        preferredSize       = Dimension(26, 26)
    }

    init {
        lineNumberGutter = LineNumberGutter(textPane)
        scrollPane       = JBScrollPane(textPane).apply { setRowHeaderView(lineNumberGutter) }
        richTextToolbar  = RichTextToolbar(textPane) { isRichContent = true }
        setupUI()
        applyGlobalFormatting()
    }

    // ── UI setup ───────────────────────────────────────────────────────────────

    private fun setupUI() {
        titleField.apply {
            font   = Font("JetBrains Mono", Font.BOLD, 13)
            border = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0,
                    JBUI.CurrentTheme.CustomFrameDecorations.separatorForeground()),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)
            )
            isEnabled = false
            addActionListener { saveTitleChange() }
            addFocusListener(object : FocusAdapter() {
                override fun focusLost(e: FocusEvent?) = saveTitleChange()
            })
        }

        // IME composing guard — keeps CJK input stable
        textPane.apply {
            isEnabled = false
            setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, emptySet())
            addInputMethodListener(object : InputMethodListener {
                override fun inputMethodTextChanged(e: InputMethodEvent) {
                    val composing = e.text?.let { it.endIndex - e.committedCharacterCount } ?: 0
                    isComposing = composing > 0
                }
                override fun caretPositionChanged(e: InputMethodEvent) = Unit
            })
        }

        // Auto-save listener — stays attached for the lifetime of the document object
        textPane.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?)  = scheduleAutoSave()
            override fun removeUpdate(e: DocumentEvent?)  = scheduleAutoSave()
            override fun changedUpdate(e: DocumentEvent?) = Unit
        })

        // Layout:
        //   headerPanel (NORTH): [main toolbar] + [title field]
        //   editorArea  (CENTER): [rich-text toolbar] + [scroll pane]
        val headerPanel = JPanel(BorderLayout()).apply {
            add(buildToolbar(), BorderLayout.NORTH)
            add(titleField,     BorderLayout.CENTER)
        }
        val editorArea = JPanel(BorderLayout()).apply {
            add(richTextToolbar, BorderLayout.NORTH)
            add(scrollPane,      BorderLayout.CENTER)
        }

        lineNumberGutter.isVisible = QuickNotesAppState.getInstance().showLineNumbers

        add(headerPanel, BorderLayout.NORTH)
        add(editorArea,  BorderLayout.CENTER)
    }

    private fun buildToolbar(): JPanel = JPanel(FlowLayout(FlowLayout.LEFT, 4, 3)).apply {

        // ── Toggle list visibility (first position) ───────────────────────────
        listToggleBtn.addActionListener { onToggleList() }
        add(listToggleBtn)

        add(vSep())

        // ── Note actions ─────────────────────────────────────────────────────
        add(iconBtn(AllIcons.General.Add,        "Add note")       { onAddNote() })
        add(iconBtn(AllIcons.General.Remove,     "Delete note")    { onDeleteNote() })
        add(Box.createHorizontalStrut(2))
        add(iconBtn(AllIcons.General.ArrowLeft,  "Previous note")  { onPrevNote() })
        add(iconBtn(AllIcons.General.ArrowRight, "Next note")      { onNextNote() })

        add(vSep())

        // ── Settings ──────────────────────────────────────────────────────────
        add(JButton("⚙ Settings").apply {
            preferredSize = Dimension(95, 24)
            addActionListener { openSettings() }
        })

        add(vSep())

        // ── Evernote sync ─────────────────────────────────────────────────────
        add(JButton("⟳ Evernote").apply {
            preferredSize = Dimension(95, 24)
            addActionListener { onSyncRequested() }
        })
    }

    private fun iconBtn(icon: Icon, tooltip: String, action: () -> Unit) =
        JButton(icon).apply {
            toolTipText         = tooltip
            isBorderPainted     = false
            isContentAreaFilled = false
            isFocusPainted      = false
            preferredSize       = Dimension(26, 26)
            addActionListener { action() }
        }

    private fun vSep() = JSeparator(SwingConstants.VERTICAL).apply {
        preferredSize = Dimension(1, 20)
    }

    // ── List toggle visual feedback ────────────────────────────────────────────

    /**
     * Updates the toggle button icon/tooltip to reflect the current list visibility.
     * Called by [QuickNotesPanel] after each toggle so the button always matches reality.
     */
    fun updateListToggleState(listIsVisible: Boolean) {
        listToggleBtn.icon        = if (listIsVisible) AllIcons.Actions.Collapseall
                                    else               AllIcons.Actions.Expandall
        listToggleBtn.toolTipText = if (listIsVisible) "Hide note list" else "Show note list"
    }

    // ── Settings dialog ────────────────────────────────────────────────────────

    private fun openSettings() {
        val dialog = object : DialogWrapper(this, true) {
            private val settingsPanel = QuickNotesSettingsPanel()
            init {
                title = "QuickNotes Settings"
                settingsPanel.reset()
                init()
            }
            override fun createCenterPanel(): JComponent = settingsPanel
            override fun doOKAction() {
                settingsPanel.apply()
                super.doOKAction()
            }
        }
        if (dialog.showAndGet()) {
            applyGlobalFormatting()
        }
    }

    // ── Public API ─────────────────────────────────────────────────────────────

    /**
     * Load a note into the editor.
     *
     * If the note's [NoteModel.content] starts with `"RTF:"` the rest is decoded as
     * Base64 RTF bytes and fed into the document via [RTFEditorKit].
     * Otherwise the content is treated as plain UTF-8 text.
     *
     * Auto-save is suppressed during load via [isLoadingNote].
     */
    fun loadNote(note: NoteModel) {
        isLoadingNote = true
        try {
            currentNote          = note
            titleField.text      = note.title
            titleField.isEnabled = true
            textPane.isEnabled   = true
            val doc = textPane.document

            when {
                // ── New custom format: all attributes preserved ───────────────────
                note.content.startsWith(RichTextSerializer.MARKER_RICH2) -> {
                    isRichContent = true
                    try {
                        RichTextSerializer.deserialize(
                            note.content,
                            textPane.styledDocument
                        )
                    } catch (_: Exception) {
                        isRichContent = false
                        textPane.text = note.content
                        applyGlobalFormatting()
                    }
                }

                // ── Legacy RTF format (bold/italic/underline only) ───────────────
                // Loads via RTFEditorKit; on the next save the note is re-written
                // in RICH2 format automatically.
                note.content.startsWith(RichTextSerializer.MARKER_RTF) -> {
                    isRichContent = true
                    try {
                        val bytes = java.util.Base64.getDecoder()
                            .decode(note.content.substring(RichTextSerializer.MARKER_RTF.length))
                        val userLen = (doc.length - 1).coerceAtLeast(0)
                        if (userLen > 0) doc.remove(0, userLen)
                        javax.swing.text.rtf.RTFEditorKit()
                            .read(java.io.ByteArrayInputStream(bytes), doc, 0)
                    } catch (_: Exception) {
                        isRichContent = false
                        textPane.text = note.content
                        applyGlobalFormatting()
                    }
                }

                // ── Plain text ─────────────────────────────────────────────────────
                else -> {
                    isRichContent = false
                    textPane.text = note.content
                    applyGlobalFormatting()
                }
            }

            if (doc.length > 0) textPane.caretPosition = 0
            lineNumberGutter.updateLineNumbers()
        } finally {
            isLoadingNote = false
        }
    }

    /** Clear the editor (called when all notes are deleted). */
    fun clearNote() {
        currentNote          = null
        isRichContent        = false
        titleField.text      = "Select or create a note"
        titleField.isEnabled = false
        textPane.text        = ""
        textPane.isEnabled   = false
        lineNumberGutter.updateLineNumbers()
    }

    /**
     * Re-applies global formatting from [QuickNotesAppState].
     *
     * For **plain-text** notes: sets font family, size, and colour on every character.
     * For **rich-text** notes: only updates the component-level font and foreground
     * (which serves as the default for new typing) — per-character RTF attributes
     * stored in the document are left intact.
     */
    fun applyGlobalFormatting() {
        val state = QuickNotesAppState.getInstance()
        val size  = state.fontSize
        val color = parseHexColor(state.fontColor)

        lineNumberGutter.isVisible = state.showLineNumbers

        // Editor background
        val editorBg: Color = if (state.useCustomEditorBackground)
            parseHexColor(state.editorBackgroundColor)
        else
            UIUtil.getTextFieldBackground()
        textPane.background = editorBg

        val font = Font("JetBrains Mono", Font.PLAIN, size)
        textPane.font       = font
        textPane.foreground = color

        // For plain-text notes, stamp global attributes onto every character so
        // the user's font-size / colour settings take effect immediately.
        // For rich-text notes we skip this to preserve per-character formatting.
        if (!isComposing && !isRichContent) {
            val attrs = SimpleAttributeSet().also {
                StyleConstants.setFontFamily(it, "JetBrains Mono")
                StyleConstants.setFontSize(it, size)
                StyleConstants.setForeground(it, color)
            }
            textPane.styledDocument.setCharacterAttributes(0, textPane.document.length, attrs, false)
        }

        lineNumberGutter.setEditorFont(font)
        lineNumberGutter.updateLineNumbers()
        textPane.repaint()
        scrollPane.revalidate()
        scrollPane.repaint()
    }

    // ── Internal helpers ───────────────────────────────────────────────────────

    private fun scheduleAutoSave() {
        if (isLoadingNote || isComposing) return
        autoSaveTimer?.stop()
        autoSaveTimer = Timer(500) { saveCurrentNote() }.also {
            it.isRepeats = false
            it.start()
        }
    }

    /**
     * Persists the current note to [QuickNotesAppState].
     *
     * Rich-text notes are serialised via [RTFEditorKit] and stored as
     * `"RTF:" + Base64(bytes)`.  Plain-text notes are stored verbatim.
     */
    private fun saveCurrentNote() {
        val note  = currentNote ?: return
        val state = QuickNotesAppState.getInstance()

        note.content = if (isRichContent) {
            try {
                RichTextSerializer.serialize(textPane.styledDocument)
            } catch (_: Exception) {
                textPane.text   // fallback to plain text if serialisation fails
            }
        } else {
            textPane.text
        }

        note.updatedAt = System.currentTimeMillis()
        val idx = state.notes.indexOfFirst { it.id == note.id }
        if (idx >= 0) state.notes[idx] = note
    }

    private fun saveTitleChange() {
        val note     = currentNote ?: return
        val newTitle = titleField.text.trim().ifEmpty { "Untitled Note" }
        if (newTitle == note.title) return
        note.title     = newTitle
        note.updatedAt = System.currentTimeMillis()
        val state = QuickNotesAppState.getInstance()
        val idx   = state.notes.indexOfFirst { it.id == note.id }
        if (idx >= 0) state.notes[idx] = note
        onNoteUpdated()
    }

    private fun parseHexColor(hex: String): Color = try {
        Color.decode(hex)
    } catch (_: Exception) {
        UIUtil.getLabelForeground()
    }
}
