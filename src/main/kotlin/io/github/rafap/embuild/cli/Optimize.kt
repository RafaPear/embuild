package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.mordant.table.grid
import com.github.ajalt.mordant.widgets.Text
import io.github.rafap.embuild.cli.ui.Confirmation.Companion.confirm
import io.github.rafap.embuild.cli.ui.panel

class Optimize : FCliktCommand() {
    private val assumeYes by option(
        "--yes", "-y",
        help = "Skip the confirmation prompt.",
    ).flag()

    override fun help(context: Context): String = """
    Optimize dependencies of the current **Embuild** project.

    Find static-library modules that are not reachable from any application, show the full removal list, and remove them after confirmation.

    This operation modifies project configuration and generated files. It also deletes the directories and contents of static-library modules that are not referenced as dependencies by another module.

    > **Examples:**
    
      - `embuild optimize`: Analyze dependencies and review the changes before applying them.
      - `embuild optimize --yes`: Optimize dependencies without requesting confirmation.
    """.trimIndent()

    override fun run() {
        val embuild = loadEmbuildAnimated()
        val candidates = embuild.unusedDependencies()
        if (candidates.isEmpty()) {
            info("No unused modules were found.")
            return
        }

        displayModules("Libraries and directories to remove", candidates)
        alert(
            "This command will modify your project configuration and Makefiles. It will delete the directories and contents of the listed static-library modules. " +
                    "Check the dependency configuration and back up any files you need before proceeding.",
        )

        if (!assumeYes && !terminal.confirm("Do you want to continue?")) cancel()

        val removed = embuild.optimizeDependencies()
        displayModules("Removed Modules", removed)
    }

    private fun displayModules(title: String, modules: List<String>) {
        terminal.println(
            panel(
                title = Text(title),
            ) {
                grid {
                    padding { right = 2 }
                    modules.forEach { moduleName ->
                        row {
                            cell(moduleName)
                        }
                    }
                }
            }
        )
    }
}
