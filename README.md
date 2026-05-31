# QuickNotes – IntelliJ IDEA Plugin

A fast, elegant notes panel anchored to the right side of IntelliJ IDEA.

## Features

| Feature | Detail |
|---|---|
| **Multiple notes** | Add, edit, delete unlimited notes |
| **Live search** | Filters note list in real-time (title + content) |
| **Navigation** | Prev / Next buttons to jump between notes |
| **Multi-language** | Full Unicode support (CJK, Arabic, Cyrillic, etc.) |
| **Line numbers** | Toggle gutter globally |
| **Font size & color** | Global spinner + color picker |
| **Evernote sync** | Two-way sync via OAuth — push/pull from "QuickNotes" notebook |
| **Auto-save** | Debounced (500 ms) — no save button needed |
| **Persistence** | Application-level: notes shared across all projects |

---

## Prerequisites

- **JDK 17+** — Required to build and run the plugin
  - Download: https://adoptium.net/temurin/releases/?version=17
  - Set `JAVA_HOME` environment variable after install
- **IntelliJ IDEA 2023.1+** (Community or Ultimate)

---

## Build

```batch
# Windows
gradlew.bat buildPlugin
```

The plugin ZIP is produced at:
```
build\distributions\quicknotes-plugin-1.0.0.zip
```

---

## Install

1. Open IntelliJ IDEA
2. Go to **Settings → Plugins → ⚙ (gear icon) → Install Plugin from Disk…**
3. Select `build\distributions\quicknotes-plugin-1.0.0.zip`
4. Restart the IDE
5. The **QuickNotes** panel appears on the **right side** of the IDE

---

## Evernote Sync Setup

Before the Evernote sync button works, you need an Evernote API key:

1. Register at **https://dev.evernote.com/doc/** and create an app
2. Note your **Consumer Key** and **Consumer Secret**
3. Open `src\main\kotlin\com\quicknotes\evernote\EvernoteAuthManager.kt`
4. Replace:
   ```kotlin
   private const val CONSUMER_KEY    = "your-consumer-key"
   private const val CONSUMER_SECRET = "your-consumer-secret"
   ```
5. Set `SANDBOX = false` for production Evernote (sandbox for testing)
6. Rebuild the plugin

---

## Development — Run in IDE Sandbox

```batch
# Launches a sandboxed IntelliJ IDEA instance with the plugin loaded
gradlew.bat runIde
```

---

## Project Structure

```
quicknotes-plugin/
├── build.gradle.kts               Gradle build (IntelliJ Platform Plugin v2)
├── gradle.properties              Plugin metadata
├── settings.gradle.kts
├── gradlew.bat                    Gradle wrapper (Windows)
└── src/main/
    ├── kotlin/com/quicknotes/
    │   ├── model/
    │   │   └── NoteModel.kt       Data class for a single note
    │   ├── state/
    │   │   └── QuickNotesAppState.kt  PersistentStateComponent (app-level)
    │   ├── ui/
    │   │   ├── QuickNotesToolWindowFactory.kt
    │   │   ├── QuickNotesPanel.kt     Root split panel (30/70)
    │   │   ├── NoteListPanel.kt       Note list + search + toolbar
    │   │   ├── NoteEditorPanel.kt     Editor + formatting toolbar
    │   │   └── LineNumberGutter.kt    Line-number row header
    │   └── evernote/
    │       ├── EvernoteAuthManager.kt  OAuth 1.0a flow (no SDK dependency)
    │       ├── EvernoteNoteService.kt  Evernote Java SDK wrapper
    │       └── EvernoteSyncManager.kt  Two-way sync orchestration
    └── resources/
        ├── META-INF/plugin.xml
        └── icons/quicknotes.svg
```

---

## Architecture Notes

- **State**: `QuickNotesAppState` is an `@Service(APP)` that implements `PersistentStateComponent`. IntelliJ serialises it to `<IDE config dir>/options/quicknotes.xml` automatically.
- **Threading**: All Evernote network calls run on `Task.Backgroundable` threads. UI updates are dispatched back via `SwingUtilities.invokeLater`.
- **Auto-save**: A 500 ms `javax.swing.Timer` (Swing EDT) debounces document changes before writing to state.
- **Line numbers**: `LineNumberGutter` uses `modelToView2D` to align numbers with actual text lines, so it works correctly after font-size changes.
- **OAuth**: Implemented from scratch using `javax.crypto.Mac` + `java.net.ServerSocket` — no extra HTTP libraries needed.
