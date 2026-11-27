package io.github.rafap.embuild.core

import io.github.rafap.embuild.core.cmds.CompileCommandsConfig
import io.github.rafap.embuild.core.doxygen.DoxygenConfig
import io.github.rafap.embuild.core.files.GeneratedFile
import io.github.rafap.embuild.module.BuildModule
import io.github.rafap.embuild.module.CustomTarget
import java.nio.file.Path

data class Embuild(val project: Project) {

    val name: String get() = project.name
    val vars get() = project.vars
    val projectVariables get() = project.projectVariables
    val configuredCompiler: String? get() = project.configuredCompiler()
    val profiles: Map<String, BuildProfile> get() = project.getProfiles()
    val selectedProfile: String? get() = project.selectedProfile()
    val selectedProfileVariables: Map<String, String> get() = project.selectedProfileVariables()
    val root: Path get() = project.root
    val modules get() = project.getModules()
    val applications get() = project.getApplications()
    val staticLibraries get() = project.getStaticLibraries()
    var doxygen: DoxygenConfig?
        get() = project.doxygen
        set(value) {
            project.doxygen = value
        }
    var compileCommands: CompileCommandsConfig?
        get() = project.compileCommands
        set(value) {
            project.compileCommands = value
        }

    fun module(name: String) = project.getModule(name)
    fun addModule(module: BuildModule) = project.addModule(module)
    fun replaceModule(module: BuildModule) = project.replaceModule(module)
    fun removeModule(name: String) = project.removeModule(name)
    fun fillModuleVariables() = project.fillModuleVariables()
    fun variable(name: String): List<String>? = project.variable(name)
    fun setVariable(name: String, value: String) = project.setVariable(name, value)
    fun removeVariable(name: String) = project.removeVariable(name)
    fun setProfile(name: String?) = project.setProfile(name)
    fun addProfile(name: String, profile: BuildProfile) = project.addProfile(name, profile)
    fun ensureApplicationProfiles(): Int = project.ensureApplicationProfiles()

    fun summary(): ProjectSummary = ProjectSummary(
        name = name,
        activeProfile = selectedProfile,
        profiles = profiles.keys.toList(),
        variables = projectVariables.toMap().mapValues { (_, values) -> values.joinToString(" ") },
        targets = targets().keys.toList(),
        files = generatedFiles.map { it.path },
        modules = modules.map {
            ModuleSummary(
                name = it.name,
                path = it.path,
                compiler = it.cc,
                dependencies = it.dependencies,
                cflags = it.cflags,
                linkerFlags = (it as? io.github.rafap.embuild.module.Application)?.ldflags.orEmpty(),
                files = it.generatedFiles.orEmpty().map { file -> file.path },
            )
        },
    )

    fun configureCompiler(value: String, adoptModules: Boolean = true): Int {
        require(value.isNotBlank()) { "Compiler cannot be blank." }
        project.setVariable("CC", value.trim())
        if (!adoptModules) return 0

        var adopted = 0
        project.getModules().forEach { module ->
            if (module.cc == value.trim()) {
                module.useVariableAsCompiler()
                adopted++
            }
        }
        return adopted
    }

    fun refactorDuplicateDefinitions(): Map<String, Int> = project.refactorDuplicateDefinitions()
    fun unusedDependencies(): List<String> = project.unusedDependencies()
    fun targets() = project.getTargets()
    val generatedFiles get() = project.getGeneratedFiles()
    fun addGeneratedFile(file: GeneratedFile) = project.addGeneratedFile(file)
    fun replaceGeneratedFile(path: String, file: GeneratedFile) =
        project.replaceGeneratedFile(path, file)

    fun removeGeneratedFile(path: String) = project.removeGeneratedFile(path)
    fun addTarget(name: String, target: CustomTarget) =
        project.addTarget(name, target)

    fun replaceTarget(name: String, target: CustomTarget) =
        project.replaceTarget(name, target)

    fun removeTarget(name: String) = project.removeTarget(name)

    private fun storeProject() {
        project.store()
    }

    /**
     * Saves the project and regenerates its Makefiles.
     */
    fun store() {
        storeProject()
        writeMakefiles()
    }

    fun check() {
        project.fillModuleVariables()
        project.check()
    }

    fun regenerateProject() {
        ensureApplicationProfiles()
        check()
        storeProject()
    }

    fun writeMakefiles() = project.writeModules()

    fun regenerate() {
        regenerateProject()
        writeMakefiles()
    }

    fun optimizeDependencies(): List<String> {
        check()
        val removed = project.optimizeDependencies()
        check()
        writeMakefiles()
        storeProject()
        return removed
    }

    companion object {
        fun exists(): Boolean = Project.exists()

        fun load(): Embuild? {
            val project = Project.load() ?: return null
            return Embuild(project).also { it.check() }
        }
    }
}
