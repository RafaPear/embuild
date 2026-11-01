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

    override fun help(context: Context): String =
        """
        Optimize dependencies of the current Embuild project.
        This command will analyze the dependencies of all modules in the project and attempt to optimize them.
        It will remove any unnecessary dependencies and update the Makefiles accordingly.
        Note: This command may modify the project configuration and Makefiles. It is recommended to back up your
        project before running this command.
        """.trimIndent()

    override fun run() {
        alert(
            "This command will modify your project configuration. No folders or files will be deleted, but the Makefiles and project configuration may be updated. " +
                    "It is recommended to back up your project before proceeding.",
        )

        if (!assumeYes && !terminal.confirm("Do you want to continue?")) cancel()
        else warn("There will be dragons.")

        val embuild = loadEmbuild()
        val removed = embuild.optimizeDependencies()
        displayRemovedModules(removed)
    }

    private fun displayRemovedModules(removedModules: List<String>) {
        if (removedModules.isEmpty()) {
            info("No unused modules were found.")
        } else {
            terminal.println(
                panel(
                    title = Text("Removed Modules"),
                ) {
                    grid {
                        padding { right = 2 }
                        removedModules.forEach { moduleName ->
                            row {
                                cell(moduleName)
                            }
                        }
                    }
                }
            )
        }
    }
}