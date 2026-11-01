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
        "--debug", "-d", help = "Enable debug mode for verbose output."
    ).flag(default = false).check { if (it) debugMode = true; true }

    val projectPath by option(
        "-p", "--path",
        help = "Directory or project file path to use instead of the current directory.",
    ).check {
        Project.setSearchPath(Path.of(it))
        true
    }

    override fun help(context: Context): String = """
    **Embuild** is a build system for C projects.

    Configure projects, manage modules and applications, define reusable build profiles and custom targets, and generate Makefiles to build and execute your projects.

    > **Examples:**
    
      - `embuild --help`: Display available commands and global options.
      - `embuild --path ./my-project check`: Run a command using a specific project directory.
      - `embuild --debug check`: Enable verbose diagnostic output.
      """.trimIndent()

    override fun run() = Unit
}