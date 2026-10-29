package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.arguments.transformAll
import com.github.ajalt.mordant.rendering.TextColors
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.choose
import io.github.rafap.embuild.module.BuildModule
import java.io.File

class Run : FCliktCommand() {

    override fun help(context: Context): String = "Run a target of a module in the current **Embuild** project."

    private val moduleName by argument(
        name = "module",
        help = "Module whose target should be run.",
    ).optional().transformAll {
        it.firstOrNull()?.let { name -> loadProject().getModule(name) }
    }

    private val targetName by argument(
        name = "target",
        help = "Target to run.",
    ).optional().transformAll { it ->
        it.firstOrNull()?.let { name ->
            val module = moduleName ?: error("Module name must be specified if target name is provided.")
            val paths = loadProject().getModules().map { it.path }.toSet()
            module.getMetadata(paths).targets.find { t -> t.name == name }
        }
    }

    override fun run() {
        val project = loadProject()

        val module = moduleName ?: terminal.choose(
            title = "Select a module to run",
            options = project.getModules(),
        ) { it.name }

        val target = targetName ?: terminal.choose(
            title = TextColors.cyan(module.name),
            options = module.getMetadata(project.getModules().map { it.path }.toSet()).targets,
        ) { it.name }

        info("Running target '${target.name}' of module '${module.path}'...")
        when (module.runTarget(target.name)) {
            0 -> ok("Target '${target.name}' of module '${module.path}' completed successfully.")
            else -> error("Target '${target.name}' of module '${module.path}' failed.")
        }
    }

    private fun BuildModule.runTarget(targetName: String): Int {
        val command = listOf("make", targetName)
        val process = ProcessBuilder(command).directory(File(path)).inheritIO().start()

        return process.waitFor()
    }
}