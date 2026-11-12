package io.github.rafap.embuild

import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands
import io.github.rafap.embuild.cli.*
import io.github.rafap.embuild.cli.ui.GoBackException
import io.github.rafap.embuild.cli.ui.Messages
import io.github.rafap.embuild.error.ErrorHandler
import io.github.rafap.embuild.module.metadata.variables.VariablesException
import io.github.rafap.ktask.cli.KtaskCommand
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
        .on<Messages.UserErrorException> { messages, e ->
            messages.printError(e.message ?: "An error occurred.")
        }
        .on<IOException> { messages, e -> messages.printError("I/O error: ${e.message}") }
        .on<GoBackException> { _, _ -> exitProcess(0) } // Do nothing, just go back.
        .on<ProgramResult> { _, e -> exitProcess(e.statusCode) }


    val result = errorHandler.run {
        Cli().subcommands(
            Init(), Targets(), Regen(),
            Module(), ManageTargets(), Summary(), Optimize(),
            Run(), Check(), Refactor(), Profile(), KtaskCommand()
        ).main(args)
    }

    if (!result) exitProcess(1)
}