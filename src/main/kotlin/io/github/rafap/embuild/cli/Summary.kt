package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.rendering.TextStyles.dim
import com.github.ajalt.mordant.table.grid
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text
import io.github.rafap.embuild.core.Embuild
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.cli.ui.EmptyState

class Summary : FCliktCommand() {

    override fun help(context: Context): String =
        "Show a summary of the current **Embuild** project."

    private val module by option(
        "--module", "-m",
        help = "Show summary for a specific module."
    )

    override fun run() {
        val embuild = loadEmbuild()
        val moduleName = module?.takeIf { it.isNotBlank() }

        if (moduleName != null) {
            if (embuild.module(moduleName) == null) {
                error("Module `$moduleName` not found in this project.")
            }

            runModuleSummary(embuild, moduleName)
        } else {
            runGenericSummary(embuild)
        }
    }

    fun runGenericSummary(embuild: Embuild) {
        val modules = embuild.modules
        if (modules.isEmpty()) {
            EmptyState.show(
                terminal,
                "Project is empty",
                "Project `${embuild.name}` has no modules yet.",
                "embuild module",
            )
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
                title = Text(bold("Project: ${embuild.name} (${modules.size} modules)")),
                expand = false,
            )
        )
    }

    private fun dashIfEmpty(value: String) = value.ifEmpty { dim("-") }

    fun runModuleSummary(embuild: Embuild, moduleName: String) {
        val module = embuild.module(moduleName)
            .errorIfNull("Module `$moduleName` not found in project `${embuild.name}`.")

        val variables = module.vars
        val content = grid {
            padding { right = 2 }

            fun field(label: String, value: Any) = row {
                cell(bold(label))
                cell(value)
            }

            field("Path", module.path)
            field("Compiler", module.cc)
            field("Depends on", dashIfEmpty(module.dependencies.joinToString()))
            field("CFlags", dashIfEmpty(module.cflags.joinToString()))
            if (module is Application) {
                field("LDFlags", dashIfEmpty(module.ldflags.joinToString()))
            }
            field(
                "Variables",
                if (variables.isEmpty()) dim("-")
                else grid {
                    padding { right = 2 }
                    variables.forEach { (key, _) ->
                        row {
                            cell(cyan(key))
                            cell(dim("="))
                            cell(variables.resolveJoined(key) ?: dim("-"))
                        }
                    }
                }
            )
        }

        terminal.println(
            Panel(
                content = content,
                title = Text(bold("Project: ${embuild.name} - Module: ${module.name}")),
                expand = false,
            )
        )
    }
}