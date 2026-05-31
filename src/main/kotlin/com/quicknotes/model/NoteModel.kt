package com.quicknotes.model

import com.intellij.util.xmlb.annotations.Tag
import java.util.UUID

/**
 * Represents a single note. All fields use default values so that IntelliJ's
 * XmlSerializer can instantiate the class without a constructor argument.
 *
 * [evernoteGuid] is stored as an empty string (not null) to simplify XML
 * serialization — use [hasEvernoteGuid] to check whether it has been synced.
 */
@Tag("note")
data class NoteModel(
    var id: String = UUID.randomUUID().toString(),
    var title: String = "Untitled Note",
    var content: String = "",
    var createdAt: Long = System.currentTimeMillis(),
    var updatedAt: Long = System.currentTimeMillis(),
    var evernoteGuid: String = ""
) {
    /** Returns true if this note has been pushed to Evernote at least once. */
    fun hasEvernoteGuid(): Boolean = evernoteGuid.isNotEmpty()
}
