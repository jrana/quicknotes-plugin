package com.quicknotes.ui

import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import com.quicknotes.state.QuickNotesAppState
import java.awt.*
import javax.swing.JComponent
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.text.JTextComponent

/**
 * Line-number gutter component for the QuickNotes editor.
 *
 * Mounted as the row header of a [javax.swing.JScrollPane] so it scrolls in
 * sync with the text component. Line positions are resolved using
 * [JTextComponent.modelToView2D] so they stay aligned even after font-size
 * changes or wrapping.
 *
 * Colours and background automatically respect the IDE theme via [UIUtil].
 */
class LineNumberGutter(private val textComponent: JTextComponent) : JComponent() {

    companion object {
        private const val PAD_LEFT  = 6
        private const val PAD_RIGHT = 10
    }

    /** Font used for gutter digits (1pt smaller than the editor font). */
    private var gutterFont: Font = Font("JetBrains Mono", Font.PLAIN, 13)

    init {
        isOpaque = true
        textComponent.document.addDocumentListener(object : DocumentListener {
            // Wrap in invokeLater so updateLineNumbers() runs *after* the document event
            // has fully propagated to all views. Calling getPreferredSize() / modelToView2D()
            // synchronously inside insertUpdate re-enters a partially-updated view hierarchy
            // and causes GlyphView to pass an invalid offset to RuleBasedBreakIterator.
            override fun insertUpdate(e: DocumentEvent?)  = SwingUtilities.invokeLater(::updateLineNumbers)
            override fun removeUpdate(e: DocumentEvent?)  = SwingUtilities.invokeLater(::updateLineNumbers)
            // changedUpdate fires for IME composing attribute changes (CJK underline/highlight)
            // — line count is unaffected, so skip the revalidate/repaint entirely.
            override fun changedUpdate(e: DocumentEvent?) = Unit
        })
        updatePreferredWidth()
    }

    // ── Public API ─────────────────────────────────────────────────────────────

    fun setEditorFont(editorFont: Font) {
        gutterFont = Font(
            editorFont.family,
            Font.PLAIN,
            (editorFont.size - 1).coerceAtLeast(8)
        )
        updateLineNumbers()
    }

    fun updateLineNumbers() {
        updatePreferredWidth()
        revalidate()
        repaint()
    }

    // ── Layout ─────────────────────────────────────────────────────────────────

    private fun updatePreferredWidth() {
        val lineCount = getLineCount()
        val digits    = lineCount.toString().length.coerceAtLeast(2)
        val fm        = getFontMetrics(gutterFont)
        preferredSize = Dimension(
            PAD_LEFT + digits * fm.charWidth('0') + PAD_RIGHT,
            // Use the already-rendered pixel height — safe to read at any time.
            // textComponent.preferredSize triggers a full layout pass and must
            // never be called inside a DocumentListener callback.
            textComponent.height.coerceAtLeast(100)
        )
    }

    // ── Painting ───────────────────────────────────────────────────────────────

    override fun paintComponent(g: Graphics) {
        val g2 = g as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

        // Background — mirrors the editor pane so custom bg applies to gutter too
        g2.color = textComponent.background
        g2.fillRect(0, 0, width, height)

        // Alternating line backgrounds — mirrors AlternatingLineTextPane stripes
        val state = QuickNotesAppState.getInstance()
        if (state.showAlternateLineBackground) {
            val altColor = AlternatingLineTextPane.parseHexColor(
                state.alternateLineColor, UIUtil.getPanelBackground()
            )
            val root = textComponent.document.defaultRootElement
            for (i in 0 until root.elementCount) {
                if (i % 2 == 1) {
                    val elem = root.getElement(i)
                    try {
                        val startRect = textComponent.modelToView2D(elem.startOffset) ?: continue
                        val endOffset = (elem.endOffset - 1).coerceAtLeast(elem.startOffset)
                        val endRect   = textComponent.modelToView2D(endOffset)
                        val y = startRect.y.toInt()
                        val h = if (endRect != null)
                            (endRect.y + endRect.height - startRect.y).toInt()
                        else
                            startRect.height.toInt()
                        g2.color = altColor
                        g2.fillRect(0, y, width - 1, h.coerceAtLeast(1))
                    } catch (_: Exception) { }
                }
            }
        }

        // Right border
        g2.color = JBUI.CurrentTheme.CustomFrameDecorations.separatorForeground()
        g2.drawLine(width - 1, 0, width - 1, height)

        // Line numbers
        g2.font  = gutterFont
        g2.color = UIUtil.getInactiveTextColor()
        val fm   = g2.fontMetrics

        val root      = textComponent.document.defaultRootElement
        val lineCount = root.elementCount

        for (i in 0 until lineCount) {
            val elem = root.getElement(i)
            try {
                val rect  = textComponent.modelToView2D(elem.startOffset) ?: continue
                val y     = (rect.y + fm.ascent).toInt()
                val label = (i + 1).toString()
                val x     = width - PAD_RIGHT - fm.stringWidth(label)
                g2.drawString(label, x, y)
            } catch (_: Exception) {
                // View not yet ready — skip this line
            }
        }
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private fun getLineCount(): Int =
        textComponent.document.defaultRootElement.elementCount.coerceAtLeast(1)
}
