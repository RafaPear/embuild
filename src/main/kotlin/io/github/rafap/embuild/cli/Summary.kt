package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.mordant.rendering.TextColors.*
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.rendering.TextStyles.dim
import com.github.ajalt.mordant.rendering.Widget
import com.github.ajalt.mordant.table.grid
import com.github.ajalt.mordant.widgets.Text
import io.github.rafap.embuild.cli.ui.EmptyState
import io.github.rafap.embuild.cli.ui.Loading.Companion.loading
import io.github.rafap.embuild.cli.ui.PagedPane.Companion.showPages
import io.github.rafap.embuild.core.Embuild
import io.github.rafap.embuild.core.JsonOutput
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.BuildModule
import io.github.rafap.embuild.module.CustomTarget
import io.github.rafap.embuild.module.TargetRules

class Summary : FCliktCommand() {

    override fun help(context: Context): String = """
    Display a detailed overview of the current **Embuild** project.

    Explore project configuration, modules, dependencies, compiler flags, build profiles, variables, targets, and generated files. You can also inspect an individual module or export the project summary as JSON.

    > **Examples:**
    
      - `embuild summary`: Display the complete project overview.
      - `embuild summary --module drivers`: Display detailed information about the drivers module.
      - `embuild summary --json`: Export the project summary in JSON format.
      - `embuild summary -D CC=clang`: Display the project summary with a temporary compiler override.
    """.trimIndent()

    private val module by option(
        "--module", "-m",
        help = "Show summary for a specific module."
    )
    private val json by option("-j", "--json", help = "Print machine-readable JSON.").flag()
    private val definitions by option(
        "-D", "--define",
        help = "Temporarily override a project variable (NAME=value).",
    ).multiple()

    override fun run() {
        val embuild = loadEmbuildAnimated()
        Regen().regenMakefiles(embuild, true)

        definitions.forEach { definition ->
            val parts = definition.split('=', limit = 2)
            require(parts.size == 2 && parts[0].isNotBlank()) {
                "Definitions must use NAME=value syntax."
            }
            embuild.setVariable(parts[0], parts[1])
        }
        if (json) {
            terminal.println(JsonOutput.encode(embuild.summary()))
            return
        }
        val moduleName = module?.takeIf { it.isNotBlank() }

        if (moduleName != null) {
            if (embuild.module(moduleName) == null) {
                error("Module `$moduleName` not found in this project.")
            }

            runModuleSummary(embuild, moduleName)
        } else {
            runGenericSummary(embuild)
        }
    }

    // ---------------------------------------------------------------- project

    fun runGenericSummary(embuild: Embuild) {
        val modules = embuild.modules
        if (modules.isEmpty()) {
            EmptyState.show(
                terminal,
                "Project is empty",
                "Project `${embuild.name}` has no modules yet.",
                "embuild module",
            )
            return
        }

        val known = modules.map { it.name }.toSet()

        // A broken Makefile must not break the whole summary.
        val targetCounts: Map<String, Int?> = terminal.loading("Reading modules...") {
            modules.associate { module ->
                module.name to runCatching {
                    module.getMetadata(known, embuild.root).targets.size
                }.getOrNull()
            }
        }
        val dependents = dependentsOf(modules)

        terminal.showPages("Project: ${embuild.name}") {
            page("Overview") { overviewWidget(embuild, targetCounts) }
            page("Modules") { modulesWidget(modules, targetCounts, dependents) }
            page("Dependencies") { dependencyTree(modules) }
            page("Flags") { flagsWidget(modules) }
            page("Profiles") { profilesWidget(embuild) }
            page("Variables") { variablesWidget(embuild) }
            page("Targets") { targetsWidget(embuild) }
            page("Files") { filesWidget(embuild) }
        }
    }

    private fun overviewWidget(embuild: Embuild, targetCounts: Map<String, Int?>): Widget {
        val modules = embuild.modules
        val applications = embuild.applications
        val libraries = embuild.staticLibraries
        val invalid = targetCounts.values.count { it == null }

        return details(
            "Project" to cyan(bold(embuild.name)),
            "Root" to embuild.root.toString(),
            "Modules" to modules.size.toString(),
            "Applications" to listOrDash(applications.map { it.name }),
            "Static libraries" to listOrDash(libraries.map { it.name }),
            "Compiler" to embuild.configuredCompiler,
            "Active profile" to embuild.selectedProfile,
            "Profiles" to embuild.profiles.size.toString(),
            "Project variables" to embuild.projectVariables.toMap().size.toString(),
            "Project targets" to embuild.targets().size.toString(),
            "Generated files" to embuild.generatedFiles.size.toString(),
            "Doxygen" to if (embuild.doxygen != null) green("enabled") else dim("disabled"),
            "compile_commands" to if (embuild.compileCommands != null) green("enabled") else dim("disabled"),
            "Health" to if (invalid == 0) green("all Makefiles readable")
            else yellow("$invalid module(s) with an unreadable Makefile"),
        )
    }

    private fun modulesWidget(
        modules: List<BuildModule>,
        targetCounts: Map<String, Int?>,
        dependents: Map<String, List<String>>,
    ): Widget = table(
        listOf("Module", "Type", "Path", "Compiler", "Depends on", "Used by", "Targets"),
        modules.map { module ->
            listOf(
                cyan(module.name),
                if (module is Application) "app" else "lib",
                module.path,
                module.cc,
                listOrDash(module.dependencies.toList()),
                listOrDash(dependents[module.name].orEmpty()),
                targetCounts[module.name]?.toString() ?: yellow("invalid"),
            )
        },
    )

    private fun flagsWidget(modules: List<BuildModule>): Widget = table(
        listOf("Module", "CFlags", "LDFlags"),
        modules.map { module ->
            listOf(
                cyan(module.name),
                listOrDash(module.cflags.toList(), " "),
                if (module is Application) listOrDash(module.ldflags.toList(), " ") else dim("n/a"),
            )
        },
    )

    private fun profilesWidget(embuild: Embuild): Widget = table(
        listOf("", "Profile", "Variables"),
        embuild.profiles.map { (name, profile) ->
            val active = name == embuild.selectedProfile
            listOf(
                if (active) green("●") else dim("○"),
                if (active) cyan(bold(name)) else name,
                listOrDash(profile.asMap().entries.map { "${it.key}=${it.value}" }, "  "),
            )
        },
        empty = "No build profiles are configured. Add one with `embuild profile <name>`.",
    )

    private fun variablesWidget(embuild: Embuild): Widget {
        val project = embuild.projectVariables.toMap().map { (name, values) ->
            listOf(cyan(name), values.joinToString(" ").ifEmpty { dim("-") }, "project")
        }
        val profile = embuild.selectedProfileVariables.map { (name, value) ->
            listOf(cyan(name), value, "profile ${embuild.selectedProfile.orEmpty()}")
        }
        return table(listOf("Name", "Value", "Source"), project + profile, empty = "No variables are defined.")
    }

    private fun targetsWidget(embuild: Embuild): Widget {
        val custom = embuild.targets().map { (name, target) ->
            listOf(
                cyan(name),
                target.description?.let(::oneLine) ?: dim("-"),
                listOrDash(target.dependencies.orEmpty().toList()),
                "custom",
            )
        }
        val customNames = embuild.targets().keys
        val builtIn = TargetRules.nonOverridableNames
            .filter { it !in customNames }
            .sorted()
            .map { listOf(name(it), dim("-"), dim("-"), dim("built-in")) }

        return table(listOf("Target", "Description", "Depends on", "Kind"), custom + builtIn)
    }

    private fun name(value: String) = cyan(value)

    private fun filesWidget(embuild: Embuild): Widget {
        val project = embuild.generatedFiles.map { listOf(it.path, "project") }
        val modules = embuild.modules.flatMap { module ->
            module.generatedFiles.orEmpty().map { listOf(it.path, cyan(module.name)) }
        }
        return table(listOf("File", "Owner"), project + modules, empty = "No generated files.")
    }

    /** Draws the dependency graph as a tree, starting from modules nobody depends on. */
    private fun dependencyTree(modules: List<BuildModule>): Widget {
        val deps = modules.associate { it.name to it.dependencies.toList() }
        val used = deps.values.flatten().toSet()
        val roots = deps.keys.filter { it !in used }.ifEmpty { deps.keys.toList() }
        val lines = mutableListOf<String>()

        fun walk(name: String, prefix: String, isLast: Boolean, isRoot: Boolean, path: Set<String>) {
            val branch = when {
                isRoot -> ""
                isLast -> "└─ "
                else -> "├─ "
            }
            val label = when {
                name in path -> yellow("$name (cycle)")
                name !in deps -> red("$name (missing)")
                isRoot -> cyan(bold(name))
                else -> name
            }
            lines += prefix + branch + label
            if (name in path || name !in deps) return

            val children = deps.getValue(name)
            val childPrefix = prefix + when {
                isRoot -> ""
                isLast -> "   "
                else -> "│  "
            }
            children.forEachIndexed { index, child ->
                walk(child, childPrefix, index == children.lastIndex, false, path + name)
            }
        }

        roots.forEach { walk(it, "", isLast = true, isRoot = true, path = emptySet()) }
        return Text(lines.joinToString("\n").ifEmpty { dim("No dependencies.") })
    }

    // ----------------------------------------------------------------- module

    fun runModuleSummary(embuild: Embuild, moduleName: String) {
        val module = embuild.module(moduleName)
            .errorIfNull("Module `$moduleName` not found in project `${embuild.name}`.")

        val known = embuild.modules.map { it.name }.toSet()
        val metadata = terminal.loading("Reading module...") {
            runCatching { module.getMetadata(known, embuild.root) }
        }
        val dependents = dependentsOf(embuild.modules)[module.name].orEmpty()

        terminal.showPages("Project: ${embuild.name} · Module: ${module.name}") {
            page("General") {
                details(
                    "Name" to cyan(bold(module.name)),
                    "Type" to if (module is Application) "application" else "library",
                    "Path" to module.path,
                    "Compiler" to module.cc,
                    "Depends on" to listOrDash(module.dependencies.toList()),
                    "Used by" to listOrDash(dependents),
                    "Generated files" to module.generatedFiles.orEmpty().size.toString(),
                    "Variables" to module.vars.size.toString(),
                )
            }
            page("Flags") {
                details(
                    "CFlags" to listOrDash(module.cflags.toList(), "\n"),
                    *(if (module is Application) {
                        arrayOf("LDFlags" to listOrDash(module.ldflags.toList(), "\n"))
                    } else {
                        emptyArray()
                    }),
                )
            }
            page("Variables") {
                val variables = module.vars
                table(
                    listOf("Name", "Value"),
                    variables.map { (key, _) ->
                        listOf(cyan(key), variables.resolveJoined(key) ?: dim("-"))
                    },
                    empty = "This module defines no variables.",
                )
            }
            page("Targets") {
                metadata.fold(
                    onSuccess = { m ->
                        val targets = m.targets.associate {
                            it.name to CustomTarget(description = it.description, usage = it.usage)
                        } + module.customTargets.orEmpty()

                        table(
                            listOf("Target", "Description", "Usage", "Phony"),
                            targets.map { (name, it) ->
                                listOf(
                                    cyan(name),
                                    it.description?.let(::oneLine) ?: dim("-"),
                                    it.usage?.let { u -> dim(oneLine(u)) } ?: dim("-"),
                                    if (it.phony ?: true) green("yes") else red("no"),
                                )
                            },
                            empty = "No documented targets.",
                        )
                    },
                    onFailure = { Text(yellow("Makefile could not be read: ${it.message}")) },
                )
            }
            page("Parameters") {
                metadata.fold(
                    onSuccess = { m ->
                        table(
                            listOf("Parameter", "Default", "Description"),
                            m.variables.map {
                                listOf(
                                    cyan(it.name),
                                    it.defaultValue,
                                    it.description?.let(::oneLine) ?: dim("-"),
                                )
                            },
                            empty = "No documented parameters.",
                        )
                    },
                    onFailure = { Text(yellow("Makefile could not be read: ${it.message}")) },
                )
            }
            page("Files") {
                table(
                    listOf("File"),
                    module.generatedFiles.orEmpty().map { listOf(it.path) },
                    empty = "No generated files.",
                )
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun dependentsOf(modules: List<BuildModule>): Map<String, List<String>> =
        modules.associate { module ->
            module.name to modules.filter { module.name in it.dependencies }.map { it.name }
        }

    private fun listOrDash(items: List<String>, separator: String = ", "): String =
        items.joinToString(separator).ifEmpty { dim("-") }

    private fun oneLine(text: String): String =
        text.lines().joinToString(" ") { it.trim() }.trim()

    /** Label / value rows. A null value is shown as a dim dash. */
    private fun details(vararg rows: Pair<String, Any?>): Widget = grid {
        padding { right = 2 }
        rows.forEach { (label, value) ->
            row {
                cell(bold(label))
                cell(value ?: dim("-"))
            }
        }
    }

    /** A table with a bold header row, or a dim [empty] message when there are no rows. */
    private fun table(
        headers: List<String>,
        rows: List<List<Any?>>,
        empty: String = "Nothing to show.",
    ): Widget {
        if (rows.isEmpty()) return Text(dim(empty))
        return grid {
            padding { right = 2 }
            row { headers.forEach { cell(bold(it)) } }
            rows.forEach { values ->
                row { values.forEach { cell(it) } }
            }
        }
    }
}