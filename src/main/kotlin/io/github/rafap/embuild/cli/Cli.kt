package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.check
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import io.github.rafap.embuild.core.project.Project
import io.github.rafap.embuild.debugMode
import java.nio.file.Path

class Cli : FCliktCommand(name = "embuild") {
    val debugOpt by option(
        "--debug", "-d",
        help = "Enable debug mode for verbose output."
    ).flag(default = false).check { if (it) debugMode = true; true }

    val projectPath by option(
        "-p", "--path",
        help = "Directory or project file path to use instead of the current directory.",
    ).check {
        Project.setSearchPath(Path.of(it))
        true
    }

    override fun help(context: Context): String =
        """
        **Embuild** is a build system for C projects.

        Manage projects and generate Makefiles for applications and libraries.
        """.trimIndent()

    override fun run() = Unit
}