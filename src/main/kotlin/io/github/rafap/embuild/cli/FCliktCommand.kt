package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.installMordantMarkdown
import com.github.ajalt.mordant.terminal.Terminal
import io.github.rafap.embuild.Project
import io.github.rafap.embuild.cli.ui.Messages

abstract class FCliktCommand(name: String? = null) : CliktCommand(name) {
    protected val terminal by lazy { Terminal() }
    private val messageUi by lazy { Messages(terminal) }

    init {
        installMordantMarkdown()
    }

    class CancelledException : Exception("Operation cancelled by user.")

    protected fun cancel(): Nothing = throw CancelledException()

    protected fun <T> T?.errorIfNull(message: String): T {
        if (this == null) error(message)
        return this
    }

    protected fun error(message: String): Nothing = messageUi.error(message)
    protected fun warn(message: String) = messageUi.warn(message)
    protected fun info(message: String) = messageUi.info(message)
    protected fun ok(message: String) = messageUi.ok(message)
    protected fun alert(message: String, title: String = "WARNING") = messageUi.alert(message, title)

    protected fun loadProject(): Project {
        requireProjectExists()
        return Project.load().errorIfNull("Failed to load the project. Make sure the project file is valid.")
    }

    protected fun requireProjectExists() {
        if (!Project.exists()) {
            this@FCliktCommand.error(
                "No Embuild project found in the current directory. " + "Please run 'embuild init' to create a new project."
            )
        }
    }
}