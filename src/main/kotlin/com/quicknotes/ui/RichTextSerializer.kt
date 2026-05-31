package com.quicknotes.ui

import java.awt.Color
import java.util.Base64
import javax.swing.text.SimpleAttributeSet
import javax.swing.text.StyleConstants
import javax.swing.text.StyledDocument

/**
 * Serialises and deserialises a [StyledDocument] to a compact, UTF-8-safe string
 * that preserves every character-level attribute QuickNotes uses.
 *
 * ## Why not RTFEditorKit?
 * Java's [javax.swing.text.rtf.RTFEditorKit] silently drops strikethrough,
 * foreground colour, and background/highlight colour when writing RTF bytes.
 * Only bold, italic, and underline survive the round-trip. This serialiser
 * fixes that by handling every attribute explicitly.
 *
 * ## Storage format
 * ```
 * RICH2:<Base64( TSV )>
 * ```
 * Each line in the inner TSV represents one contiguous run of text whose
 * character attributes are all identical:
 * ```
 * Base64(UTF-8 text) \t bold \t italic \t underline \t strike \t fg \t bg \t fontSize
 * ```
 * Boolean fields are `"1"` / `"0"`.
 * Colour fields are `"#RRGGBB"` or `""` (empty = not explicitly set on this run).
 * Font-size is a decimal integer, or `""` (empty = use component default).
 *
 * The outer Base64 layer keeps the stored string XML-safe (no angle brackets,
 * ampersands, etc.) so that [com.intellij.util.xmlb.XmlSerializerUtil] can store
 * it verbatim in `quicknotes.xml`.
 *
 * ## Backward compat
 * Notes stored in the old `"RTF:"` format are loaded via [RTFEditorKit] (which
 * works for bold/italic/underline) and re-saved in `RICH2` format on the next
 * auto-save, migrating them transparently.
 */
object RichTextSerializer {

    const val MARKER_RICH2 = "RICH2:"
    const val MARKER_RTF   = "RTF:"

    /** Returns true if [content] was serialised by this class or by the old RTFEditorKit path. */
    fun isRichText(content: String) =
        content.startsWith(MARKER_RICH2) || content.startsWith(MARKER_RTF)

    // ── Serialise ─────────────────────────────────────────────────────────────

    /**
     * Converts [doc] into a `RICH2:` string.
     *
     * Iterates the document's character elements from offset 0 to `length - 1`
     * (the sentinel character at `length` is excluded). Each element boundary
     * produces one TSV row.
     */
    fun serialize(doc: StyledDocument): String {
        // length - 1 to exclude the DefaultStyledDocument sentinel character
        val userLen = (doc.length - 1).coerceAtLeast(0)
        val sb = StringBuilder()
        var i = 0
        while (i < userLen) {
            val elem  = doc.getCharacterElement(i)
            val end   = minOf(elem.endOffset, userLen)
            if (end <= i) { i++; continue }

            val text  = doc.getText(i, end - i)
            val attrs = elem.attributes

            val b64   = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
            val bold  = flag(StyleConstants.isBold(attrs))
            val ital  = flag(StyleConstants.isItalic(attrs))
            val under = flag(StyleConstants.isUnderline(attrs))
            val strk  = flag(StyleConstants.isStrikeThrough(attrs))
            // Only emit colour / size when explicitly set on this run
            val fg    = if (attrs.isDefined(StyleConstants.Foreground))
                            hexColor(StyleConstants.getForeground(attrs)) else ""
            val bg    = if (attrs.isDefined(StyleConstants.Background))
                            hexColor(StyleConstants.getBackground(attrs)) else ""
            val sz    = StyleConstants.getFontSize(attrs).let { if (it > 0) it.toString() else "" }

            sb.append("$b64\t$bold\t$ital\t$under\t$strk\t$fg\t$bg\t$sz\n")
            i = end
        }
        val tsv   = sb.toString().toByteArray(Charsets.UTF_8)
        return MARKER_RICH2 + Base64.getEncoder().encodeToString(tsv)
    }

    // ── Deserialise ───────────────────────────────────────────────────────────

    /**
     * Reconstructs styled content into [doc] from a `RICH2:` string.
     *
     * The document is cleared first (user content only; the sentinel is preserved).
     * Runs are re-inserted in order with their stored [SimpleAttributeSet].
     */
    fun deserialize(content: String, doc: StyledDocument) {
        require(content.startsWith(MARKER_RICH2)) { "Not a RICH2 string" }

        // Clear user content, keep sentinel
        val userLen = (doc.length - 1).coerceAtLeast(0)
        if (userLen > 0) doc.remove(0, userLen)

        val tsv = String(
            Base64.getDecoder().decode(content.substring(MARKER_RICH2.length)),
            Charsets.UTF_8
        )
        var pos = 0
        for (line in tsv.split('\n')) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            if (parts.size < 8) continue

            val text = try {
                String(Base64.getDecoder().decode(parts[0]), Charsets.UTF_8)
            } catch (_: Exception) { continue }

            val attrs = SimpleAttributeSet()
            StyleConstants.setBold(attrs,          parts[1] == "1")
            StyleConstants.setItalic(attrs,        parts[2] == "1")
            StyleConstants.setUnderline(attrs,     parts[3] == "1")
            StyleConstants.setStrikeThrough(attrs, parts[4] == "1")
            parts[5].parseColor()?.let { StyleConstants.setForeground(attrs, it) }
            parts[6].parseColor()?.let { StyleConstants.setBackground(attrs, it) }
            parts[7].toIntOrNull()?.takeIf { it > 0 }?.let { StyleConstants.setFontSize(attrs, it) }

            try {
                doc.insertString(pos, text, attrs)
                pos += text.length
            } catch (_: Exception) { /* skip corrupt run */ }
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun flag(b: Boolean)      = if (b) "1" else "0"
    private fun hexColor(c: Color)    = "#%02X%02X%02X".format(c.red, c.green, c.blue)
    private fun String.parseColor()   = if (isBlank()) null else
                                            try { Color.decode(this) } catch (_: Exception) { null }
}
