package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.rendering.TextStyles.dim
import com.github.ajalt.mordant.table.grid
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text
import io.github.rafap.embuild.cli.ui.EmptyState
import io.github.rafap.embuild.cli.ui.Loading.Companion.loading
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.choose
import io.github.rafap.embuild.core.Embuild
import io.github.rafap.embuild.module.BuildModule
import io.github.rafap.embuild.module.metadata.MakeNamed
import io.github.rafap.embuild.module.metadata.ModuleReferences

class Targets : FCliktCommand() {
    private val root by option(
        "--root", "-r",
        help = "Show targets for the project-root Makefile.",
    ).flag()
    private val moduleName by option(
        "--module", "-m",
        help = "Show targets for a specific module.",
    )
    private val json by option("-j", "--json", help = "Print machine-readable JSON.").flag()

    override fun help(context: Context): String = """
    Display available Make targets and parameters for the project or one of its modules.

    Inspect project-level built-in and custom targets, or explore a module's documented targets, usage instructions, and build parameters. Results can also be exported as JSON for use in scripts and other tools.

    > **Examples:**
    
      - `embuild targets`: Select a module and display its targets and parameters.
      - `embuild targets --root`: Display project-level targets.
      - `embuild targets --module drivers`: Display targets and parameters for the drivers module.
      - `embuild targets --module drivers --json`: Export the module's targets and parameters as JSON.
      - `embuild targets --root --json`: Export project-level targets as JSON.
    """.trimIndent()

    override fun run() {
        val embuild = loadEmbuildAnimated()
        if (root) {
            require(moduleName == null) { "Specify either --root or --module, not both." }
            printRootTargets(embuild)
            return
        }
        val module = selectModule(embuild, moduleName)
        if (json) {
            val known = embuild.modules.map { it.name }.toSet()
            val metadata = module.getMetadata(known, embuild.root)
            terminal.println(
                """{"module":"${module.name}","targets":[${metadata.targets.joinToString(",") { "\"${it.name}\"" }}],"variables":[${
                    metadata.variables.joinToString(
                        ","
                    ) { "\"${it.name}\"" }
                }]}""")
            return
        }
        printMetadata(module, embuild)
    }

    private data class RootTarget(
        override val name: String,
        override val description: String?,
        val usage: String?,
    ) : MakeNamed

    private fun printRootTargets(embuild: Embuild) {
        val builtIns = listOf(
            RootTarget("all", "Build the default application.", "make"),
            RootTarget("build", "Build the selected application.", "make build"),
            RootTarget("clean", "Remove generated build artifacts.", "make clean"),
        )
        val custom = embuild.targets().map { (name, target) ->
            RootTarget(name, target.description, target.usage)
        }
        val targets = (builtIns + custom).map { it to it.usage?.let { usage -> "usage: $usage" } }

        if (json) {
            terminal.println(
                """{"root":true,"targets":[${targets.joinToString(",") { "\"${it.first.name}\"" }}]}"""
            )
            return
        }
        printPanel("Targets: project root", targets)
    }

    private fun selectModule(embuild: Embuild, requestedName: String?): BuildModule {
        val modules = terminal.loading("Loading modules...") { embuild.modules }
        if (modules.isEmpty()) {
            EmptyState.show(
                terminal,
                "No modules",
                "This project does not contain any build modules.",
                "embuild module",
            )
            error("Cannot select a module from an empty project.")
        }
        requestedName?.let { name ->
            return modules.find { it.name == name } ?: error("Module `$name` not found in this project.")
        }

        return terminal.choose(
            title = "Select a module",
            options = modules,
        ) { it.name }
    }

    private fun printMetadata(module: BuildModule, embuild: Embuild) {
        val metadata = terminal.loading("Loading modules...") {
            val known = embuild.modules.map { it.name }.toSet()
            module.getMetadata(known, embuild.root)
        }

        if (metadata.isEmpty) {
            return info("No documented targets or parameters for module '${module.path}'.")
        }

        val targets = terminal.loading("Mapping targets...") {
            metadata.targets.map {
                it to it.usage?.let { u -> "usage: $u" }
            }
        }

        val variables = terminal.loading("Mapping variables...") {
            metadata.variables.map {
                it to "default: ${it.defaultValue}"
            }
        }

        printPanel("Targets: ${module.path}", targets)

        printPanel("Parameters: ${module.path}", variables)
    }

    private fun printPanel(title: String, rows: List<Pair<MakeNamed, String?>>) {
        if (rows.isEmpty()) return

        val content = grid {
            rows.forEach { (info, extra) ->
                row {
                    cell(cyan(info.name))
                    cell(info.description?.let { "- ${highlight(it)}" } ?: "")
                    cell(extra?.let { dim(highlight(it)) } ?: "")
                }
            }
        }

        terminal.println(Panel(content, Text(bold("$title (${rows.size})")), expand = false))
    }

    /** Collapses multi-line text into one line and colors `@module` references. */
    private fun highlight(text: String): String =
        ModuleReferences.REGEX.replace(text.lines().joinToString(" ") { it.trim() }) {
            yellow(it.value)
        }
}