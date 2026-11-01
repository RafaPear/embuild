package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.NoSuchSubcommand
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.mordant.rendering.TextColors
import io.github.rafap.embuild.debugMode

abstract class FCliktDebugCommand(name: String? = null) : FCliktCommand(name) {
    override val hiddenFromHelp get() = !debugMode

    // Only allow this command to run in debug mode, otherwise throw an error.
    protected fun enforceDebugMode() {
        if (!debugMode) throw NoSuchSubcommand(commandName)
    }
}