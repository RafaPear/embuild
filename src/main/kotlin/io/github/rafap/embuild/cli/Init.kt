package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import io.github.rafap.embuild.Project
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.askYesNo

class Init : FCliktCommand() {

    override fun help(context: Context): String =
        "Set up a new **Embuild** project in the current folder."

    private val name by argument(help = "Name of the new project.")

    override fun run() {
        if (Project.exists()) {
            val name = Project.load()?.name
            this@Init.error("An Embuild project ('$name') already exists in this directory.")
        }

        val project = Project(name)

        if (terminal.askYesNo("Do you want to add a module to this project?")) {
            Module().add(project)
            while (terminal.askYesNo("Do you want to add another module?")) {
                Module().add(project)
            }
        }
        Regenerate().regen(project)

        project.store()

        alert(
            "The current version of Embuild is in early development. " +
                    "In the future you will be able to specify the modules when initializing a " +
                    "project, but for now you will have to edit the project file manually to add modules."
        )

        ok("Created Embuild project '$name'.")
    }
}