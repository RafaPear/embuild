package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.rendering.TextStyles.dim
import com.github.ajalt.mordant.table.grid
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text
import io.github.rafap.embuild.Project
import io.github.rafap.embuild.cli.ui.Loading.Companion.loading
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.choose
import io.github.rafap.embuild.module.BuildModule
import io.github.rafap.embuild.module.metadata.MakeNamed
import io.github.rafap.embuild.module.metadata.ModuleReferences

class Targets : FCliktCommand() {

    override fun help(context: Context): String = """
        Display available targets and parameters, grouped by module.

        Without arguments, lists the available modules.
        With a module name, lists its documented targets and parameters.
    """.trimIndent()

    override fun run() {
        val project = loadProject()
        val module = selectModule(project)
        printMetadata(module, project)
    }

    private fun selectModule(project: Project): BuildModule {
        val modules = terminal.loading("Loading modules...") { project.getModules() }
        if (modules.isEmpty()) error("No modules found in this project.")

        return terminal.choose(
            title = "Select a module",
            options = modules,
        ) { it.name }
    }

    private fun printMetadata(module: BuildModule, project: Project) {
        val metadata = terminal.loading("Loading modules...") {
            val known = project.getModules().map { it.path }.toSet()
            module.getMetadata(known)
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