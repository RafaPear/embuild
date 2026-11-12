package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import io.github.rafap.embuild.cli.ui.Loading.Companion.loading
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.askYesNo
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.choose
import io.github.rafap.embuild.cli.ui.OptionPane.Companion.chooseLabeled
import io.github.rafap.embuild.cli.ui.SelectorPane.Companion.selectMany
import io.github.rafap.embuild.cli.ui.page.UiPage
import io.github.rafap.embuild.cli.ui.page.buildPage
import io.github.rafap.embuild.cli.ui.textinput.TextPrompt.Companion.ask
import io.github.rafap.embuild.core.Embuild
import io.github.rafap.embuild.core.Project
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.BuildModule
import io.github.rafap.embuild.module.StaticLibrary
import io.github.rafap.embuild.module.metadata.variables.Variables
import java.io.File
import java.io.IOException

class Module : FCliktCommand() {

    override fun help(context: Context): String = """
    Manage build modules in the current **Embuild** project.

    Add new modules, register existing directories, duplicate, edit, or remove modules. Configure applications and static libraries with compiler settings and dependencies.

    > **Examples:**
    
      - `embuild module`: Open the interactive module manager.
      - `embuild module --add drivers`: Add a static library module.
      - `embuild module --add labs/lab1 --type application`: Add an application module.
      - `embuild module --add app --dependencies "drivers utils"`: Add a module with library dependencies.
      - `embuild module --remove drivers`: Remove an existing module.
    """.trimIndent()

    val multiple: Boolean by option(
        "-m", "--multiple",
        help = "Allow multiple modules to be added at once.",
    ).flag()
    private val addPath by option("-a", "--add", help = "Add a module non-interactively using this path.")
    private val removeName by option("-r", "--remove", help = "Remove a module non-interactively.")
    private val moduleType by option("-t", "--type", help = "Module type for --add: library or application.")
        .choice("library", "application")
    private val compiler by option("-c", "--compiler", help = "Compiler for --add.")
    private val dependencies by option("-d", "--dependencies", help = "Space-separated library dependencies for --add.")

    override fun run() {
        if (addPath != null || removeName != null) {
            val embuild = loadEmbuildAnimated()
            when {
                addPath != null -> addNonInteractive(embuild)
                removeName != null -> {
                    embuild.removeModule(removeName!!)
                    embuild.regenerate()
                    ok("Module `${removeName}` removed.")
                }
            }
            return
        }
        do {
            val embuild = loadEmbuildAnimated()
            val project = embuild.project

            val action = terminal.chooseLabeled(
                title = "What do you want to do?",
                options = listOf(
                    "Add a module" to { add(project) },
                    "Add an existing directory as a module" to { addFromExisting(project) },
                    "Duplicate a module" to { duplicate(project) },
                    "Remove a module" to { remove(project) },
                    "Edit a module" to { edit(project) },
                ),
            )
            action()
        } while (multiple)
    }

    private fun addNonInteractive(embuild: Embuild) {
        val path = addPath!!.trim()
        require(path.isNotBlank()) { "Module path cannot be blank." }
        val cc = compiler ?: embuild.configuredCompiler ?: "cc"
        embuild.setVariable("CC", cc)
        val deps = dependencies.orEmpty().split(Regex("\\s+")).filter(String::isNotBlank)
        val module = when (moduleType ?: "library") {
            "application" -> Application(path, $$"${CC}", internalDependencies = deps)
            else -> StaticLibrary(path, $$"${CC}", internalDependencies = deps)
        }
        embuild.addModule(module)
        embuild.regenerate()
        ok("Module `${module.name}` added.")
    }


    // ---------------------------------------------------------- add

    private data class ModuleInfo(
        val name: String = "",
        val cc: String = "",
        val dependencies: List<String> = emptyList(),
    )

    fun addFromExisting(project: Project) {
        val info = buildPage {
            existingDirPage(project) then compilerPage(project) then dependenciesPage(project) then typePage(project)
        }.show<ModuleInfo>()

        if (info == null) {
            run() // Restart the process if the user cancelled
            return
        }

        Embuild(project).regenerate()

        ok("Module `${info.name}` added from the existing directory.")
    }

    /** Resolves a user-typed module path (it may contain project variables) to a directory on disk. */
    private fun resolveDir(project: Project, rawPath: String): File =
        File(project.vars.expand(rawPath.trim()))

    private fun moduleNameOf(path: String): String = path.trimEnd('/').substringAfterLast('/')

    private fun existingDirPage(project: Project): UiPage<ModuleInfo> = UiPage { info ->
        val path = terminal.ask(
            "Existing directory (relative to the project root)",
            default = info.name.ifBlank { null },
        ) { value ->
            val clean = value.trim().trimEnd('/')
            val dir = resolveDir(project, clean)
            when {
                clean.isBlank() -> "The path cannot be empty."
                !dir.exists() -> "`$clean` does not exist."
                !dir.isDirectory -> "`$clean` is not a directory."
                project.getModule(moduleNameOf(clean)) != null ->
                    "A module named `${moduleNameOf(clean)}` already exists."

                else -> null
            }
        }.trim().trimEnd('/')

        // Regenerating would overwrite an existing Makefile, so ask first.
        if (File(resolveDir(project, path), "Makefile").exists()) {
            val proceed =
                terminal.askYesNo("`$path` already has a Makefile. Embuild will overwrite it when generating. Continue?")
            if (!proceed) throw CancelledException()
        }

        info.copy(name = path)
    }

    /** Heuristic: a directory with `int main(` in some .c file is probably an application. */
    private fun looksLikeApplication(dir: File): Boolean {
        if (!dir.isDirectory) return false
        val mainRegex = Regex("""\bint\s+main\s*\(""")
        return dir.walkTopDown()
            .filter { it.isFile && it.extension == "c" }
            .any { runCatching { mainRegex.containsMatchIn(it.readText()) }.getOrDefault(false) }
    }

    fun add(project: Project) {
        val info = buildPage {
            namePage(project) then compilerPage(project) then dependenciesPage(project) then typePage(project)
        }.show<ModuleInfo>()

        if (info == null) {
            run() // Restart the process if the user cancelled
            return
        }

        Embuild(project).regenerate()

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

    private fun compilerPage(project: Project): UiPage<ModuleInfo> = UiPage { info ->
        val compilers = terminal.loading("Searching for available compilers...") { getAvailableCompilers() }

        val cc = if (compilers.isEmpty()) {
            warn("No compilers found in PATH.")
            terminal.ask("C compiler", default = "gcc")
        } else {
            terminal.choose(
                "C compiler",
                compilers.map { compiler ->
                    if (project.configuredCompiler() == compiler) "$compiler (project default)" else compiler
                },
            ).substringBefore(" (project default)")
        }
        project.setVariable("CC", cc)
        info.copy(cc = $$"${CC}")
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

        val library: Pair<String, () -> BuildModule> =
            "Static library" to { StaticLibrary(moduleName, cc, internalDependencies = deps) }
        val application: Pair<String, () -> BuildModule> =
            "Application" to { Application(moduleName, cc, internalDependencies = deps) }

        val isApp = looksLikeApplication(resolveDir(project, moduleName))

        val module = terminal.chooseLabeled(
            title = if (isApp) "Module type (found a `main`, looks like an application)" else "Module type",
            options = if (isApp) listOf(application, library) else listOf(library, application),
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

    // ------------------------------------------------------------- duplicate
    // ---------------------------------------------------------- duplicate

    fun duplicate(project: Project) {
        try {
            val sourceName = terminal.choose(
                title = "Duplicate which module?",
                options = requireModuleNames(project),
            )
            val source = project.getModule(sourceName)
                ?: error("Module `$sourceName` does not exist in this project.")

            val parent = source.path.trimEnd('/').substringBeforeLast('/', "")
            fun pathOf(name: String) = if (parent.isEmpty()) name else "$parent/$name"

            val newName = terminal.ask(
                "New module name",
                default = "${source.name}-copy",
            ) { value ->
                val v = value.trim()
                when {
                    v.isBlank() -> "The name cannot be empty."
                    '/' in v || '\\' in v -> "The name cannot contain slashes."
                    project.getModule(v) != null -> "A module named `$v` already exists."
                    File(pathOf(v)).exists() -> "`${pathOf(v)}` already exists on disk."
                    else -> null
                }
            }.trim()

            val copyFiles = terminal.choose(
                "Also copy the module's files? (Makefile and build dir are skipped)",
                listOf("Yes", "No"),
            ) == "Yes"

            val newPath = pathOf(newName)
            val duplicated: BuildModule = when (source) {
                is StaticLibrary -> source.copy(internalPath = newPath)
                is Application -> source.copy(internalPath = newPath)
            }
            // `userVariables` lives in the class body, so `copy()` does not carry it over.
            duplicated.userVariables = source.userVariables?.let { Variables("user variables") + it }

            save(project, "Could not duplicate module `${source.name}`.") {
                project.addModule(duplicated)
                project.fillModuleVariables() // the new module must inherit the project variables
            }

            if (copyFiles) {
                try {
                    copyModuleFiles(source, duplicated)
                } catch (e: IOException) {
                    error("Module added, but copying its files failed: ${e.message}")
                }
            }

            Embuild(project).regenerate()

            ok("Module `${source.name}` duplicated as `$newName`.")
        } catch (_: CancelledException) {
            // User cancelled: go back without changes.
        }
    }

    private fun copyModuleFiles(source: BuildModule, target: BuildModule) {
        val from = File(source.path)
        val to = File(target.path).also { it.mkdirs() }
        val buildDir = source.getModulePaths().getRelativeBuildDir().trim('/').substringBefore('/')

        from.listFiles()
            ?.filter { it.name != "Makefile" && it.name != buildDir }
            ?.forEach { it.copyRecursively(File(to, it.name), overwrite = false) }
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
        Embuild(project).regenerate()

        ok("Module `$moduleName` and its files were removed.")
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
                internalCc = edited.cc,
                internalCflags = edited.cflags,
                internalDependencies = edited.dependencies,
            )

            is Application -> module.copy(
                internalCc = edited.cc,
                internalCflags = edited.cflags,
                internalDependencies = edited.dependencies,
            )
        }
        updated.userVariables = module.userVariables?.let { Variables("user variables") + it }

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