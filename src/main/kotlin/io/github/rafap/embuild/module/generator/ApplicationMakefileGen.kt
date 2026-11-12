package io.github.rafap.embuild.module.generator

import io.github.rafap.embuild.core.Project
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.CustomTarget
import io.github.rafap.embuild.utils.getRelativePath

class ApplicationMakefileGen(
    module: Application,
    project: Project,
) : MakefileGen<Application>(module, project) {

    private val outputName: String
        get() = module.vars.resolve("OUTPUT")?.singleOrNull()?.ifBlank { null } ?: module.name
    private val linkerScripts: List<String>
        get() = module.ldflags.flatMap { LDFLAGS_LINKER_SCRIPT.findAll(it).map { match -> match.groupValues[1] } }

    override fun StringBuilder.buildMakefile() {
        genCompiler()
        genPaths()
        genPostBuildVariables()
        genDependencies()
        genFlags()
        genVariables()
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
        transitiveDependencies.forEachIndexed { index, dependency ->
            if (index > 0) addSeparator()

            val name = dependency.name
            val relativePath = getRelativePath(module.path, dependency.path)
            val buildDir =
                "${varRef("${name}_DIR")}/" + dependency.getModulePaths().getRelativeBuildDir()

            addVariable("${name}_DIR", relativePath)
            addVariable("${name}_BUILD_DIR", buildDir)
            // Parse-time wildcard: only used for prerequisites (relink on change).
            addVariable(
                "${name}_OBJECTS",
                "$(wildcard ${varRef("${name}_BUILD_DIR")}/*.o)",
            )
        }

        if (transitiveDependencies.isNotEmpty()) addSeparator()

        // Prerequisites: objects that already exist when make starts.
        addVariable(
            "DEPENDENCY_OBJECTS",
            transitiveDependencies.joinToString(" ") { varRef("${it.name}_OBJECTS") },
        )
        // Link inputs: shell globs, expanded when the recipe runs, i.e. after
        // the dependencies were built (a parse-time wildcard would be empty
        // on a clean build).
        addVariable(
            "DEPENDENCY_OBJECT_GLOBS",
            transitiveDependencies.joinToString(" ") { "${varRef("${it.name}_BUILD_DIR")}/*.o" },
        )
        addSeparator()
    }

    private fun StringBuilder.genTargets() {
        addTarget(
            "all",
            dependencies = listOf("$(TARGET)"),
        )

        val buildTarget = module.customTargets?.get("build") + CustomTarget(
            description = "Build the application.",
            usage = "make build",
            dependencies = listOf("$(TARGET)"),
        )

        addTarget("build", buildTarget)

        // Build dependencies before compiling and linking the application. Only the direct
        // ones: each builds its own, so nothing is compiled twice. Linking still uses the
        // objects of all transitive dependencies.
        dependencies.forEach { dependency ->
            addTarget(
                dependency.path,
                description = "Build dependency module '${dependency.path}'.",
                usage = "make ${dependency.path}",
                commands = subMakeRecipes(
                    "Building dependency ${dependency.name}...",
                    varRef("${dependency.name}_DIR"),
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
                infoRecipe("Linking $(TARGET)..."),
                "mkdir -p $(@D)",
                "$(CC) $(LDFLAGS) $(OBJECTS) " +
                        "$(DEPENDENCY_OBJECT_GLOBS) -o $@",
            ) + module.vars.resolve("POST_BUILD").orEmpty().map(module.vars::expand),
        )

        appendLine("-include $(DEPS)")
        addSeparator()

        val cleanTarget = module.customTargets?.get("clean") + CustomTarget(
            description = "Remove generated build artifacts [overridable].",
            usage = "make clean",
            commands = listOf("rm -rf $(BUILD_DIR)"),
        )

        addTarget("clean", cleanTarget)
    }

    companion object {
        private val POST_BUILD_VARIABLE = Regex("""\$\(([A-Za-z_][A-Za-z0-9_]*)\)""")
        private val LDFLAGS_LINKER_SCRIPT = Regex("""(?:^|\s)-T\s+(\S+)""")
    }
}