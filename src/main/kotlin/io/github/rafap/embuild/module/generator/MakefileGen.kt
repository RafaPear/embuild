package io.github.rafap.embuild.module.generator

import io.github.rafap.embuild.core.Project
import io.github.rafap.embuild.module.BuildModule
import io.github.rafap.embuild.module.StaticLibrary
import io.github.rafap.embuild.module.TargetRules

/** Base of the per-module Makefile generators. */
sealed class MakefileGen<T : BuildModule>(
    protected val module: T,
    project: Project,
) : BaseMakefileGen(project) {

    protected val dependencies: List<StaticLibrary> by lazy {
        module.dependencies.map { dep ->
            project.getStaticLibrary(dep) ?: dependencyNotFoundError(dep)
        }
    }

    /** Direct and transitive dependencies, resolved from the project's library graph. */
    protected val transitiveDependencies: List<StaticLibrary> by lazy {
        project.getTransitiveDependencies(module)
    }

    protected abstract fun StringBuilder.buildMakefile()

    override fun StringBuilder.generate() {
        addGeneratedHeader("module '${module.path}'")
        genModuleHeader()
        buildMakefile()
        genCustomTargets()
    }

    protected fun StringBuilder.genFlags() {
        val includes = listOf("-I$(INC_DIR)") +
                dependencies.map { dependency ->
                    val includePath = dependency.getModulePaths().getRelativeIncDir()

                    "-I${varRef("${dependency.name}_DIR")}/$includePath"
                }

        addVariable("CPPFLAGS", includes, newLineAfter = 1)
        addSeparator()
    }

    protected fun StringBuilder.genVariables() {
        addVariable("SOURCES", "$(wildcard $(SRC_DIR)/*.c)")
        addVariable(
            "OBJECTS",
            "$(patsubst $(SRC_DIR)/%.c,$(BUILD_DIR)/%.o,$(SOURCES))",
        )
        addVariable("DEPS", "$(OBJECTS:.o=.d)")
        addSeparator()

        val phonyTargets = buildSet {
            addAll(TargetRules.nonOverridableNames)
            transitiveDependencies.mapTo(this) { it.path }

            // build and clean are overridable by the user, so they are only phony when not customized.
            val customTargets = module.customTargets.orEmpty()
            for (target in TargetRules.builtInNames) {
                if (target !in customTargets.keys) add(target)
            }

            customTargets.filterValues { it.phony ?: true }.keys.let(::addAll)
        }

        appendLine(".DEFAULT_GOAL := all")
        addPhony(phonyTargets)
        addSeparator()
    }

    protected fun StringBuilder.genCustomTargets() {
        // build and clean are merged into the generated rules, so they are not emitted again.
        val custom = module.customTargets.orEmpty().filterKeys { !TargetRules.isBuiltIn(it) }
        if (custom.isEmpty()) return
        addComment("Custom targets")
        for ((name, target) in custom) {
            addTarget(
                target = name,
                dependencies = target.dependencies.orEmpty(),
                commands = target.commands.orEmpty().map { module.vars.expand(it) },
                description = target.description,
                usage = target.usage,
            )
        }
    }

    protected fun StringBuilder.genModuleHeader() {
        addVariable("MODULE_NAME", module.path)
        addSeparator()

        val paths = module.getModulePaths()
        addVariable("BUILD_DIR", paths.getRelativeBuildDir())
        addVariable("INC_DIR", paths.getRelativeIncDir())
        addVariable("SRC_DIR", paths.getRelativeSrcDir())
        addSeparator()
    }

    protected fun dependencyNotFoundError(dependency: String): Nothing {
        error(
            "Dependency module '$dependency' not found " +
                    "in project '${project.name}' " +
                    "for module '${module.path}'.",
        )
    }
}
