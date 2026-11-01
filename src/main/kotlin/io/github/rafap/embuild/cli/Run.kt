package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.mordant.rendering.TextColors
import io.github.rafap.embuild.cli.ui.EmptyState
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.choose
import io.github.rafap.embuild.core.Embuild
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.BuildModule
import io.github.rafap.embuild.module.TargetRules
import io.github.rafap.embuild.module.metadata.variables.Variables
import java.nio.file.Path

class Run : FCliktCommand() {

    override fun help(context: Context): String =
        "Run a target of a module or the project root in the current **Embuild** project."

    private val moduleName by option(
        "--module", "-m",
        help = "Select the module."
    )

    private val root by option(
        "-r", "--root",
        help = "Run a target from the project-root Makefile.",
    ).flag()

    private val debug by option(
        "--debug", "-d",
        help = "Run the selected application in debug deployment mode.",
    ).flag()

    private val applicationName by option(
        "--app", "-a",
        help = "Select an application for this invocation.",
    )

    private val targetOption by option(
        "--target", "-t",
        help = "Target to run.",
    )

    private val targetName by argument(
        name = "target",
        help = "Target to run.",
    ).optional()
    private val definitions by option(
        "-D", "--define",
        help = "Temporarily override a project variable (NAME=value).",
    ).multiple()

    override fun run() {
        val embuild = loadEmbuild()
        applyDefinitions(embuild, definitions)
        val modules = embuild.modules

        if (targetName != null && targetOption != null) {
            error("Specify the target either as an argument or with --target, not both.")
        }

        if (root && moduleName != null) {
            error("Specify either --root or --module, not both.")
        }

        if (root) {
            val requestedRootTarget =
                targetOption ?: targetName ?: if (debug || applicationName != null) "deploy" else null
            runRootTarget(embuild, requestedRootTarget)
            return
        }

        val selectedApplication = selectApplication(embuild)
        selectedApplication?.let { embuild.setVariable("APP", it.path) }
        val interactiveApplication = selectedApplication != null && applicationName == null

        val requestedTarget = targetOption ?: targetName ?: if (debug || applicationName != null) "deploy" else null
        val runRoot = selectedApplication != null || (moduleName == null && requestedTarget != null)
        if (runRoot) {
            runRootTarget(embuild, requestedTarget, selectedApplication)
            return
        }
        if (modules.isEmpty()) {
            EmptyState.show(
                terminal,
                "No modules",
                "This project does not contain any build modules.",
                "embuild module",
            )
            return
        }

        val module = moduleName?.let { name ->
            modules.find { it.name == name }
                ?: error("Module `$name` not found in this project.")
        } ?: terminal.choose(
            title = "Select a module to run",
            options = modules,
        ) { it.name }

        val knownModules = modules.map { it.name }.toSet()
        val targets = module.getMetadata(knownModules, embuild.root).targets
        if (targets.isEmpty() && targetOption == null && targetName == null) {
            EmptyState.show(
                terminal,
                "No documented targets",
                "Module `${module.name}` does not expose documented Make targets.",
                "embuild regen",
            )
            return
        }

        val target = requestedTarget?.let { name ->
            targets.find { it.name == name }
                ?: error("Target `$name` not found in module `${module.name}`.")
        } ?: terminal.choose(
            title = TextColors.cyan(module.name),
            options = targets,
        ) { it.name }

        info("Running target '${target.name}' of module '${module.path}'...")

        when (val exitCode = module.runTarget(target.name, embuild.profileDefinitions() + definitions, embuild.root)) {
            0 -> ok("Target '${target.name}' of module '${module.path}' completed successfully.")
            else -> error("Target '${target.name}' of module '${module.path}' failed with exit code $exitCode.")
        }
    }

    private fun Embuild.profileDefinitions(): List<String> =
        selectedProfileVariables.map { (name, value) -> "$name=$value" }

    private fun Embuild.rootDefinitions(target: String, applicationPath: String? = null): List<String> {
        val effectiveVariables = if (applicationPath == null) {
            projectVariables
        } else {
            projectVariables + Variables(initial = mapOf("APP" to listOf(applicationPath)))
        }
        val rootTargets = targets()
        val reachable = buildSet {
            fun visit(name: String) {
                if (!add(name)) return
                rootTargets[name]?.dependencies
                    ?.filter { ":" !in it }
                    ?.forEach(::visit)
            }
            visit(target)
        }
        val references = rootTargets
            .filterKeys { it in reachable }
            .values
            .flatMap { it.commands }
            .flatMap { ROOT_VARIABLE.findAll(it).map { match -> match.groupValues[1] } }
            .toMutableSet()
        if (effectiveVariables.resolve("APP") != null) references += "APP"

        return effectiveVariables
            .filter { (name, _) -> name in references }
            .map { (name, _) ->
                "$name=${effectiveVariables.resolve(name)?.joinToString(" ").orEmpty()}"
            }
            .toList()
    }

    private fun Embuild.rootTargetUsesApplication(target: String): Boolean {
        val rootTargets = targets()
        val reachable = buildSet {
            fun visit(name: String) {
                if (!add(name)) return
                rootTargets[name]?.dependencies
                    ?.filter { ":" !in it }
                    ?.forEach(::visit)
            }
            visit(target)
        }
        return rootTargets
            .filterKeys { it in reachable }
            .values
            .flatMap { it.commands }
            .any { ROOT_VARIABLE.containsMatchIn(it) && "$(APP)" in it }
    }

    private fun runRootTarget(
        embuild: Embuild,
        requested: String?,
        application: Application? = null,
    ) {
        val targets = buildSet {
            addAll(TargetRules.builtInNames)
            addAll(embuild.targets().keys)
            addAll(if (embuild.doxygen != null) setOf("docs") else emptySet())
        }.toList().sorted()
        if (targets.isEmpty()) {
            EmptyState.show(
                terminal,
                "No root targets",
                "The project-root Makefile does not expose any runnable targets.",
                "embuild regen",
            )
            return
        }
        val target = requested ?: terminal.choose("Select a root target", targets)
        require(target in targets) {
            "Root target `$target` was not found. Available targets: ${targets.joinToString(", ")}."
        }

        val targetUsesApplication = embuild.rootTargetUsesApplication(target)
        val selectedApplication = application ?: when {
            applicationName != null -> selectApplication(embuild, force = true)
            targetUsesApplication && !selectApplicationProfile(embuild) ->
                selectApplication(embuild, force = true)

            else -> null
        }
        selectedApplication?.let { embuild.setVariable("APP", it.path) }
        val applicationPath = selectedApplication?.path ?: embuild.projectVariables.resolve("APP")?.singleOrNull()
        val interactiveApplication = targetUsesApplication && applicationName == null

        info("Running root target '$target'...")
        val debugDeployment = debug || (
                interactiveApplication &&
                        target == "deploy" &&
                        terminal.choose(
                            "Select deployment mode",
                            listOf("Normal deployment", "Debug deployment"),
                        ) == "Debug deployment"
                )
        val debugDefinitions = if (debugDeployment && target == "deploy") {
            listOf("OPENOCD_GDB=")
        } else {
            emptyList()
        }
        val command = buildList {
            addAll(listOf("make"))
            addAll(embuild.rootDefinitions(target, applicationPath))
            addAll(debugDefinitions)
            addAll(this@Run.definitions)
            addAll(listOf(target))
        }
        val exitCode = ProcessBuilder(command)
            .directory(embuild.root.toFile())
            .inheritIO()
            .start()
            .waitFor()
        when (exitCode) {
            0 -> ok("Root target '$target' completed successfully.")
            else -> error("Root target '$target' failed with exit code $exitCode.")
        }
    }

    private fun selectApplicationProfile(embuild: Embuild): Boolean {
        val profiles = embuild.profiles.keys.filter { name ->
            embuild.profiles.getValue(name).asMap()["APP"] != null &&
                    !name.endsWith("-debug")
        }
        if (profiles.isEmpty()) return false

        val initialIndex = profiles.indexOf(embuild.selectedProfile).takeIf { it >= 0 } ?: 0
        embuild.setProfile(terminal.choose("Select a profile", profiles, initialIndex))
        return true
    }

    private fun applyDefinitions(
        embuild: Embuild,
        values: List<String>,
    ) {
        values.forEach { definition ->
            val parts = definition.split('=', limit = 2)
            require(parts.size == 2 && parts[0].isNotBlank()) {
                "Definitions must use NAME=value syntax."
            }

            embuild.setVariable(parts[0], parts[1])
        }
    }

    private fun selectApplication(embuild: Embuild, force: Boolean = false): Application? {
        val applications = embuild.applications
        if (applications.isEmpty()) {
            require(applicationName == null) { "Application `$applicationName` was not found in this project." }
            return null
        }

        if (applicationName != null) {
            return applications.find { it.name == applicationName }
                ?: error("Application `$applicationName` not found in this project.")
        }

        val shouldChoose = force || moduleName == null &&
                (root || targetName == null && targetOption == null)
        return if (shouldChoose) {
            terminal.choose("Select an application", applications) { it.name }
        } else {
            null
        }
    }

    private fun BuildModule.runTarget(
        targetName: String,
        definitions: List<String>,
        projectRoot: Path,
    ): Int {
        val command = buildList {
            addAll(listOf("make"))
            addAll(definitions)
            addAll(listOf(targetName))
        }
        val process = ProcessBuilder(command)
            .directory(projectRoot.resolve(path).toFile())
            .inheritIO()
            .start()

        return process.waitFor()
    }

    companion object {
        private val ROOT_VARIABLE = Regex("""\$\(([A-Za-z_][A-Za-z0-9_]*)\)""")
    }
}