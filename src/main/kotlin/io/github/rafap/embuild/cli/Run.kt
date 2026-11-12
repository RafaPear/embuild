package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.optionalValue
import io.github.rafap.embuild.cli.ui.EmptyState
import io.github.rafap.embuild.cli.ui.GoBackException
import io.github.rafap.embuild.cli.ui.Loading.Companion.loading
import io.github.rafap.embuild.cli.ui.Messages
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.choose
import io.github.rafap.embuild.core.Embuild
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.BuildModule
import io.github.rafap.embuild.module.TargetRules
import io.github.rafap.embuild.module.metadata.variables.Variables
import java.io.IOException
import java.nio.file.Path

/**
 * Runs a target of the project root or of a single module.
 *
 * Which Makefile is used:
 * - `--root`, `--app`, or a target without `--module` → the project-root Makefile.
 * - `--module`, or no arguments in a project without applications → a module Makefile.
 * - No arguments in a project with applications → the project-root Makefile, asking what to run.
 *
 * Running a root target asks for the target, profile and application (when the target may
 * need one). Each question is skipped when a command-line option or the selected profile
 * already provides the answer. The profile menu also offers to keep the currently selected
 * profile. Build and deployment behavior, including debug settings, is controlled by the
 * selected profile rather than separate command-line switches.
 *
 * Module targets receive the same variables as root targets would: project variables first,
 * then the selected profile's variables, then explicit `-D` values (later sources win). Without
 * this, a module Makefile that relies on a project variable (a toolchain or library path, say)
 * would see it empty, e.g. `make -C $(SOME_PATH)` failing with "option requires an argument -- C".
 *
 * Interactive questions are asked as a small wizard: Esc / Backspace goes back to the
 * previous question, and Esc on the first question cancels. Nothing is applied to the
 * project until every question has been answered.
 */
class Run : FCliktCommand() {

    override fun help(context: Context): String = """
    Run a target of a module or the project root in the current **Embuild** project.

    Select targets interactively or specify one directly. Root targets can use a build profile and application, while module targets execute using the selected profile and project variables.

    When running interactively, you can keep the currently selected profile or choose another. Build and deployment configurations, including debug settings, are controlled by profiles.

    **Examples:**
    
      - `embuild run`: Start the interactive target selection.
      - `embuild run deploy`: Run the project-root deploy target.
      - `embuild run --root build`: Run the project-root build target.
      - `embuild run --module drivers`: Select and run a target from the drivers module.
      - `embuild run deploy --profile lab5-debug`: Deploy using the lab5-debug profile.
      - `embuild run --app lab5`: Deploy the lab5 application.
      - `embuild run deploy -D OPENOCD_GDB=`: Override a project variable for this execution.
    """.trimIndent()

    private val moduleName by option(
        "--module", "-m",
        help = "Select the module.",
    )

    private val root by option(
        "-r", "--root",
        help = "Run a target from the project-root Makefile.",
    ).flag()

    private val applicationName by option(
        "--app", "-a",
        help = "Select an application for this invocation.",
    )

    private val targetName by argument(
        name = "target",
        help = "Target to run.",
    ).optional()

    private val definitions by option(
        "-D", "--define",
        help = "Temporarily override a project variable (NAME=value).",
    ).multiple()

    private val profileName by option(
        "--profile", "-p",
        help = """
            Select a build profile for this invocation.
            Use `current` or leave it blank to keep the profile already selected in the project and skip
            the interactive prompt.
        """.trimIndent(),
    ).optionalValue("current")

    private val silent by option(
        "--silent", "-s",
        help = "Suppress all make output except errors.",
    ).flag()

    private val feedback by lazy { Messages(terminal) }

    /** `-D NAME=value` pairs, parsed (and validated) once. */
    private val parsedDefinitions: List<Pair<String, String>> by lazy {
        definitions.map { definition ->
            val name = definition.substringBefore('=')
            if ('=' !in definition || name.isBlank()) {
                error("Definitions must use NAME=value syntax, but got `$definition`.")
            }
            name to definition.substringAfter('=')
        }
    }

    /** Names of the variables overridden with `-D`. */
    private val overriddenNames: Set<String> by lazy { parsedDefinitions.mapTo(mutableSetOf()) { it.first } }

    /** The target given on the command line, or the default deployment target for `--app`. */
    private val requestedTarget: String?
        get() = targetName ?: if (applicationName != null) "deploy" else null

    // ---------------------------------------------------------------------------------------
    // Entry point
    // ---------------------------------------------------------------------------------------

    override fun run() {
        validateOptions()

        val embuild = loadEmbuildAnimated()
        terminal.loading("Preparing to run...") {
            Regen().regenMakefiles(embuild, true)
            applyProfile(embuild)
            applyDefinitions(embuild)
        }

        if (shouldRunRoot(embuild)) runRootFlow(embuild) else runModuleFlow(embuild)
    }

    private fun validateOptions() {
        if (root && moduleName != null) error("Specify either --root or --module, not both.")
        if (applicationName != null && moduleName != null) {
            error("--app only applies to the project root and cannot be combined with --module.")
        }
        if (applicationName != null && parsedDefinitions.any { it.first == "APP" }) {
            error("--app conflicts with -D APP=...; use only one of them.")
        }
    }

    private fun shouldRunRoot(embuild: Embuild): Boolean =
        root || applicationName != null ||
                (moduleName == null && (requestedTarget != null || embuild.applications.isNotEmpty()))

    private fun applyProfile(embuild: Embuild) {
        val name = profileName ?: return

        if (name == "current") return

        if (name !in embuild.profiles) {
            error("Profile `$name` not found. Available profiles: ${embuild.profiles.keys.joinToString(", ")}.")
        }

        embuild.setProfile(name)
    }

    private fun applyDefinitions(embuild: Embuild) {
        parsedDefinitions.forEach { (name, value) -> embuild.setVariable(name, value) }
    }

    private fun getCurrProfile(embuild: Embuild): String? {
        return profileName?.let { if (it == "current") null else it } ?: embuild.selectedProfile
    }

    // ---------------------------------------------------------------------------------------
    // Root flow
    // ---------------------------------------------------------------------------------------

    private fun runRootFlow(embuild: Embuild) {
        val graph = terminal.loading("Building root graph...") {
            embuild.rootGraph()
        }
        val availableTargets = terminal.loading("Reading the root targets...") {
            buildSet {
                addAll(TargetRules.builtInNames) // all, build, clean: generated, so not part of the graph
                addAll(graph.names)
                if (embuild.doxygen != null) add("docs")
            }.sorted()
        }

        if (availableTargets.isEmpty()) {
            EmptyState.show(
                terminal,
                "No root targets",
                "The project-root Makefile does not expose any runnable targets.",
                "embuild regen",
            )
            return
        }

        val explicitApplication = applicationName?.let { findApplication(embuild, it) }
        val applicationPinned = explicitApplication != null ||
                parsedDefinitions.any { it.first == "APP" }

        val choices = RootChoices()
        val completed = runWizard(
            listOf(
                { promptRootTarget(embuild, availableTargets, choices) },
                { promptProfile(embuild, choices) },
                { promptApplication(embuild, graph, choices, applicationPinned) },
            )
        )
        if (!completed) {
            info("Cancelled.")
            return
        }

        val target = checkNotNull(choices.target)
        val call: () -> Int =
            terminal.loading("Setting up...") {
                // Every question is answered: only now touch the project.
                choices.profile?.let {
                    embuild.setProfile(it)
                    applyDefinitions(embuild) // explicit -D values always win over a profile
                }
                val application = explicitApplication ?: choices.application
                application?.let { embuild.setVariable("APP", it.path) }
                val applicationPath = application?.path ?: embuild.projectVariables.resolve("APP")?.singleOrNull()

                val arguments = buildList {
                    addAll(
                        embuild.rootDefinitions(graph, target, applicationPath)
                            .filter { it.substringBefore('=') !in overriddenNames })
                    addAll(definitions)
                    add(target)
                }

                val effectiveProfile = choices.profile ?: getCurrProfile(embuild)
                val details = listOfNotNull(
                    application?.let { "application ${it.name}" },
                    effectiveProfile?.let { "profile $it" },
                )
                val suffix = if (details.isEmpty()) "" else " (${details.joinToString(", ")})"

                if (!silent) info("Running root target '$target'$suffix...")
                fun run() = runMake(embuild.root, arguments)
                ::run
            }

        val exitCode = if (silent) terminal.loading("Running...") { call() } else call()
        report(exitCode, "Root target '$target'")
    }

    private fun promptRootTarget(embuild: Embuild, available: List<String>, choices: RootChoices): Boolean {
        val requested = requestedTarget
        if (requested != null) {
            if (requested !in available) {
                error("Root target `$requested` was not found. Available targets: ${available.joinToString(", ")}.")
            }
            choices.target = requested
            return false
        }

        // Projects with applications are mostly used to deploy them, so start there.
        val preferred = choices.target ?: "deploy".takeIf { embuild.applications.isNotEmpty() }
        val initial = available.indexOf(preferred).coerceAtLeast(0)
        choices.target = terminal.choose("Select a root target", available, initial)
        return available.size > 1
    }

    /** Selects a profile, or keeps the profile already selected in the project. */
    private fun promptProfile(embuild: Embuild, choices: RootChoices): Boolean {
        choices.profile = null
        if (profileName != null) return false // already applied

        val profiles = embuild.selectableProfiles()
        if (profiles.isEmpty()) return false
        if (profiles.size == 1) {
            if (embuild.selectedProfile == null) {
                choices.profile = profiles.single()
            }
            return false
        }

        val currentProfile = embuild.selectedProfile
        val options = buildList {
            add(
                ProfileChoice(
                    name = null,
                    label = currentProfile?.let { "Keep current profile ($it)" }
                        ?: "Continue without a profile",
                )
            )
            profiles.filter { it != currentProfile }.forEach { profile ->
                add(ProfileChoice(name = profile, label = profile))
            }
        }

        val selected = terminal.choose(
            "Select a build profile",
            options,
            0,
        ) { it.label }
        choices.profile = selected.name
        return true
    }

    /**
     * Asks for the application when the target may need one and nothing has chosen it yet:
     * not `--app`, not `-D APP=...`, and not the selected profile.
     */
    private fun promptApplication(
        embuild: Embuild,
        graph: RootGraph,
        choices: RootChoices,
        applicationPinned: Boolean,
    ): Boolean {
        val previous = choices.application
        choices.application = null

        val target = choices.target ?: return false
        val effectiveProfile = choices.profile ?: getCurrProfile(embuild)
        val profileProvidesApplication = effectiveProfile
            ?.let { embuild.profileDefinesApp(it) } == true
        if (applicationPinned || profileProvidesApplication || !graph.mayUseApplication(target)) return false

        val applications = embuild.applications
        if (applications.isEmpty()) return false // nothing to choose; the Makefile decides

        val initial = applications.indexOfFirst { it.path == previous?.path }.coerceAtLeast(0)
        choices.application = terminal.choose("Select an application for '$target'", applications, initial) { it.name }
        return applications.size > 1
    }

    private fun findApplication(embuild: Embuild, name: String): Application =
        embuild.applications.find { it.name == name }
            ?: error(
                if (embuild.applications.isEmpty()) {
                    "Application `$name` not found: this project does not define any applications."
                } else {
                    "Application `$name` not found. Available applications: ${embuild.applications.joinToString(", ") { it.name }}."
                }
            )

    private fun Embuild.profileDefinesApp(name: String): Boolean =
        profiles[name]?.asMap()?.get("APP") != null

    /** All project profiles are available, including debug variants. */
    private fun Embuild.selectableProfiles(): List<String> =
        profiles.keys.sorted()

    private fun Embuild.rootGraph(): RootGraph =
        RootGraph(
            targets().mapValues { (_, target) ->
                RootTargetInfo(
                    dependencies = target.dependencies.orEmpty().toList(),
                    commands = target.commands.orEmpty().toList(),
                )
            }
        )

    /** Variables the target's commands refer to, as `NAME=value` arguments for `make`. */
    private fun Embuild.rootDefinitions(graph: RootGraph, target: String, applicationPath: String?): List<String> {
        val effectiveVariables = if (applicationPath == null) {
            projectVariables
        } else {
            projectVariables + Variables(initial = mapOf("APP" to listOf(applicationPath)))
        }
        val references = graph.referencedVariables(target).toMutableSet()
        if (effectiveVariables.resolve("APP") != null) references += "APP"

        return effectiveVariables
            .filter { (name, _) -> name in references }
            .map { (name, _) ->
                "$name=${effectiveVariables.resolve(name)?.joinToString(" ").orEmpty()}"
            }
            .toList()
    }

    /**
     * Every variable a module Makefile may rely on, as `NAME=value` arguments for `make`.
     * Sources are merged by name so each variable appears once: project variables, then the
     * selected profile, then `-D` overrides.
     */
    private fun Embuild.moduleDefinitions(): List<String> {
        val values = linkedMapOf<String, String>()
        projectVariables.map { (name, _) -> name }.toList().forEach { name ->
            values[name] = projectVariables.resolve(name)?.joinToString(" ").orEmpty()
        }
        selectedProfileVariables.forEach { (name, value) -> values[name] = "$value" }
        parsedDefinitions.forEach { (name, value) -> values[name] = value }
        return values.map { (name, value) -> "$name=$value" }
    }

    // ---------------------------------------------------------------------------------------
    // Module flow
    // ---------------------------------------------------------------------------------------

    private fun runModuleFlow(embuild: Embuild) {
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

        val knownModules = modules.map { it.name }.toSet()
        val targetCache = mutableMapOf<String, List<String>>()
        val choices = ModuleChoices()

        val completed = runWizard(
            listOf(
                { promptModule(modules, choices) },
                { promptModuleTarget(embuild, knownModules, targetCache, choices) },
            )
        )
        if (!completed) {
            info("Cancelled.")
            return
        }


        val module = checkNotNull(choices.module)

        val target = choices.target
        val call: (() -> Int) = terminal.loading("Setting up...") {
            // Every question is answered: only now touch the project.
            if (target == null) {
                EmptyState.show(
                    terminal,
                    "No documented targets",
                    "Module `${module.name}` does not expose documented Make targets.",
                    "embuild regen",
                )
                return@loading null
            }

            if (!silent) info("Running target '$target' of module '${module.path}'...")
            fun run() = runMake(
                directory = embuild.root.resolve(module.path),
                arguments = embuild.moduleDefinitions() + target,
            )

            ::run
        } ?: return

        val exitCode = if (silent) terminal.loading("Running...") { call() } else call()
        report(exitCode, "Target '$target' of module '${module.path}'")
    }

    private fun promptModule(modules: List<BuildModule>, choices: ModuleChoices): Boolean {
        val named = moduleName
        if (named != null) {
            choices.module = modules.find { it.name == named }
                ?: error("Module `$named` not found. Available modules: ${modules.joinToString(", ") { it.name }}.")
            return false
        }

        val initial = modules.indexOfFirst { it.name == choices.module?.name }.coerceAtLeast(0)
        choices.module = terminal.choose("Select a module to run", modules, initial) { it.name }
        return modules.size > 1
    }

    private fun promptModuleTarget(
        embuild: Embuild,
        knownModules: Set<String>,
        cache: MutableMap<String, List<String>>,
        choices: ModuleChoices,
    ): Boolean {
        val module = choices.module ?: return false
        val previous = choices.target
        choices.target = null

        val names = cache.getOrPut(module.name) {
            terminal.loading("Reading the targets of module ${module.name}...") {
                module.getMetadata(knownModules, embuild.root).targets.map { it.name }
            }
        }

        val requested = requestedTarget
        if (requested != null) {
            if (requested !in names) {
                val hint = if (names.isEmpty()) "" else " Available targets: ${names.joinToString(", ")}."
                error("Target `$requested` not found in module `${module.name}`.$hint")
            }
            choices.target = requested
            return false
        }

        if (names.isEmpty()) return false // reported once the wizard is done

        val initial = names.indexOf(previous).coerceAtLeast(0)
        choices.target = terminal.choose("Select a target of ${module.name}", names, initial)
        return names.size > 1
    }

    // ---------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------

    /** Runs `make` with [arguments] in [directory] and returns its exit code. */
    private fun runMake(directory: Path, arguments: List<String>): Int {
        val command = listOf("make") + arguments
        feedback.debug("Running `${command.joinToString(" ")}` in $directory")
        return try {
            ProcessBuilder(command)
                .directory(directory.toFile())
                .let { if (silent) it.redirectOutput(ProcessBuilder.Redirect.DISCARD) else it.inheritIO() }
                .start()
                .waitFor()
        } catch (e: IOException) {
            error("Could not start `make`: ${e.message ?: "unknown error"}. Is it installed and on your PATH?")
        }
    }

    private fun report(exitCode: Int, what: String) {
        if (exitCode == 0) ok("$what completed successfully.") else error("$what failed with exit code $exitCode.")
    }
}

// -------------------------------------------------------------------------------------------
// Wizard
// -------------------------------------------------------------------------------------------

/**
 * Runs [steps] in order. A step returns `true` when it actually asked the user something.
 * When a step throws [GoBackException], the wizard returns to the last step that asked
 * something (skipping steps that were answered by flags or had nothing to choose from).
 *
 * Returns `false` when the user backed out of the very first question.
 */
private fun runWizard(steps: List<() -> Boolean>): Boolean {
    val asked = ArrayDeque<Int>()
    var index = 0
    while (index < steps.size) {
        try {
            if (steps[index]()) asked.addLast(index)
            index++
        } catch (_: GoBackException) {
            index = asked.removeLastOrNull() ?: return false
        }
    }
    return true
}

private class RootChoices(
    var target: String? = null,
    var profile: String? = null,
    var application: Application? = null,
)

private data class ProfileChoice(
    val name: String?,
    val label: String,
)

private class ModuleChoices(
    var module: BuildModule? = null,
    var target: String? = null,
)

// -------------------------------------------------------------------------------------------
// Root Makefile analysis
// -------------------------------------------------------------------------------------------

private class RootTargetInfo(
    val dependencies: List<String>,
    val commands: List<String>,
)

/** A snapshot of the root targets, built once and queried several times. */
private class RootGraph(private val targets: Map<String, RootTargetInfo>) {

    val names: Set<String> get() = targets.keys

    /** [target] plus every root target it depends on (module-qualified `a:b` dependencies are skipped). */
    private fun reachableFrom(target: String): Set<String> = buildSet {
        fun visit(name: String) {
            if (!add(name)) return
            targets[name]?.dependencies
                ?.filter { ":" !in it }
                ?.forEach(::visit)
        }
        visit(target)
    }

    private fun commandsOf(target: String): List<String> {
        val reachable = reachableFrom(target)
        return targets.filterKeys { it in reachable }.values.flatMap { it.commands }
    }

    fun usesApplication(target: String): Boolean =
        commandsOf(target).any { APPLICATION_REFERENCE.containsMatchIn(it) }

    /**
     * Whether [target] may need an application. Built-in targets (`deploy`, `build`, ...) are
     * generated rules that are not part of the analysed targets, so they cannot be inspected
     * and are assumed to need one. Only a known custom target that never mentions `APP` is
     * treated as not needing it.
     */
    fun mayUseApplication(target: String): Boolean =
        target !in targets || usesApplication(target)

    fun referencedVariables(target: String): Set<String> =
        commandsOf(target)
            .flatMap { command -> VARIABLE_REFERENCE.findAll(command).map { it.groupValues[1] }.toList() }
            .toSet()
}

/** Matches `$(NAME)` and `${NAME}`. */
private val VARIABLE_REFERENCE = Regex("""\$[({]([A-Za-z_][A-Za-z0-9_]*)[)}]""")

/** Matches `$(APP)` and `${APP}`. */
private val APPLICATION_REFERENCE = Regex("""\$[({]APP[)}]""")