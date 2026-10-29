package io.github.rafap.embuild.module.generator

import io.github.rafap.embuild.Project
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.StaticLibrary
import io.github.rafap.embuild.utils.getRelativePath

class ApplicationMakefileGen(
    module: Application,
    private val project: Project,
) : MakefileGen<Application>(module) {

    private val dependencies: List<StaticLibrary> by lazy {
        module.dependencies.map { dependency ->
            project.getStaticLibrary(dependency)
                ?: dependencyNotFoundError(dependency)
        }
    }

    private fun variableName(dependency: StaticLibrary): String =
        dependency.path
            .uppercase()
            .replace(Regex("[^A-Z0-9_]"), "_")

    private fun dependencyObjects(dependency: StaticLibrary): String =
        $$"$($${variableName(dependency)}_OBJECTS)"

    override fun StringBuilder.buildMakefile() {
        genCompiler()
        genDependencies()
        genIncludeDependencies()
        genVariables()
        genTargets()
    }

    private fun StringBuilder.genCompiler() {
        addVariable("CC", module.cc)
        addVariable("OBJCOPY", "arm-none-eabi-objcopy")
        addVariable("PYTHON", "python3")
        addSeparator()

        addVariable("CFLAGS", module.cflags)
        addVariable("LINKER_SCRIPT", "../../firmware/linker.ld")
        addVariable("CHECKSUM_SCRIPT", "../../scripts/fix_checksum.py")
        addSeparator()
    }

    private fun StringBuilder.genDependencies() {
        dependencies.forEachIndexed { index, dependency ->
            if (index > 0) addSeparator()

            val name = variableName(dependency)
            val relativePath = getRelativePath(module.path, dependency.path)
            val buildDir =
                "$${name}_DIR/" + dependency.getModulePaths().getBuildDir()

            addVariable("${name}_DIR", relativePath)
            addVariable("${name}_BUILD_DIR", buildDir)
            addVariable(
                "${name}_OBJECTS",
                $$"$(wildcard $($${name}_BUILD_DIR)/*.o)",
            )
        }

        addSeparator()
    }

    private fun StringBuilder.genIncludeDependencies() {
        val includes = listOf("-I$(INC_DIR)") +
                dependencies.map { dependency ->
                    val name = variableName(dependency)
                    val includePath = dependency.getModulePaths().getRelativeIncDir()

                    $$"-I$($${name}_DIR)/$$includePath"
                }

        addVariable("CPPFLAGS", includes, newLineAfter = 1)
        addSeparator()
    }

    private fun StringBuilder.genVariables() {
        addVariable("BUILD_DIR", "build")
        addVariable("SRC_DIR", "src")
        addVariable("INC_DIR", "inc")
        addSeparator()

        addVariable("TARGET", "$(BUILD_DIR)/firmware.elf")
        addVariable("MAP", "$(BUILD_DIR)/firmware.map")
        addVariable("BIN", "$(BUILD_DIR)/firmware.bin")
        addSeparator()

        addVariable("SOURCES", "$(wildcard $(SRC_DIR)/*.c)")
        addVariable(
            "OBJECTS",
            "$(patsubst $(SRC_DIR)/%.c,$(BUILD_DIR)/%.o,$(SOURCES))",
        )
        addVariable("DEPS", "$(OBJECTS:.o=.d)")

        val dependencyObjects = dependencies
            .joinToString(" ") { dependencyObjects(it) }

        addVariable("DEPENDENCY_OBJECTS", dependencyObjects)
        addSeparator()

        val phonyTargets = (
                listOf("all", "build", "clean") +
                        dependencies.map { it.path }
                ).joinToString(" ")

        appendLine(".DEFAULT_GOAL := all")
        appendLine(".PHONY: $phonyTargets")
        addSeparator()
    }

    private fun StringBuilder.genTargets() {
        addTarget(
            "all",
            dependencies = listOf("$(BIN)"),
        )

        addTarget(
            "build",
            description = "Build the firmware binary.",
            usage = "make build",
            dependencies = listOf("$(BIN)"),
        )

        if (dependencies.isNotEmpty()) {
            addTarget(
                "$(OBJECTS)",
                listOf("|") + dependencies.map { it.path },
            )
        }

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
                "$(LINKER_SCRIPT)",
                "|",
            ) + dependencies.map { it.path },
            listOf(
                "mkdir -p $(@D)",
                "$(CC) $(LDFLAGS) $(OBJECTS) " +
                        "$(DEPENDENCY_OBJECTS) -o $@",
            ),
        )

        addTarget(
            "$(BIN)",
            listOf("$(TARGET)", "$(CHECKSUM_SCRIPT)"),
            listOf(
                "mkdir -p $(@D)",
                "$(OBJCOPY) -O binary $(TARGET) $@",
                "$(PYTHON) $(CHECKSUM_SCRIPT) $@",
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