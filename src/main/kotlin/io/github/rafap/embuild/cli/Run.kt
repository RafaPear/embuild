package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.arguments.transformAll
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.transformAll
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.mordant.rendering.TextColors
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.choose
import io.github.rafap.embuild.cli.ui.EmptyState
import io.github.rafap.embuild.module.BuildModule
import java.io.File

class Run : FCliktCommand() {

    override fun help(context: Context): String = "Run a target of a module in the current **Embuild** project."

    private val moduleName by option(
        "--module", "-m",
        help = "Select the module."
    )

    private val targetOption by option(
        "--target", "-t",
        help = "Target to run.",
    )

    private val targetName by argument(
        name = "target",
        help = "Target to run.",
    ).optional()

    override fun run() {
        val embuild = loadEmbuild()
        val modules = embuild.modules
        if (modules.isEmpty()) {
            EmptyState.show(
                terminal,
                "No modules",
                "This project does not contain any build modules.",
                "embuild module",
            )
            return
        }
        if (targetName != null && targetOption != null) {
            error("Specify the target either as an argument or with --target, not both.")
        }

        val module = moduleName?.let { name ->
            modules.find { it.name == name }
                ?: error("Module `$name` not found in this project.")
        } ?: terminal.choose(
            title = "Select a module to run",
            options = modules,
        ) { it.name }

        val knownModules = modules.map { it.name }.toSet()
        val targets = module.getMetadata(knownModules).targets
        if (targets.isEmpty() && targetOption == null && targetName == null) {
            EmptyState.show(
                terminal,
                "No documented targets",
                "Module `${module.name}` does not expose documented Make targets.",
                "embuild regen",
            )
            return
        }

        val requestedTarget = targetOption ?: targetName
        val target = requestedTarget?.let { name ->
            targets.find { it.name == name }
                ?: error("Target `$name` not found in module `${module.name}`.")
        } ?: terminal.choose(
            title = TextColors.cyan(module.name),
            options = targets,
        ) { it.name }

        info("Running target '${target.name}' of module '${module.path}'...")

        val exitCode = module.runTarget(target.name)
        when (exitCode) {
            0 -> ok("Target '${target.name}' of module '${module.path}' completed successfully.")
            else -> error("Target '${target.name}' of module '${module.path}' failed with exit code $exitCode.")
        }
    }

    private fun BuildModule.runTarget(targetName: String): Int {
        val command = listOf("make", targetName)
        val process = ProcessBuilder(command).directory(File(path)).inheritIO().start()

        return process.waitFor()
    }
}