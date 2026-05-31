package com.quicknotes.ui

import com.intellij.util.ui.JBUI
import com.quicknotes.state.QuickNotesAppState
import java.awt.*
import javax.swing.*

/**
 * Settings form for QuickNotes.
 *
 * Reused both by [com.quicknotes.settings.QuickNotesConfigurable] (IntelliJ Settings → Tools)
 * and by the in-panel ⚙ Settings button (which wraps this in an [com.intellij.openapi.ui.DialogWrapper]).
 */
class QuickNotesSettingsPanel : JPanel(GridBagLayout()) {

    // ── Defaults (single source of truth) ─────────────────────────────────────

    companion object {
        const val DEFAULT_FONT_SIZE            = 14
        const val DEFAULT_FONT_COLOR           = "#BBBBBB"
        const val DEFAULT_SHOW_LINE_NUMBERS    = true
        const val DEFAULT_SHOW_ALT_BG          = false
        const val DEFAULT_ALT_BG_COLOR         = "#2A2A2E"
        const val DEFAULT_CUSTOM_EDITOR_BG     = false
        const val DEFAULT_EDITOR_BG_COLOR      = "#1E1E1E"
    }

    // ── Controls ───────────────────────────────────────────────────────────────

    val fontSizeSpinner       = JSpinner(SpinnerNumberModel(14, 8, 72, 1))
    private val fontColorButton      = JButton()
    val showLineNumbersBox    = JCheckBox("Show line numbers in editor")
    val showAltBgBox          = JCheckBox("Alternating line background colour")
    private val altBgColorButton     = JButton()
    val useCustomEditorBgBox  = JCheckBox("Custom editor background colour")
    private val editorBgColorButton  = JButton()

    private var fontColor:    Color = Color.decode("#BBBBBB")
    private var altBgColor:   Color = Color.decode("#2A2A2E")
    private var editorBgColor: Color = Color.decode("#1E1E1E")

    init {
        border = JBUI.Borders.empty(10)
        buildUI()
        reset()
    }

    // ── UI construction ────────────────────────────────────────────────────────

    private fun buildUI() {
        val gbc = GridBagConstraints().apply {
            anchor = GridBagConstraints.WEST
            insets = JBUI.insets(5, 4)
        }

        fun label(text: String, row: Int) {
            gbc.apply { gridx = 0; gridy = row; weightx = 0.0; fill = GridBagConstraints.NONE }
            add(JLabel(text), gbc)
        }
        fun control(comp: JComponent, row: Int) {
            gbc.apply { gridx = 1; gridy = row; weightx = 1.0; fill = GridBagConstraints.HORIZONTAL }
            add(comp, gbc)
        }
        fun wide(comp: JComponent, row: Int) {
            gbc.apply { gridx = 0; gridy = row; gridwidth = 2; weightx = 1.0; fill = GridBagConstraints.HORIZONTAL }
            add(comp, gbc)
            gbc.gridwidth = 1
        }

        // Font size
        label("Font size:", 0)
        fontSizeSpinner.preferredSize = Dimension(80, fontSizeSpinner.preferredSize.height)
        control(fontSizeSpinner, 0)

        // Font color
        label("Font colour:", 1)
        fontColorButton.addActionListener {
            val chosen = JColorChooser.showDialog(this, "Choose Font Colour", fontColor)
                ?: return@addActionListener
            fontColor = chosen
            refreshFontColorButton()
        }
        control(fontColorButton, 1)

        // Separator
        gbc.apply { gridx = 0; gridy = 2; gridwidth = 2; fill = GridBagConstraints.HORIZONTAL }
        add(JSeparator(), gbc)
        gbc.gridwidth = 1

        // Line numbers
        wide(showLineNumbersBox, 3)

        // Alternating background
        wide(showAltBgBox, 4)

        label("Stripe colour:", 5)
        altBgColorButton.addActionListener {
            val chosen = JColorChooser.showDialog(this, "Choose Alternate Line Colour", altBgColor)
                ?: return@addActionListener
            altBgColor = chosen
            refreshAltBgColorButton()
        }
        control(altBgColorButton, 5)

        // Separator
        gbc.apply { gridx = 0; gridy = 6; gridwidth = 2; fill = GridBagConstraints.HORIZONTAL }
        add(JSeparator(), gbc)
        gbc.gridwidth = 1

        // Editor background
        wide(useCustomEditorBgBox, 7)

        label("Editor background:", 8)
        editorBgColorButton.addActionListener {
            val chosen = JColorChooser.showDialog(this, "Choose Editor Background", editorBgColor)
                ?: return@addActionListener
            editorBgColor = chosen
            refreshEditorBgColorButton()
        }
        control(editorBgColorButton, 8)

        // Reset + spacer
        gbc.apply { gridx = 0; gridy = 9; gridwidth = 2; fill = GridBagConstraints.HORIZONTAL; weighty = 0.0 }
        add(JSeparator(), gbc)
        gbc.gridwidth = 1

        val resetBtn = JButton("↺ Reset to Defaults").apply {
            toolTipText = "Restore all settings to their original defaults"
            addActionListener { resetToDefaults() }
        }
        gbc.apply { gridx = 0; gridy = 10; gridwidth = 2; fill = GridBagConstraints.NONE; anchor = GridBagConstraints.EAST; weightx = 0.0 }
        add(resetBtn, gbc)
        gbc.gridwidth = 1; gbc.anchor = GridBagConstraints.WEST

        // Spacer
        gbc.apply {
            gridx = 0; gridy = 11; gridwidth = 2
            weighty = 1.0; fill = GridBagConstraints.BOTH
        }
        add(JPanel().apply { isOpaque = false }, gbc)
    }

    // ── Button label helpers ───────────────────────────────────────────────────

    private fun refreshFontColorButton() {
        fontColorButton.text       = "#%02X%02X%02X".format(fontColor.red, fontColor.green, fontColor.blue)
        fontColorButton.foreground = fontColor
    }

    private fun refreshAltBgColorButton() {
        altBgColorButton.text       = "#%02X%02X%02X".format(altBgColor.red, altBgColor.green, altBgColor.blue)
        altBgColorButton.foreground = altBgColor
    }

    private fun refreshEditorBgColorButton() {
        editorBgColorButton.text       = "#%02X%02X%02X".format(editorBgColor.red, editorBgColor.green, editorBgColor.blue)
        editorBgColorButton.foreground = editorBgColor
    }

    // ── Configurable protocol ─────────────────────────────────────────────────

    fun isModified(): Boolean {
        val s  = QuickNotesAppState.getInstance()
        val fc = "#%02X%02X%02X".format(fontColor.red, fontColor.green, fontColor.blue)
        val ac = "#%02X%02X%02X".format(altBgColor.red, altBgColor.green, altBgColor.blue)
        val ec = "#%02X%02X%02X".format(editorBgColor.red, editorBgColor.green, editorBgColor.blue)
        return (fontSizeSpinner.value as Int) != s.fontSize
            || fc != s.fontColor
            || showLineNumbersBox.isSelected != s.showLineNumbers
            || showAltBgBox.isSelected != s.showAlternateLineBackground
            || ac != s.alternateLineColor
            || useCustomEditorBgBox.isSelected != s.useCustomEditorBackground
            || ec != s.editorBackgroundColor
    }

    fun apply() {
        val s = QuickNotesAppState.getInstance()
        s.fontSize                    = fontSizeSpinner.value as Int
        s.fontColor                   = "#%02X%02X%02X".format(fontColor.red, fontColor.green, fontColor.blue)
        s.showLineNumbers             = showLineNumbersBox.isSelected
        s.showAlternateLineBackground = showAltBgBox.isSelected
        s.alternateLineColor          = "#%02X%02X%02X".format(altBgColor.red, altBgColor.green, altBgColor.blue)
        s.useCustomEditorBackground   = useCustomEditorBgBox.isSelected
        s.editorBackgroundColor       = "#%02X%02X%02X".format(editorBgColor.red, editorBgColor.green, editorBgColor.blue)
    }

    fun reset() {
        val s = QuickNotesAppState.getInstance()
        fontSizeSpinner.value              = s.fontSize
        fontColor                          = parseColor(s.fontColor, DEFAULT_FONT_COLOR)
        altBgColor                         = parseColor(s.alternateLineColor, DEFAULT_ALT_BG_COLOR)
        editorBgColor                      = parseColor(s.editorBackgroundColor, DEFAULT_EDITOR_BG_COLOR)
        showLineNumbersBox.isSelected      = s.showLineNumbers
        showAltBgBox.isSelected            = s.showAlternateLineBackground
        useCustomEditorBgBox.isSelected    = s.useCustomEditorBackground
        refreshFontColorButton()
        refreshAltBgColorButton()
        refreshEditorBgColorButton()
    }

    /** Loads factory defaults into all form controls (does NOT write to state). */
    private fun resetToDefaults() {
        fontSizeSpinner.value           = DEFAULT_FONT_SIZE
        fontColor                       = parseColor(DEFAULT_FONT_COLOR,       DEFAULT_FONT_COLOR)
        altBgColor                      = parseColor(DEFAULT_ALT_BG_COLOR,     DEFAULT_ALT_BG_COLOR)
        editorBgColor                   = parseColor(DEFAULT_EDITOR_BG_COLOR,  DEFAULT_EDITOR_BG_COLOR)
        showLineNumbersBox.isSelected   = DEFAULT_SHOW_LINE_NUMBERS
        showAltBgBox.isSelected         = DEFAULT_SHOW_ALT_BG
        useCustomEditorBgBox.isSelected = DEFAULT_CUSTOM_EDITOR_BG
        refreshFontColorButton()
        refreshAltBgColorButton()
        refreshEditorBgColorButton()
    }

    private fun parseColor(hex: String, fallback: String): Color = try {
        Color.decode(hex)
    } catch (_: Exception) {
        Color.decode(fallback)
    }
}
