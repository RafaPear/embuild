package io.github.rafap.embuild.module.generator

import io.github.rafap.embuild.core.Project
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.BuildModule
import io.github.rafap.embuild.module.StaticLibrary
import io.github.rafap.embuild.utils.getRelativePath

class ApplicationMakefileGen(
    module: Application,
    private val project: Project,
) : MakefileGen<Application>(module) {

    /** Direct dependencies: the ones this Makefile invokes `$(MAKE) -C` on. */
    private val dependencies: List<StaticLibrary> by lazy {
        module.dependencies.map { dependency ->
            project.getStaticLibrary(dependency)
                ?: dependencyNotFoundError(dependency)
        }
    }

    /** Direct + transitive dependencies: needed for includes and linking. */
    private val allDependencies: List<StaticLibrary> by lazy {
        getAllDependencies(module).distinctBy { it.path }
    }
    private val outputName: String
        get() = module.vars.resolve("OUTPUT")?.singleOrNull()?.ifBlank { null } ?: module.name

    private fun variableName(dependency: StaticLibrary): String =
        dependency.path
            .uppercase()
            .replace(Regex("[^A-Z0-9_]"), "_")

    override fun StringBuilder.buildMakefile() {
        genCompiler()
        genPaths()
        genDependencies()
        genFlags()
        genSources()
        genTargets()
    }

    private fun StringBuilder.genCompiler() {
        addVariable("CC", module.cc)
        addSeparator()

        addVariable("CFLAGS", module.cflags)
        addVariable("LDFLAGS", module.ldflags)
        addSeparator()
    }

    // Must come before the flags, because they expand these variables.
    private fun StringBuilder.genPaths() {
        val build = addVariable("BUILD_DIR", "build")
        addVariable("SRC_DIR", "src")
        addVariable("INC_DIR", "inc")
        addSeparator()

        addVariable("TARGET", "${build.ref()}/$outputName")
        addSeparator()
    }

    private fun StringBuilder.genDependencies() {
        allDependencies.forEachIndexed { index, dependency ->
            if (index > 0) addSeparator()

            val name = variableName(dependency)
            val relativePath = getRelativePath(module.path, dependency.path)
            val buildDir =
                $$"$($${name}_DIR)/" + dependency.getModulePaths().getRelativeBuildDir()

            addVariable("${name}_DIR", relativePath)
            addVariable("${name}_BUILD_DIR", buildDir)
            // Parse-time wildcard: only used for prerequisites (relink on change).
            addVariable(
                "${name}_OBJECTS",
                $$"$(wildcard $($${name}_BUILD_DIR)/*.o)",
            )
        }

        if (allDependencies.isNotEmpty()) addSeparator()

        // Prerequisites: objects that already exist when make starts.
        addVariable(
            "DEPENDENCY_OBJECTS",
            allDependencies.joinToString(" ") { $$"$($${variableName(it)}_OBJECTS)" },
        )
        // Link inputs: shell globs, expanded when the recipe runs, i.e. after
        // the dependencies were built (a parse-time wildcard would be empty
        // on a clean build).
        addVariable(
            "DEPENDENCY_OBJECT_GLOBS",
            allDependencies.joinToString(" ") { $$"$($${variableName(it)}_BUILD_DIR)/*.o" },
        )
        addSeparator()
    }

    private fun getAllDependencies(module: BuildModule, path: List<String> = emptyList()): List<StaticLibrary> {
        return buildList {
            module.dependencies.forEach { dependency ->
                val depModule = project.getStaticLibrary(dependency)
                    ?: dependencyNotFoundError(dependency)
                if (depModule.name in path) {
                    error("Circular dependency: ${(path + depModule.name).joinToString(" -> ")}.")
                }

                add(depModule)
                addAll(getAllDependencies(depModule, path + depModule.name))
            }
        }
    }

    private fun StringBuilder.genFlags() {
        val includes = listOf("-I$(INC_DIR)") +
                allDependencies.map { dependency ->
                    val name = variableName(dependency)
                    val includePath = dependency.getModulePaths().getRelativeIncDir()

                    $$"-I$($${name}_DIR)/$$includePath"
                }

        addVariable("CPPFLAGS", includes, newLineAfter = 1)

    }

    private fun StringBuilder.genSources() {
        addVariable("SOURCES", "$(wildcard $(SRC_DIR)/*.c)")
        addVariable(
            "OBJECTS",
            "$(patsubst $(SRC_DIR)/%.c,$(BUILD_DIR)/%.o,$(SOURCES))",
        )
        addVariable("DEPS", "$(OBJECTS:.o=.d)")
        addSeparator()

        val phonyTargets = (
                listOf("all", "build", "clean") +
                        dependencies.map { it.path } +
                        module.customTargets.keys
                ).joinToString(" ")

        appendLine(".DEFAULT_GOAL := all")
        appendLine(".PHONY: $phonyTargets")
        addSeparator()
    }

    private fun StringBuilder.genTargets() {
        addTarget(
            "all",
            dependencies = listOf("$(TARGET)"),
        )

        addTarget(
            "build",
            description = "Build the application.",
            usage = "make build",
            dependencies = listOf("$(TARGET)"),
        )

        // Build dependencies before compiling and linking the application.
        dependencies.forEach { dependency ->
            val name = variableName(dependency)

            addTarget(
                dependency.path,
                description = "Build dependency module '${dependency.path}'.",
                usage = "make ${dependency.path}",
                commands = listOf(
                    $$"$(MAKE) -C $($${name}_DIR)",
                ),
            )
        }

        val orderOnly = if (dependencies.isEmpty()) {
            emptyList()
        } else {
            listOf("|") + dependencies.map { it.path }
        }

        if (dependencies.isNotEmpty()) {
            addTarget("$(OBJECTS)", orderOnly)
        }

        addTarget(
            "$(BUILD_DIR)/%.o",
            listOf("$(SRC_DIR)/%.c"),
            listOf(
                "mkdir -p $(@D)",
                "$(CC) $(CPPFLAGS) $(CFLAGS) -MMD -MP -c $< -o $@",
            ),
        )

        addTarget(
            "$(TARGET)",
            listOf(
                "$(OBJECTS)",
                "$(DEPENDENCY_OBJECTS)",
            ) + orderOnly,
            listOf(
                "mkdir -p $(@D)",
                "$(CC) $(LDFLAGS) $(OBJECTS) " +
                        "$(DEPENDENCY_OBJECT_GLOBS) -o $@",
            ),
        )

        appendLine("-include $(DEPS)")
        addSeparator()

        addTarget(
            "clean",
            description = "Remove generated build artifacts.",
            usage = "make clean",
            commands = listOf("rm -rf $(BUILD_DIR)"),
        )
    }

    private fun dependencyNotFoundError(dependency: String): Nothing {
        error(
            "Dependency module '$dependency' not found " +
                    "in project '${project.name}' " +
                    "for module '${module.path}'.",
        )
    }
}