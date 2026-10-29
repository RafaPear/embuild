package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import io.github.rafap.embuild.Project
import io.github.rafap.embuild.cli.ui.Loading.Companion.loading
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.choose
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.chooseLabeled
import io.github.rafap.embuild.cli.ui.SelectorPane.Companion.selectMany
import io.github.rafap.embuild.cli.ui.page.UiPage
import io.github.rafap.embuild.cli.ui.page.buildPage
import io.github.rafap.embuild.cli.ui.textinput.TextPrompt.Companion.ask
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.StaticLibrary
import java.io.File
import java.io.IOException

class Module : FCliktCommand() {

    override fun help(context: Context): String =
        "Add, remove or edit a module of the current **Embuild** project."

    val multiple: Boolean by option(
        "-m", "--multiple",
        help = "Allow multiple modules to be added at once.",
    ).flag()

    override fun run() {
        requireProjectExists()
        do {
            val project = loadProject()

            val action = terminal.chooseLabeled(
                title = "What do you want to do?",
                options = listOf(
                    "Add a module" to { add(project) },
                    "Remove a module" to { remove(project) },
                    "Edit a module" to { edit(project) },
                ),
            )
            action()
        } while (multiple)
    }

    // ---------------------------------------------------------------- add

    private data class ModuleInfo(
        val name: String = "",
        val cc: String = "",
        val dependencies: List<String> = emptyList(),
    )

    fun add(project: Project) {
        val info = buildPage {
            namePage(project) then compilerPage() then dependenciesPage(project) then typePage(project)
        }.show<ModuleInfo>()

        if (info == null) {
            run() // Restart the process if the user cancelled
            return
        }

        ok("Module `${info.name}` added.")
    }

    private fun namePage(project: Project): UiPage<ModuleInfo> = UiPage { info ->
        val name = terminal.ask(
            "Module path (relative to the project root)",
            default = info.name.ifBlank { null },
        ) { value ->
            if (value.isBlank()) "Module name cannot be empty."
            else if (project.getModule(value) != null) "Module `$value` already exists."
            else null
        }
        info.copy(name = name)
    }

    private fun compilerPage(): UiPage<ModuleInfo> = UiPage { info ->
        val compilers = terminal.loading("Searching for available compilers...") { getAvailableCompilers() }

        val cc = if (compilers.isEmpty()) {
            warn("No compilers found in PATH.")
            terminal.ask("C compiler", default = "gcc")
        } else {
            terminal.choose("C compiler", compilers)
        }
        info.copy(cc = cc)
    }

    private fun dependenciesPage(project: Project): UiPage<ModuleInfo> = UiPage { info ->
        // Only libraries can be dependencies. An empty project simply has none.
        val candidates = project.getStaticLibraries().map { it.name }.filter { it != info.name }
        val deps = if (candidates.isEmpty()) {
            emptyList()
        } else {
            terminal.selectMany(
                title = "Dependencies of `${info.name}` (optional)",
                options = candidates,
            )
        }
        info.copy(dependencies = deps)
    }

    private fun typePage(project: Project): UiPage<ModuleInfo> = UiPage { info ->
        val (moduleName, cc, deps) = info

        val module = terminal.chooseLabeled(
            title = "Module type",
            options = listOf(
                "Static library" to { StaticLibrary(moduleName, cc, dependencies = deps) },
                "Application" to { Application(moduleName, cc, dependencies = deps) },
            ),
        )

        save(project, "Could not add module `$moduleName`.") {
            project.addModule(module())
        }

        info
    }

    private fun getAvailableCompilers(): List<String> {
        val compilerName = Regex("""^(gcc|clang|[\w.+-]+-gcc)(-\d+)?$""")
        return (System.getenv("PATH") ?: "")
            .split(File.pathSeparator)
            .asSequence()
            .map(::File)
            .filter { it.isDirectory }
            .flatMap { it.listFiles()?.asSequence() ?: emptySequence() }
            .filter { it.isFile && it.canExecute() && compilerName.matches(it.name) }
            .map { it.name }
            .distinct()
            .sorted()
            .toList()
    }

    // ------------------------------------------------------------- remove

    fun remove(project: Project) {
        val moduleName = terminal.choose(
            title = "Remove which module?",
            options = requireModuleNames(project),
        )

        save(project, "Could not remove module `$moduleName`.") {
            project.removeModule(moduleName)
        }

        ok("Module `$moduleName` removed. Its files were not deleted.")
    }

    // --------------------------------------------------------------- edit


    private data class EditInfo(
        val name: String = "",
        val cc: String = "",
        val cflags: List<String> = emptyList(),
        val dependencies: List<String> = emptyList(),
        val changed: Boolean = false,
    )

    private fun edit(project: Project) {
        val edited = buildPage {
            selectEditModulePage(project) then editPage(project)
        }.show(EditInfo()) ?: return

        if (!edited.changed) {
            info("Nothing changed.")
            return
        }

        val module = project.getModule(edited.name)
            ?: this@Module.error("Module `${edited.name}` does not exist in this project.")

        val updated = when (module) {
            is StaticLibrary -> module.copy(
                cc = edited.cc,
                cflags = edited.cflags,
                dependencies = edited.dependencies,
            )

            is Application -> module.copy(
                cc = edited.cc,
                cflags = edited.cflags,
                dependencies = edited.dependencies,
            )
        }

        save(project, "Could not edit module `${edited.name}`.") {
            project.replaceModule(updated)
            project.verifyDependencies()
        }

        ok("Module `${edited.name}` updated. Run `embuild generate` to refresh its Makefile.")
    }

    private fun selectEditModulePage(project: Project): UiPage<EditInfo> =
        UiPage {
            val moduleName = terminal.choose(
                title = "Edit which module?",
                options = requireModuleNames(project),
            )

            val module = project.getModule(moduleName)
                ?: this@Module.error("Module `$moduleName` does not exist in this project.")

            EditInfo(
                name = module.name,
                cc = module.cc,
                cflags = module.cflags,
                dependencies = module.dependencies,
            )
        }

    private fun editPage(project: Project): UiPage<EditInfo> =
        UiPage { initial ->
            var state = initial

            val compilerPage = editCompilerPage()
            val flagsPage = editFlagsPage()
            val dependenciesPage = editDependenciesPage(project)

            while (true) {
                try {
                    val actions: List<Pair<String, () -> Boolean>> = listOf(
                        "Compiler (${state.cc})" to {
                            state = checkNotNull(compilerPage.element(state))
                            true
                        },
                        "Compiler flags (${state.cflags.size})" to {
                            state = checkNotNull(flagsPage.element(state))
                            true
                        },
                        "Dependencies (${state.dependencies.size})" to {
                            state = checkNotNull(dependenciesPage.element(state))
                            true
                        },
                        "Save and exit" to { false },
                    )

                    val continueEditing = terminal.chooseLabeled(
                        title = "Editing `${state.name}`",
                        options = actions,
                    )()

                    if (!continueEditing) break
                } catch (_: CancelledException) {
                    // Return to the edit menu.
                }
            }

            state
        }

    private fun editCompilerPage(): UiPage<EditInfo> =
        UiPage { state ->
            val cc = terminal.ask(
                message = "C compiler",
                default = state.cc,
            )

            state.copy(
                cc = cc,
                changed = true,
            )
        }

    private fun editFlagsPage(): UiPage<EditInfo> =
        UiPage { state ->
            val cflags = terminal.ask(
                message = "Compiler flags (space separated)",
                default = state.cflags.joinToString(" ").ifBlank { null },
                allowEmpty = true,
            ).split(' ').filter { it.isNotBlank() }

            state.copy(
                cflags = cflags,
                changed = true,
            )
        }

    private fun editDependenciesPage(project: Project): UiPage<EditInfo> =
        UiPage { state ->
            val candidates = project.getStaticLibraries()
                .filter { it.name != state.name }

            if (candidates.isEmpty()) {
                warn("There are no other libraries to depend on.")
                state
            } else {
                val dependencies = terminal.selectMany(
                    title = "Dependencies of `${state.name}`",
                    options = candidates,
                    preselected = candidates.indices
                        .filter { candidates[it].name in state.dependencies }
                        .toSet(),
                ) { it.name }.map { it.name }

                state.copy(
                    dependencies = dependencies,
                    changed = true,
                )
            }
        }

    private fun requireModuleNames(project: Project): List<String> =
        project.getModules().map { it.name }
            .ifEmpty { error("This project has no modules.") }

    /** Applies [change] and stores the project, turning known failures into a clean error. */
    private fun save(project: Project, fallback: String, change: () -> Unit) {
        try {
            change()
            project.store()
        } catch (e: IllegalArgumentException) {
            error(e.message ?: fallback)
        } catch (e: IllegalStateException) {
            error(e.message ?: fallback)
        } catch (e: IOException) {
            error("Failed to save the project: ${e.message}")
        }
    }
}