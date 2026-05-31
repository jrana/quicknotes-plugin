package com.quicknotes.ui

import com.intellij.util.ui.JBUI
import com.quicknotes.evernote.EvernoteSyncManager
import java.awt.*
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JPanel
import javax.swing.SwingUtilities

/**
 * Root panel for the QuickNotes tool window.
 *
 * **Why a custom splitter?**
 * Both [com.intellij.ui.JBSplitter] and [javax.swing.JSplitPane] rely on their own
 * internal divider components for mouse-drag detection.  IntelliJ Platform 253+ routes
 * all mouse events through [com.intellij.ide.IdeEventQueue] with write-intent locks
 * that can prevent the drag-gesture sequence (mousePressed → mouseDragged → mouseReleased)
 * from completing correctly inside tool-window-hosted Swing splitters.
 *
 * This implementation bypasses both by:
 * 1. Using a null layout and managing component bounds directly.
 * 2. Attaching mouse / mouseMoion listeners *directly* to the divider panel, so events
 *    arrive without going through any intermediate Swing resize machinery.
 * 3. Converting drag coordinates via [SwingUtilities.convertPoint] for accuracy.
 */
class QuickNotesPanel : JPanel(null) {   // null layout — we manage bounds in doLayout()

    companion object {
        /** Starting pixel width of the list panel. */
        private const val INITIAL_LIST_WIDTH = 250
        /** Minimum pixel width the list panel can be dragged to. */
        private const val MIN_LIST_WIDTH     = 80
        /** Width of the visible / grabbable divider strip. */
        private const val DIVIDER_WIDTH      = 6
    }

    // ── Sub-panels ─────────────────────────────────────────────────────────────

    // lateinit breaks the circular init dependency:
    // NoteEditorPanel's lambdas capture the *reference* to noteListPanel,
    // not its value — safe to use once init completes.
    private lateinit var noteListPanel: NoteListPanel

    private val noteEditorPanel = NoteEditorPanel(
        onNoteUpdated   = { SwingUtilities.invokeLater { noteListPanel.refreshList() } },
        onSyncRequested = { performSync() },
        onAddNote       = { noteListPanel.addNote() },
        onDeleteNote    = { noteListPanel.deleteNote() },
        onPrevNote      = { noteListPanel.navigatePrev() },
        onNextNote      = { noteListPanel.navigateNext() },
        onToggleList    = { toggleListPanel() }
    )

    // ── Custom divider ─────────────────────────────────────────────────────────

    /** Thin strip that the user grabs to resize the two panels. */
    private val divider = JPanel().apply {
        background = JBUI.CurrentTheme.CustomFrameDecorations.separatorForeground()
        cursor     = Cursor(Cursor.W_RESIZE_CURSOR)
    }

    // ── State ──────────────────────────────────────────────────────────────────

    private var isListVisible    = true
    private var savedListWidth   = INITIAL_LIST_WIDTH
    private var currentListWidth = INITIAL_LIST_WIDTH

    // Drag tracking
    private var dragStartPanelX = 0
    private var dragStartWidth  = 0

    // ── Init ───────────────────────────────────────────────────────────────────

    init {
        noteListPanel = NoteListPanel(noteEditorPanel)

        add(noteListPanel)
        add(divider)
        add(noteEditorPanel)

        installDividerDrag()
    }

    // ── Custom drag logic ──────────────────────────────────────────────────────

    private fun installDividerDrag() {
        val adapter = object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) {
                // Record the panel-relative x and the list width at drag start
                dragStartPanelX = SwingUtilities.convertPoint(divider, e.point, this@QuickNotesPanel).x
                dragStartWidth  = currentListWidth
            }

            override fun mouseDragged(e: MouseEvent) {
                val panelX   = SwingUtilities.convertPoint(divider, e.point, this@QuickNotesPanel).x
                val delta    = panelX - dragStartPanelX
                val maxWidth = width - DIVIDER_WIDTH - MIN_LIST_WIDTH   // leave room for editor
                currentListWidth = (dragStartWidth + delta).coerceIn(MIN_LIST_WIDTH, maxWidth)
                revalidate()
                repaint()
            }
        }
        divider.addMouseListener(adapter)
        divider.addMouseMotionListener(adapter)
    }

    // ── Layout ─────────────────────────────────────────────────────────────────

    override fun doLayout() {
        val w = width
        val h = height

        if (!isListVisible || w == 0) {
            noteListPanel.isVisible  = false
            divider.isVisible        = false
            noteEditorPanel.setBounds(0, 0, w, h)
        } else {
            val listW = currentListWidth.coerceIn(MIN_LIST_WIDTH, w - DIVIDER_WIDTH - MIN_LIST_WIDTH)

            noteListPanel.isVisible = true
            noteListPanel.setBounds(0, 0, listW, h)

            divider.isVisible = true
            divider.setBounds(listW, 0, DIVIDER_WIDTH, h)

            noteEditorPanel.setBounds(listW + DIVIDER_WIDTH, 0, w - listW - DIVIDER_WIDTH, h)
        }
    }

    // ── Toggle ─────────────────────────────────────────────────────────────────

    private fun toggleListPanel() {
        if (isListVisible) {
            savedListWidth = currentListWidth   // remember position before hiding
        } else {
            currentListWidth = savedListWidth   // restore saved position
        }
        isListVisible = !isListVisible
        revalidate()
        repaint()
        noteEditorPanel.updateListToggleState(isListVisible)
    }

    // ── Evernote sync ──────────────────────────────────────────────────────────

    private fun performSync() {
        EvernoteSyncManager.getInstance().sync {
            // Guaranteed to run on EDT by EvernoteSyncManager
            noteListPanel.refreshList()
        }
    }
}
