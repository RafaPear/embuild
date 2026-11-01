package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import io.github.rafap.embuild.cli.ui.Loading.Companion.loading
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.askYesNo
import io.github.rafap.embuild.core.Embuild
import io.github.rafap.embuild.core.project.Project

class Init : FCliktCommand() {

    override fun help(context: Context): String = """
    Initialize a new **Embuild** project in the current directory.

    Creates the project configuration, optionally lets you add modules interactively, and generates the required project files and local wrapper.

    > **Examples:**
    
      - `embuild init my-project`: Initialize a project named 'my-project'.
      - `embuild init firmware`: Create a project for an embedded firmware application.
    """.trimIndent()

    private val name by argument(help = "Name of the new project.")

    override fun run() {
        if (Embuild.exists()) {
            val existingName = Embuild.load()?.name
            error("An Embuild project ('$existingName') already exists in this directory.")
        }
        alert(
            "The current version of Embuild is in early development. " + "In the future you will be able to specify the modules when initializing a " + "project, but for now you will have to edit the project file manually to add modules."
        )
        val embuild = Embuild(Project(name))

        if (terminal.askYesNo("Do you want to add a module to this project?")) {
            Module().add(embuild.project)

            while (terminal.askYesNo("Do you want to add another module?")) {
                Module().add(embuild.project)
            }
        }

        terminal.loading("Generating project files...") {
            Regen().regenAll(embuild)
            Regen().regenWrapper(embuild)
        }

        ok("Created Embuild project '$name'.")
    }
}
