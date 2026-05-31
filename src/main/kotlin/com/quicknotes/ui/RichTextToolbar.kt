package com.quicknotes.ui

import com.intellij.util.ui.JBUI
import java.awt.*
import java.awt.event.ActionEvent
import javax.swing.*
import javax.swing.event.CaretEvent
import javax.swing.text.SimpleAttributeSet
import javax.swing.text.StyleConstants

/**
 * Rich-text formatting toolbar, mounted directly above the editor scroll pane.
 *
 * **Controls (left → right):**
 * [B] [I] [U] [S̶] | [A text-colour] [▐ highlight] | [Style combo]
 *
 * ## Toggle semantics
 * Each format toggle reflects the attributes of the character at the caret.
 * When text is selected, the first character's attributes set the initial state.
 * Clicking a toggle applies (or removes) the attribute to the entire selection,
 * or sets the input-character attributes when nothing is selected (so the next
 * typed character inherits the new style).
 *
 * ## Keyboard shortcuts (registered on the parent [JTextPane])
 * - **Ctrl+B** — Bold
 * - **Ctrl+I** — Italic
 * - **Ctrl+U** — Underline
 *
 * @param textPane        The editor this toolbar controls.
 * @param onFormatApplied Called whenever any formatting action is applied, so the
 *                        owner can mark the note as rich-content and switch to RTF
 *                        serialisation on the next auto-save.
 */
class RichTextToolbar(
    private val textPane: JTextPane,
    private val onFormatApplied: () -> Unit
) : JPanel(FlowLayout(FlowLayout.LEFT, 2, 2)) {

    // ── Toggle buttons ─────────────────────────────────────────────────────────

    private val boldBtn   = fmtToggle("<html><b>B</b></html>",   "Bold (Ctrl+B)")
    private val italicBtn = fmtToggle("<html><i>I</i></html>",   "Italic (Ctrl+I)")
    private val underBtn  = fmtToggle("<html><u>U</u></html>",   "Underline (Ctrl+U)")
    private val strikeBtn = fmtToggle("<html><s>S</s></html>",   "Strikethrough")

    // ── Colour buttons ─────────────────────────────────────────────────────────

    private val textColorBtn = JButton("A").apply {
        toolTipText    = "Text colour"
        preferredSize  = Dimension(30, 24)
        font           = Font("JetBrains Mono", Font.BOLD, 12)
        isFocusPainted = false
    }
    private var currentTextColor: Color = Color.decode("#BBBBBB")

    private val hlColorBtn = JButton("▐").apply {
        toolTipText    = "Highlight colour"
        preferredSize  = Dimension(30, 24)
        font           = Font("JetBrains Mono", Font.BOLD, 12)
        isFocusPainted = false
    }
    private var currentHlColor: Color = Color.decode("#FFD700")

    // ── Style combo ────────────────────────────────────────────────────────────

    private val styleCombo = JComboBox(arrayOf("Normal", "Heading 1", "Heading 2", "Heading 3")).apply {
        preferredSize = Dimension(110, 24)
        toolTipText   = "Paragraph style"
        font          = Font("JetBrains Mono", Font.PLAIN, 11)
        isFocusable   = false
    }

    /** Blocks caret-listener updates from firing toggle actions. */
    private var syncing = false

    // ── Init ───────────────────────────────────────────────────────────────────

    init {
        border = BorderFactory.createMatteBorder(
            0, 0, 1, 0,
            JBUI.CurrentTheme.CustomFrameDecorations.separatorForeground()
        )
        buildUI()
        wireActions()
        installShortcuts()
        textPane.addCaretListener { _: CaretEvent -> syncToggles() }
        refreshTextColorBtn()
        refreshHlColorBtn()
    }

    // ── Layout ─────────────────────────────────────────────────────────────────

    private fun buildUI() {
        add(boldBtn); add(italicBtn); add(underBtn); add(strikeBtn)
        add(sep())
        add(textColorBtn)
        add(hlColorBtn)
        add(sep())
        add(styleCombo)
    }

    // ── Action wiring ──────────────────────────────────────────────────────────

    private fun wireActions() {
        boldBtn.addActionListener {
            if (!syncing) applyAttr { StyleConstants.setBold(it, boldBtn.isSelected) }
        }
        italicBtn.addActionListener {
            if (!syncing) applyAttr { StyleConstants.setItalic(it, italicBtn.isSelected) }
        }
        underBtn.addActionListener {
            if (!syncing) applyAttr { StyleConstants.setUnderline(it, underBtn.isSelected) }
        }
        strikeBtn.addActionListener {
            if (!syncing) applyAttr { StyleConstants.setStrikeThrough(it, strikeBtn.isSelected) }
        }

        textColorBtn.addActionListener {
            val c = JColorChooser.showDialog(this, "Text Colour", currentTextColor)
                ?: return@addActionListener
            currentTextColor = c
            refreshTextColorBtn()
            applyAttr { StyleConstants.setForeground(it, c) }
        }

        hlColorBtn.addActionListener {
            val c = JColorChooser.showDialog(this, "Highlight Colour", currentHlColor)
                ?: return@addActionListener
            currentHlColor = c
            refreshHlColorBtn()
            applyAttr { StyleConstants.setBackground(it, c) }
        }

        styleCombo.addActionListener {
            if (!syncing) applyHeadingStyle(styleCombo.selectedIndex)
        }
    }

    // ── Shortcuts ──────────────────────────────────────────────────────────────

    private fun installShortcuts() {
        shortcut("ctrl B", "rtf-bold") {
            boldBtn.isSelected = !boldBtn.isSelected
            applyAttr { StyleConstants.setBold(it, boldBtn.isSelected) }
        }
        shortcut("ctrl I", "rtf-italic") {
            italicBtn.isSelected = !italicBtn.isSelected
            applyAttr { StyleConstants.setItalic(it, italicBtn.isSelected) }
        }
        shortcut("ctrl U", "rtf-underline") {
            underBtn.isSelected = !underBtn.isSelected
            applyAttr { StyleConstants.setUnderline(it, underBtn.isSelected) }
        }
    }

    private fun shortcut(ks: String, id: String, action: () -> Unit) {
        textPane.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(ks), id)
        textPane.actionMap.put(id, object : AbstractAction() {
            override fun actionPerformed(e: ActionEvent) = action()
        })
    }

    // ── Formatting helpers ─────────────────────────────────────────────────────

    /**
     * Applies attributes to the selected text, or to the input-character attributes
     * when nothing is selected (so the next typed character inherits the style).
     * [JTextPane.setCharacterAttributes] handles both cases correctly.
     */
    private fun applyAttr(setter: (SimpleAttributeSet) -> Unit) {
        val attrs = SimpleAttributeSet()
        setter(attrs)
        textPane.setCharacterAttributes(attrs, false)
        textPane.requestFocusInWindow()
        onFormatApplied()
    }

    private fun applyHeadingStyle(idx: Int) {
        val doc   = textPane.styledDocument
        val start = textPane.selectionStart
        val end   = textPane.selectionEnd.coerceAtLeast(start + 1).coerceAtMost(doc.length)
        val attrs = SimpleAttributeSet()
        when (idx) {
            1 -> { StyleConstants.setBold(attrs, true);  StyleConstants.setFontSize(attrs, 22) }
            2 -> { StyleConstants.setBold(attrs, true);  StyleConstants.setFontSize(attrs, 18) }
            3 -> { StyleConstants.setBold(attrs, true);  StyleConstants.setFontSize(attrs, 15) }
            else -> {                                    StyleConstants.setFontSize(attrs, 14)
                     StyleConstants.setBold(attrs, false) }
        }
        doc.setCharacterAttributes(start, (end - start).coerceAtLeast(1), attrs, false)
        textPane.requestFocusInWindow()
        onFormatApplied()
    }

    // ── Caret → button sync ────────────────────────────────────────────────────

    /** Reads the character attributes at the caret and reflects them in the toggle buttons. */
    private fun syncToggles() {
        syncing = true
        try {
            val len = textPane.document.length
            if (len == 0) return
            val pos   = textPane.caretPosition.coerceIn(0, (len - 1).coerceAtLeast(0))
            val attrs = textPane.styledDocument.getCharacterElement(pos).attributes
            boldBtn.isSelected   = StyleConstants.isBold(attrs)
            italicBtn.isSelected = StyleConstants.isItalic(attrs)
            underBtn.isSelected  = StyleConstants.isUnderline(attrs)
            strikeBtn.isSelected = StyleConstants.isStrikeThrough(attrs)
        } catch (_: Exception) {
        } finally {
            syncing = false
        }
    }

    // ── Button appearance ──────────────────────────────────────────────────────

    private fun refreshTextColorBtn() {
        textColorBtn.foreground = currentTextColor
    }

    private fun refreshHlColorBtn() {
        hlColorBtn.background = currentHlColor
    }

    // ── Factories ──────────────────────────────────────────────────────────────

    private fun fmtToggle(html: String, tip: String) = JToggleButton(html).apply {
        toolTipText    = tip
        preferredSize  = Dimension(30, 24)
        font           = Font("JetBrains Mono", Font.PLAIN, 12)
        isFocusPainted = false
    }

    private fun sep() = JSeparator(SwingConstants.VERTICAL).apply {
        preferredSize = Dimension(1, 20)
    }
}
