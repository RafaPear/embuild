package io.github.rafap.embuild.module.generator

import io.github.rafap.embuild.core.Project
import io.github.rafap.embuild.module.CustomTarget
import io.github.rafap.embuild.module.TargetRules

/**
 * Generates the project-root `Makefile`: project variables, `build`/`clean` fan-out to the
 * applications and modules, `module--target` proxies and the project's own targets.
 */
class ProjectMakefileGen(project: Project) : BaseMakefileGen(project) {

    /** A `module:target` dependency, exposed in the root Makefile as the proxy target `module--target`. */
    private data class Proxy(val moduleName: String, val targetName: String) {
        val name: String get() = "$moduleName--$targetName"
    }

    private val projectTargets by lazy { project.getTargets() }

    private val proxies: List<Proxy> by lazy {
        projectTargets.values
            .flatMap { it.dependencies.orEmpty() }
            .filter { ":" in it }
            .map { Proxy(it.substringBefore(':'), it.substringAfter(':')) }
            .distinct()
    }

    /** Root targets this generator emits itself, plus the project's own. */
    private val generatedTargets: List<String> by lazy {
        buildList {
            addAll(TargetRules.builtInNames)
            if (project.doxygen != null) add("docs")
            addAll(projectTargets.keys)
        }.distinct()
    }

    override fun StringBuilder.generate() {
        validate()

        addGeneratedHeader("project '${project.name}'")
        genVariables()
        addPhony(generatedTargets + proxies.map { it.name })
        genBuildAndClean()
        genProxies()
        genProjectTargets()
        genDocs()
    }

    private fun moduleOf(proxy: Proxy) = project.getModule(proxy.moduleName)
        ?: error("Project target references unknown module `${proxy.moduleName}`.")

    private fun validate() {
        projectTargets.keys.forEach { name ->
            TargetRules.validateName(name)
            require(TargetRules.isOverridable(name)) { "Project target `$name` is reserved." }
        }

        proxies.forEach { proxy ->
            val module = moduleOf(proxy)
            TargetRules.validateName(proxy.targetName)
            require(proxy.targetName in module.customTargets.orEmpty() || TargetRules.isBuiltIn(proxy.targetName)) {
                "Project target references unknown target `${proxy.targetName}` in module `${proxy.moduleName}`."
            }
        }

        projectTargets.values
            .flatMap { it.dependencies.orEmpty() }
            .filter { ":" !in it }
            .forEach { dependency ->
                require(dependency in generatedTargets) {
                    "Project target references unknown root target `$dependency`."
                }
            }
    }

    private fun StringBuilder.genVariables() {
        val variables = project.projectVariables
        for ((name, _) in variables) {
            addRawVariable(name, variables.resolve(name, ignoreUnknown = true)?.joinToString(" ").orEmpty())
        }
        addSeparator()
    }

    private fun StringBuilder.genBuildAndClean() {
        addTarget(
            "all",
            listOf("build"),
            commands = listOf("@:"),
            description = "Build the project (same as build).",
            usage = "embuild run --root all",
        )

        val appSelected = project.projectVariables.resolve("APP") != null
        val buildCommands = if (appSelected) {
            subMakeRecipes("Building application $(APP)...", "$(APP)", "build")
        } else {
            project.getApplications().flatMap {
                subMakeRecipes("Building application ${it.name}...", it.path, "build")
            }
        }
        // build and clean are overridable: a project target of the same name is merged in, as for modules.
        val defaultBuild = CustomTarget(
            commands = buildCommands,
            description = if (appSelected) "Build the selected application." else "Build every application of the project.",
            usage = "embuild run --root build",
        )
        addTarget("build", projectTargets["build"] + defaultBuild)

        val defaultClean = CustomTarget(
            commands = project.getModules().flatMap {
                subMakeRecipes("Cleaning ${it.path}...", it.path, "clean")
            },
            description = "Remove the build artifacts of every module.",
            usage = "embuild run --root clean",
        )
        addTarget("clean", projectTargets["clean"] + defaultClean)
    }

    private fun StringBuilder.genProxies() {
        proxies.forEach { proxy ->
            addTarget(
                proxy.name,
                commands = subMakeRecipes(
                    "Running '${proxy.targetName}' in module ${proxy.moduleName}...",
                    moduleOf(proxy).path,
                    proxy.targetName,
                ),
                description = "Run target '${proxy.targetName}' of module '${proxy.moduleName}'.",
                usage = "make ${proxy.name}",
            )
        }
    }

    private fun StringBuilder.genProjectTargets() {
        for ((name, target) in projectTargets) {
            if (TargetRules.isBuiltIn(name)) continue // already merged into the generated rule
            addTarget(
                target = name,
                dependencies = target.dependencies.orEmpty().map { it.replace(":", "--") },
                commands = target.commands.orEmpty(),
                description = target.description,
                usage = target.usage,
            )
        }
    }

    private fun StringBuilder.genDocs() {
        val config = project.doxygen ?: return
        if ("docs" in projectTargets) return // a project target named docs overrides the generated one
        val variables = project.projectVariables
        val command = listOf(
            variables.expand(config.executable),
            variables.expand(config.doxyfile ?: "Doxyfile"),
            config.extraArguments.joinToString(" ") { variables.expand(it) },
        ).filter { it.isNotBlank() }.joinToString(" ")

        addTarget(
            "docs",
            commands = listOf(command),
            description = "Generate API documentation.",
            usage = "embuild run --root docs",
        )
    }
}
