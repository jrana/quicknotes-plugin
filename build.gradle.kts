
plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "1.9.21"
    id("org.jetbrains.intellij.platform") version "2.1.0"
}

group = providers.gradleProperty("pluginGroup").get()
version = providers.gradleProperty("pluginVersion").get()

kotlin {
    jvmToolchain(17)
}

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        intellijIdeaCommunity(providers.gradleProperty("platformVersion").get())
        instrumentationTools()
    }

    // Evernote Java SDK — provides NoteStore Thrift client + high-level wrappers
    implementation("com.evernote:evernote-api:1.25.1") {
        // Exclude http client artifacts already provided by the IntelliJ platform runtime
        exclude(group = "org.apache.httpcomponents")
        exclude(group = "commons-logging")
        exclude(group = "commons-codec")
    }
}

intellijPlatform {
    pluginConfiguration {
        name = providers.gradleProperty("pluginName").get()
        version = providers.gradleProperty("pluginVersion").get()
        description = """
            <p><b>QuickNotes</b> — A fast, elegant notes panel for IntelliJ IDEA.</p>
            <ul>
              <li>Add, edit, delete, and search multiple notes</li>
              <li>Navigate between notes with toolbar buttons</li>
              <li>Toggle line numbers globally</li>
              <li>Customize font size and text color</li>
              <li>Two-way Evernote sync via OAuth</li>
              <li>Full Unicode / multi-language support</li>
            </ul>
            <p>Notes are stored application-wide and shared across all projects.</p>
        """.trimIndent()
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild").get()
            untilBuild = providers.gradleProperty("pluginUntilBuild").get()
        }
    }
}
