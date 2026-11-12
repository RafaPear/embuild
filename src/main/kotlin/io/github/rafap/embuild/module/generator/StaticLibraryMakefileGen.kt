package io.github.rafap.embuild.module.generator

import io.github.rafap.embuild.core.Project
import io.github.rafap.embuild.module.CustomTarget
import io.github.rafap.embuild.module.StaticLibrary
import io.github.rafap.embuild.utils.getRelativePath

class StaticLibraryMakefileGen(
    module: StaticLibrary,
    project: Project,
) : MakefileGen<StaticLibrary>(module, project) {

    override fun StringBuilder.buildMakefile() {
        genCompiler()
        genDependencies()
        genFlags()
        genVariables()
        genTargets()
    }

    private fun StringBuilder.genCompiler() {
        addVariable("CC", module.cc)
        addVariable("CFLAGS", module.cflags)
        addSeparator()
    }

    private fun StringBuilder.genDependencies() {
        transitiveDependencies.forEach { dependency ->
            val relativePath = getRelativePath(module.path, dependency.path)
            addVariable("${dependency.name}_DIR", relativePath)
        }

        addSeparator()
    }

    private fun StringBuilder.genTargets() {
        // `all` goes through `build` so a custom `build` also applies when this library is
        // built as a dependency (make -C <dir> runs the default goal, i.e. `all`).
        addTarget("all", listOf("build"), commands = listOf("@:"))

        val buildTarget = module.customTargets?.get("build") + CustomTarget(
            description = "Build the library [overridable].",
            usage = "make build",
            dependencies = listOf("$(OBJECTS)"),
        )

        addTarget("build", buildTarget)

        // Prerequisites of a custom `build` (e.g. a `force` target, or a generator step) also
        // apply to the objects: without that, make has no reason to recompile them.
        // Only direct dependencies are built here; each of them builds its own.
        val buildPrerequisites = module.customTargets?.get("build")?.dependencies.orEmpty()
        val orderOnly = if (dependencies.isEmpty()) emptyList() else listOf("|") + dependencies.map { it.path }
        if (buildPrerequisites.isNotEmpty() || orderOnly.isNotEmpty()) {
            addTarget("$(OBJECTS)", buildPrerequisites + orderOnly)
        }

        dependencies.forEach { dependency ->
            addTarget(
                dependency.path,
                description = "Build the dependency module @${dependency.name}.",
                usage = "make ${dependency.path}",
                commands = subMakeRecipes(
                    "Building dependency ${dependency.name}...",
                    varRef("${dependency.name}_DIR"),
                ),
            )
        }

        addTarget(
            "$(BUILD_DIR)/%.o",
            listOf("$(SRC_DIR)/%.c"),
            listOf(
                "mkdir -p $(@D)",
                "$(CC) $(CPPFLAGS) $(CFLAGS) -c $< -o $@",
            ),
        )

        appendLine("-include $(DEPS)")
        addSeparator()

        val cleanTarget = module.customTargets?.get("clean") + CustomTarget(
            description = "Clean the build artifacts [overridable].",
            usage = "make clean",
            commands = listOf("rm -rf $(BUILD_DIR)"),
        )

        addTarget("clean", cleanTarget)
    }
}
