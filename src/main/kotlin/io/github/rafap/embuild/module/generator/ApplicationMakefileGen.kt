package io.github.rafap.embuild.module.generator

import io.github.rafap.embuild.core.project.Project
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.StaticLibrary
import io.github.rafap.embuild.utils.getRelativePath

class ApplicationMakefileGen(
    module: Application,
    private val project: Project,
) : MakefileGen<Application>(module) {

    /** Direct and transitive dependencies, resolved from the project's library graph. */
    private val dependencies: List<StaticLibrary> by lazy {
        project.getTransitiveDependencies(module)
    }
    private val outputName: String
        get() = module.vars.resolve("OUTPUT")?.singleOrNull()?.ifBlank { null } ?: module.name
    private val linkerScripts: List<String>
        get() = module.ldflags.flatMap { LDFLAGS_LINKER_SCRIPT.findAll(it).map { match -> match.groupValues[1] } }

    private fun variableName(dependency: StaticLibrary): String =
        dependency.path
            .uppercase()
            .replace(Regex("[^A-Z0-9_]"), "_")

    override fun StringBuilder.buildMakefile() {
        genCompiler()
        genPaths()
        genPostBuildVariables()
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

    private fun StringBuilder.genPostBuildVariables() {
        val postBuild = module.vars.resolve("POST_BUILD").orEmpty()
        val generated = setOf("BUILD_DIR", "INC_DIR", "SRC_DIR", "TARGET")
        val references = postBuild
            .flatMap { POST_BUILD_VARIABLE.findAll(it).map { match -> match.groupValues[1] } }
            .map(String::uppercase)
            .distinct()
            .filter { it !in generated }

        references.forEach { name ->
            module.vars.resolve(name)?.let { addVariable(name, it) }
        }
        if (references.isNotEmpty()) addSeparator()
    }

    private fun StringBuilder.genDependencies() {
        dependencies.forEachIndexed { index, dependency ->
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

        if (dependencies.isNotEmpty()) addSeparator()

        // Prerequisites: objects that already exist when make starts.
        addVariable(
            "DEPENDENCY_OBJECTS",
            dependencies.joinToString(" ") { $$"$($${variableName(it)}_OBJECTS)" },
        )
        // Link inputs: shell globs, expanded when the recipe runs, i.e. after
        // the dependencies were built (a parse-time wildcard would be empty
        // on a clean build).
        addVariable(
            "DEPENDENCY_OBJECT_GLOBS",
            dependencies.joinToString(" ") { $$"$($${variableName(it)}_BUILD_DIR)/*.o" },
        )
        addSeparator()
    }

    private fun StringBuilder.genFlags() {
        val includes = listOf("-I$(INC_DIR)") +
                dependencies.map { dependency ->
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

        val phonyTargets = buildList {
            addAll(listOf("all", "build", "clean"))
            this@ApplicationMakefileGen.dependencies.mapTo(this) { it.path }
            addAll(this@ApplicationMakefileGen.module.customTargets.orEmpty().keys)
        }.joinToString(" ")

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
            buildList {
                addAll(
                    listOf(
                        "$(OBJECTS)",
                        "$(DEPENDENCY_OBJECTS)",
                    )
                )
                addAll(this@ApplicationMakefileGen.linkerScripts)
                addAll(orderOnly)
            },
            listOf(
                "mkdir -p $(@D)",
                "$(CC) $(LDFLAGS) $(OBJECTS) " +
                        "$(DEPENDENCY_OBJECT_GLOBS) -o $@",
            ) + module.vars.resolve("POST_BUILD").orEmpty().map(module.vars::expand),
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

    companion object {
        private val POST_BUILD_VARIABLE = Regex("""\$\(([A-Za-z_][A-Za-z0-9_]*)\)""")
        private val LDFLAGS_LINKER_SCRIPT = Regex("""(?:^|\s)-T\s+(\S+)""")
    }
}