package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.option
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.choose
import io.github.rafap.embuild.cli.ui.textinput.TextPrompt.Companion.ask
import io.github.rafap.embuild.core.BuildProfile

class Profile : FCliktCommand(name = "profile") {
    override fun help(context: Context): String = """
    Manage reusable build profiles for the current **Embuild** project.

    Create profiles containing project variable definitions, select the active profile, or inspect the available profiles. Profiles allow you to maintain different configurations for applications, build environments, and deployment modes.

    **Examples:**
    
      - `embuild profile`: Interactively select a profile or clear the current selection.
      - `embuild profile --select lab5-debug`: Select the lab5-debug profile.
      - `embuild profile lab5 --variables "APP=labs/lab5"`: Create a profile for the lab5 application.
      - `embuild profile lab5-debug --variables "APP=labs/lab5 OPENOCD_GDB="`: Create a debugging profile with custom variables.
    """.trimIndent()

    private val name by argument().optional()
    private val variables by option(
        "-v", "--variables",
        help = "Space-separated NAME=value entries for a new profile.",
    )
    private val select by option("-s", "--select", help = "Select a profile for this invocation.")

    override fun run() {
        val embuild = loadEmbuildAnimated()
        val interactiveSelection = select == null && name == null && embuild.profiles.isNotEmpty()
        val selected = select ?: if (interactiveSelection) {
            terminal.choose("Select a profile", listOf("None") + embuild.profiles.keys.toList())
        } else null
        if (interactiveSelection && selected == "None") {
            embuild.setProfile(null)
            embuild.regenerateProject()
            ok("No profile selected.")
            return
        }
        if (selected != null) {
            embuild.setProfile(selected)
            embuild.regenerateProject()
            ok("Profile `${selected}` selected.")
            return
        }
        if (name == null) {
            if (embuild.profiles.isEmpty()) info("No build profiles are configured.")
            else embuild.profiles.keys.forEach(::info)
            return
        }
        val entries =
            (variables ?: terminal.ask("Variables (NAME=value pairs)")).split(Regex("\\s+")).filter(String::isNotBlank)
        require(entries.all { it.contains('=') }) { "Profile variables must use NAME=value syntax." }
        val profileName = name ?: cancel()
        embuild.addProfile(profileName, BuildProfile(entries))
        embuild.regenerateProject()
        ok("Profile `${profileName}` added.")
    }
}
