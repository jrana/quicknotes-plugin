package com.quicknotes.ui

import com.quicknotes.state.QuickNotesAppState
import java.awt.Color
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.JTextPane

/**
 * [JTextPane] subclass that optionally paints zebra-stripe (alternating) line backgrounds.
 *
 * ## Why isOpaque = false?
 * When [isOpaque] is false, [javax.swing.plaf.ComponentUI.update] skips its own `fillRect`
 * call before delegating to `paint()`.  This lets us fill the background ourselves FIRST
 * (so alternating stripes are painted), then call `super.paintComponent(g)` which renders
 * only the text layer on top — giving us a clean compositing order with no overpainting.
 *
 * ## Why modelToView2D inside paintComponent is safe
 * Painting is always deferred to after the layout pass, so the view hierarchy is in a
 * consistent state.  We still wrap calls in try-catch for robustness during initialisation.
 */
class AlternatingLineTextPane : JTextPane() {

    init {
        isOpaque = false
    }

    override fun paintComponent(g: Graphics) {
        val g2    = g as Graphics2D
        val state = QuickNotesAppState.getInstance()

        // ── 1. Base background ──────────────────────────────────────────────────
        g2.color = background
        g2.fillRect(0, 0, width, height)

        // ── 2. Alternating line stripes ─────────────────────────────────────────
        if (state.showAlternateLineBackground) {
            val altColor = parseHexColor(state.alternateLineColor, background)
            val root     = document.defaultRootElement
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF)
            for (i in 0 until root.elementCount) {
                if (i % 2 == 1) {                          // stripe every odd line
                    val elem = root.getElement(i)
                    try {
                        val startRect = modelToView2D(elem.startOffset) ?: continue
                        val endOffset = (elem.endOffset - 1).coerceAtLeast(elem.startOffset)
                        val endRect   = modelToView2D(endOffset)
                        val y = startRect.y.toInt()
                        val h = if (endRect != null)
                            (endRect.y + endRect.height - startRect.y).toInt()
                        else
                            startRect.height.toInt()
                        g2.color = altColor
                        g2.fillRect(0, y, width, h.coerceAtLeast(1))
                    } catch (_: Exception) { /* view not yet ready */ }
                }
            }
        }

        // ── 3. Text (super skips its own fillRect because isOpaque = false) ────
        super.paintComponent(g)
    }

    companion object {
        fun parseHexColor(hex: String, fallback: Color): Color = try {
            Color.decode(hex)
        } catch (_: Exception) {
            fallback
        }
    }
}
