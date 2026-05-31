package com.quicknotes.settings

import com.intellij.openapi.options.Configurable
import com.quicknotes.ui.QuickNotesSettingsPanel
import javax.swing.JComponent

/**
 * Registers QuickNotes settings under **Settings → Tools → QuickNotes**.
 *
 * Changes made here are persisted to [com.quicknotes.state.QuickNotesAppState] on Apply/OK.
 * The editor panel refreshes on the next note interaction, or immediately if the user
 * clicks the in-panel ⚙ Settings button (which also calls [applyGlobalFormatting]).
 */
class QuickNotesConfigurable : Configurable {

    private var panel: QuickNotesSettingsPanel? = null

    override fun getDisplayName(): String = "QuickNotes"

    override fun createComponent(): JComponent =
        QuickNotesSettingsPanel().also { panel = it }

    override fun isModified(): Boolean = panel?.isModified() ?: false

    override fun apply() {
        panel?.apply()
    }

    override fun reset() {
        panel?.reset()
    }

    override fun disposeUIResources() {
        panel = null
    }
}
