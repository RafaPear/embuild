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

class Summary : FCliktCommand() {

    override fun help(context: Context): String =
        "Show a summary of the current **Embuild** project."

    override fun run() {
        requireProjectExists()
        val project = Project.load()
            ?: error("Failed to load the project. Make sure the project file is valid.")

        val modules = project.getModules()
        if (modules.isEmpty()) {
            info("Project `${project.name}` has no modules yet. Run `embuild module` to add one.")
            return
        }

        val known = modules.map { it.name }.toSet()

        val content = grid {
            padding { right = 2 }
            row {
                cell(bold("Module"))
                cell(bold("Path"))
                cell(bold("Compiler"))
                cell(bold("Depends on"))
                cell(bold("Targets"))
            }
            modules.forEach { module ->
                // A broken Makefile must not break the whole summary.
                val targets = runCatching { module.getMetadata(known).targets.size }
                    .map { it.toString() }
                    .getOrElse { yellow("invalid") }

                row {
                    cell(cyan(module.name))
                    cell(module.path)
                    cell(module.cc)
                    cell(module.dependencies.joinToString().ifEmpty { dim("-") })
                    cell(targets)
                }
            }
        }

        terminal.println(
            Panel(
                content = content,
                title = Text(bold("Project: ${project.name} (${modules.size} modules)")),
                expand = false,
            )
        )
    }
}