package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.installMordantMarkdown
import com.github.ajalt.mordant.terminal.Terminal
import io.github.rafap.embuild.cli.ui.Loading.Companion.loading
import io.github.rafap.embuild.cli.ui.Messages
import io.github.rafap.embuild.core.Embuild

abstract class FCliktCommand(name: String? = null) : CliktCommand(name) {
    protected val terminal by lazy { Terminal() }
    protected val ui by lazy { Messages(terminal) }

    init {
        installMordantMarkdown()
    }

    class CancelledException : Exception("Operation cancelled by user.")

    protected fun cancel(): Nothing = throw CancelledException()

    protected fun <T> T?.errorIfNull(message: String): T {
        if (this == null) error(message)
        return this
    }

    protected fun error(message: String): Nothing = ui.error(message)
    protected fun warn(message: String) = ui.warn(message)
    protected fun info(message: String) = ui.info(message)
    protected fun ok(message: String) = ui.ok(message)
    protected fun alert(message: String, title: String = "WARNING") = ui.alert(message, title)

    protected fun loadEmbuildAnimated(): Embuild {
        return terminal.loading("Loading project...") {
            requireProjectExists()
            Embuild.load()
        }.errorIfNull("Failed to load the project. Make sure the project file is valid.")
    }

    protected fun loadEmbuild(): Embuild {
        requireProjectExists()
        return Embuild.load().errorIfNull("Failed to load the project. Make sure the project file is valid.")
    }

    protected fun loadProjectModules(): List<String> {
        return terminal.loading("Loading project modules...") {
            Embuild.load()?.modules?.map { it.name } ?: listOf("")
        }
    }

    protected fun requireProjectExists() {
        if (!Embuild.exists()) {
            this@FCliktCommand.error(
                "No Embuild project found in the current directory. " + "Please run 'embuild init' to create a new project."
            )
        }
    }
}