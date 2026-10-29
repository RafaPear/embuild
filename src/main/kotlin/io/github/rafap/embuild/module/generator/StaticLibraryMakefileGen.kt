package io.github.rafap.embuild.module.generator

import io.github.rafap.embuild.Project
import io.github.rafap.embuild.module.StaticLibrary
import io.github.rafap.embuild.utils.getRelativePath

class StaticLibraryMakefileGen(
    module: StaticLibrary,
    private val project: Project,
) : MakefileGen<StaticLibrary>(module) {

    private val dependencies: List<StaticLibrary> by lazy {
        module.dependencies.map { dependency ->
            project.getStaticLibrary(dependency) ?: dependencyNotFoundError(dependency)
        }
    }

    override fun StringBuilder.buildMakefile() {
        genCompiler()
        genDependencies()
        genIncludeDependencies()
        genVariables()
        genTargets()
    }

    private fun StringBuilder.genCompiler() {
        addVariable("CC", module.cc)
        addVariable("CFLAGS", module.cflags)
        addSeparator()
    }

    private fun StringBuilder.genDependencies() {
        dependencies.forEach { dependency ->
            val relativePath = getRelativePath(module.path, dependency.path)
            addVariable("${dependency.path}_DIR", relativePath)
        }

        addSeparator()
    }

    private fun StringBuilder.genIncludeDependencies() {
        val includes = listOf("-I$(INC_DIR)") + dependencies.map { dependency ->
            val variable = $$"-I$($${dependency.path.uppercase()}_DIR)"
            val includePath = dependency.getModulePaths().getRelativeIncDir()

            "$variable/$includePath"
        }

        addVariable("CPPFLAGS", includes, newLineAfter = 1)
        addSeparator()
    }

    private fun StringBuilder.genVariables() {
        addVariable("SOURCES", "$(wildcard $(SRC_DIR)/*.c)")
        addVariable(
            "OBJECTS",
            "$(patsubst $(SRC_DIR)/%.c,$(BUILD_DIR)/%.o,$(SOURCES))",
        )
        addVariable("DEPS", "$(OBJECTS:.o=.d)")
        addSeparator()

        val phonyTargets = (
                listOf("all", "clean", "build") + dependencies.map { it.path }
                ).joinToString(" ")

        appendLine(".PHONY: $phonyTargets")
        addSeparator()
    }

    private fun StringBuilder.genTargets() {
        addTarget("all", listOf("$(OBJECTS)"))

        addTarget(
            "build",
            description = "Build the static library.",
            usage = "make build",
            dependencies = listOf("$(DEPS)"),
        )

        if (dependencies.isNotEmpty()) {
            addTarget(
                "$(OBJECTS)",
                listOf("|") + dependencies.map { it.path },
            )
        }

        dependencies.forEach { dependency ->
            addTarget(
                dependency.path,
                description = "Build the dependency module @${dependency.path}.",
                usage = "make @${dependency.path}",
                commands = listOf(
                    $$"$(MAKE) -C $($${dependency.path.uppercase()}_DIR)",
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

        addTarget(
            "clean",
            description = "Clean the build artifacts.",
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
