package io.github.rafap.embuild

import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands
import io.github.rafap.embuild.cli.Check
import io.github.rafap.embuild.cli.Cli
import io.github.rafap.embuild.cli.Debug
import io.github.rafap.embuild.cli.FCliktCommand
import io.github.rafap.embuild.cli.Init
import io.github.rafap.embuild.cli.ManageTargets
import io.github.rafap.embuild.cli.Module
import io.github.rafap.embuild.cli.Optimize
import io.github.rafap.embuild.cli.Regen
import io.github.rafap.embuild.cli.Refactor
import io.github.rafap.embuild.cli.Run
import io.github.rafap.embuild.cli.Summary
import io.github.rafap.embuild.cli.Targets
import io.github.rafap.embuild.cli.ui.GoBackException
import io.github.rafap.embuild.error.ErrorHandler
import io.github.rafap.embuild.module.metadata.variables.VariablesException
import java.io.IOException
import kotlin.system.exitProcess

var debugMode = false
    set(value) {
        field = value
        if (value) println("[DEBUG]: Debug mode enabled.")
    }

fun main(args: Array<String>) {
    val errorHandler = ErrorHandler()
        .on<VariablesException.VerificationFailureException> { messages, e ->
            val errors = e.collector.errors
            val count = if (errors.size == 1) "1 error" else "${errors.size} errors"

            messages.printError("Variable verification failed for `${e.name}` ($count):")
            errors.forEach { messages.printError("  • ${it.message ?: it}") }
        }
        .on<FCliktCommand.CancelledException> { messages, _ -> messages.warn("Operation cancelled by user.") }
        .on<IOException> { messages, e -> messages.printError("I/O error: ${e.message}") }
        .on<GoBackException> { _, _ -> exitProcess(0) } // Do nothing, just go back.
        .on<ProgramResult> { _, e -> exitProcess(e.statusCode) }

    val result = errorHandler.run {
        Cli().subcommands(
            Init(), Targets(), Regen(),
            Module(), ManageTargets(), Summary(), Optimize(),
            Run(), Check(), Debug(), Refactor()
        ).main(args)
    }

    if (!result) exitProcess(1)
}