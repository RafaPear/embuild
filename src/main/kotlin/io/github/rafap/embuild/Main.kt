package io.github.rafap.embuild

import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.mordant.terminal.Terminal
import io.github.rafap.embuild.cli.*
import io.github.rafap.embuild.cli.ui.GoBackException
import io.github.rafap.embuild.cli.ui.Messages
import java.io.IOException

fun main(args: Array<String>) {
    try {
        Embuild()
            .subcommands(Init(), Targets(), Regenerate(), Module(), Summary(), Optimize(), Run())
            .main(args)
    } catch (e: Exception) {
        val terminal = Terminal()
        val messages = Messages(terminal)
        when (e) {
            is FCliktCommand.CancelledException -> messages.warn("Operation cancelled by user.")
            is IOException -> messages.error("I/O error: ${e.message}")
            is GoBackException -> return
            else -> messages.error("Unexpected error: ${e.message}")
        }
    }
}