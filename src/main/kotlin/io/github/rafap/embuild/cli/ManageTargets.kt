package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.option
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.choose
import io.github.rafap.embuild.cli.ui.textinput.TextPrompt.Companion.ask
import io.github.rafap.embuild.core.Embuild
import io.github.rafap.embuild.module.CustomTarget
import io.github.rafap.embuild.module.TargetRules

class ManageTargets : FCliktCommand(name = "target") {
    private val addName by option("-a", "--add", help = "Add a project target non-interactively.")
    private val removeName by option("-r", "--remove", help = "Remove a project target non-interactively.")
    private val commands by option("-c", "--commands", help = "Semicolon-separated target commands.")
    private val dependencies by option("-d", "--dependencies", help = "Space-separated target dependencies.")
    private val description by option("-s", "--description")
    override fun help(context: Context): String = """
    Manage custom Make targets for the project or its modules.

    Create, edit, and remove targets with custom commands and dependencies. Targets can be defined at the project level or associated with individual modules.

    **Examples:**
    
      - `embuild target`: Open the interactive target manager.
      - `embuild target --add flash --dependencies build --commands "openocd -c 'program firmware.bin'"`: Add a project target that depends on build.
      - `embuild target --remove flash`: Remove a custom project target.
    """.trimIndent()

    override fun run() {
        val embuild = loadEmbuildAnimated()
        if (addName != null || removeName != null) {
            when {
                addName != null -> {
                    embuild.addTarget(
                        addName!!,
                        CustomTarget(
                            dependencies.orEmpty().split(Regex("\\s+")).filter(String::isNotBlank),
                            commands.orEmpty().split(';').map(String::trim).filter(String::isNotBlank),
                            description,
                        ),
                    )
                    save(embuild)
                }

                removeName != null -> {
                    embuild.removeTarget(removeName!!)
                    save(embuild)
                }
            }
            return
        }
        if (terminal.choose("Manage targets for", listOf("Project", "Module")) == "Project") {
            manageProjectTargets(embuild)
        } else {
            manageModuleTargets(embuild)
        }
    }

    private fun manageProjectTargets(embuild: Embuild) {
        while (true) {
            when (terminal.choose("Project target action", listOf("Add", "Edit", "Remove", "Done"))) {
                "Add" -> embuild.addTarget(targetName(embuild.targets().keys), promptTarget())
                "Edit" -> chooseExisting(embuild.targets().keys, "edit")?.let {
                    embuild.replaceTarget(it, promptTarget(embuild.targets().getValue(it)))
                }

                "Remove" -> chooseExisting(embuild.targets().keys, "remove")?.let(embuild::removeTarget)
                "Done" -> break
            }
        }
        save(embuild)
    }

    private fun manageModuleTargets(embuild: Embuild) {
        val module = terminal.choose("Select a module", embuild.modules) { it.name }
        while (true) {
            when (terminal.choose("Module target action", listOf("Add", "Edit", "Remove", "Done"))) {
                "Add" -> {
                    val targets = module.customTargets ?: linkedMapOf<String, CustomTarget>().also {
                        module.customTargets = it
                    }
                    targets[targetName(targets.keys)] = promptTarget()
                }

                "Edit" -> chooseExisting(module.customTargets.orEmpty().keys, "edit")?.let {
                    module.customTargets!![it] = promptTarget(module.customTargets!!.getValue(it))
                }

                "Remove" -> chooseExisting(module.customTargets.orEmpty().keys, "remove")?.let {
                    module.customTargets!!.remove(it)
                    if (module.customTargets!!.isEmpty()) module.customTargets = null
                }

                "Done" -> break
            }
        }
        save(embuild)
    }

    private fun promptTarget(old: CustomTarget? = null): CustomTarget {
        val dependencies = terminal.ask(
            "Dependencies (space separated)",
            default = old?.dependencies?.joinToString(" "),
            allowEmpty = true,
        ).split(Regex("\\s+")).filter(String::isNotBlank)
        val commands = terminal.ask(
            "Commands (separate commands with `;`)",
            default = old?.commands?.joinToString("; "),
            allowEmpty = true,
        ).split(';').map(String::trim).filter(String::isNotBlank)
        val description =
            terminal.ask("Description (optional)", default = old?.description, allowEmpty = true).ifBlank { null }
        val usage = terminal.ask("Usage (optional)", default = old?.usage, allowEmpty = true).ifBlank { null }
        return CustomTarget(dependencies, commands, description, usage)
    }

    private fun targetName(existing: Set<String>): String = terminal.ask("Target name") { value ->
        when {
            value.isBlank() -> "Target name cannot be empty."
            !TargetRules.isValidName(value) -> "Use letters, numbers, '.', '_' or '-'."
            !TargetRules.isOverridable(value) -> "Target name '$value' is reserved."
            value in existing -> "Target name '$value' already exists."
            else -> null
        }
    }

    private fun chooseExisting(existing: Set<String>, action: String): String? = if (existing.isEmpty()) {
        warn("There are no custom targets to $action.")
        null
    } else {
        terminal.choose("Which target to $action?", existing.toList())
    }

    private fun save(embuild: Embuild) {
        embuild.regenerate()
        ok("Targets updated.")
    }
}
