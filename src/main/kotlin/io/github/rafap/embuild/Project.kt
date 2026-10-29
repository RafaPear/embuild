package io.github.rafap.embuild

import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.BuildModule
import io.github.rafap.embuild.module.StaticLibrary
import io.github.rafap.embuild.module.generator.ApplicationMakefileGen
import io.github.rafap.embuild.module.generator.StaticLibraryMakefileGen
import io.github.rafap.embuild.utils.fromTomlStr
import io.github.rafap.embuild.utils.toToml
import kotlinx.serialization.Serializable
import java.nio.file.Files
import java.nio.file.Path

@Serializable
class Project(val name: String) {

    private val dependencies: MutableMap<String, StaticLibrary> = mutableMapOf()

    private val applications: MutableMap<String, Application> = mutableMapOf()

    fun addModule(module: BuildModule) {
        when (module) {
            is StaticLibrary -> addStaticLibrary(module)
            is Application -> addApplication(module)
        }
    }

    fun addApplication(application: Application) {
        require(application.name !in applications) {
            "Application ${application.name} already exists"
        }

        applications[application.name] = application
    }

    fun addStaticLibrary(staticLibrary: StaticLibrary) {
        require(staticLibrary.name !in dependencies) {
            "Static library ${staticLibrary.name} already exists"
        }

        dependencies[staticLibrary.name] = staticLibrary
    }

    fun addModules(vararg modules: BuildModule) {
        modules.forEach(::addModule)
    }

    fun getStaticLibrary(name: String): StaticLibrary? = dependencies[name]
    fun getStaticLibraries(): List<StaticLibrary> = dependencies.values.toList()

    fun getApplication(name: String): Application? = applications[name]
    fun getApplications(): List<Application> = applications.values.toList()

    fun getModule(name: String): BuildModule? = dependencies[name] ?: applications[name]
    fun getModules(): List<BuildModule> = (dependencies.values + applications.values).toList().sortedBy { it.name }

    fun removeModule(name: String) {
        require(getModule(name) != null) {
            "Module `$name` does not exist in project `${this.name}`."
        }

        // Do not leave other modules pointing to a module that no longer exists.
        val dependents = getModules()
            .filter { name in it.dependencies }
            .map { it.name }

        require(dependents.isEmpty()) {
            "Module `$name` is required by: " + dependents.joinToString { "`$it`" } + "."
        }

        dependencies.remove(name) ?: applications.remove(name)
    }

    fun replaceModule(module: BuildModule) {
        when (module) {
            is StaticLibrary -> {
                require(module.name in dependencies) { "Static library `${module.name}` does not exist." }
                dependencies[module.name] = module
            }

            is Application -> {
                require(module.name in applications) { "Application `${module.name}` does not exist." }
                applications[module.name] = module
            }
        }
    }

    fun verifyDependencies(): Boolean {
        for (module in dependencies.values + applications.values) {
            for (dependency in module.dependencies) {
                if (dependency == module.path)
                    moduleDependingOnItselfError(module)
                if (module is Application && dependency in applications)
                    moduleDependingOnApplicationError(module, dependency)
                if (dependency !in dependencies)
                    dependencyNotFoundError(dependency, module)
            }
        }

        return true
    }

    fun optimizeDependencies(): List<String> {
        val allModules = dependencies.values + applications.values
        val usedDependencies = mutableSetOf<String>()

        for (module in allModules) {
            usedDependencies.addAll(module.dependencies)
        }

        val unusedDependencies = dependencies.keys - usedDependencies

        for (unused in unusedDependencies) {
            removeModule(unused)
        }
        return unusedDependencies.toList()
    }

    /** Rebuilds the name-keyed maps from the modules themselves, then validates dependencies. */
    fun reindex() {
        val libs = dependencies.values.associateBy { it.name }
        val apps = applications.values.associateBy { it.name }

        require(libs.size == dependencies.size && apps.size == applications.size) {
            "Two modules share the same name."
        }
        val clash = libs.keys.intersect(apps.keys)
        require(clash.isEmpty()) {
            "Names used by both a library and an application: ${clash.joinToString()}."
        }

        dependencies.clear(); dependencies.putAll(libs)
        applications.clear(); applications.putAll(apps)

        verifyDependencies()
    }

    fun generateMakefiles(): Map<BuildModule, String> = buildMap {
        for (module in dependencies.values + applications.values) {
            val make = when (module) {
                is StaticLibrary -> StaticLibraryMakefileGen(module, this@Project).generateMakefile()
                is Application -> ApplicationMakefileGen(module, this@Project).generateMakefile()
            }
            put(module, make)
        }
    }


    fun writeModules() {
        for ((module, makefileContent) in generateMakefiles()) {
            val modulePath = Path.of(module.path)

            Files.createDirectories(modulePath)
            Files.writeString(modulePath.resolve("Makefile"), makefileContent)

            val paths = module.getModulePaths()

            makeFolderIfNotExists(modulePath.resolve(paths.getRelativeSrcDir()))
            makeFolderIfNotExists(modulePath.resolve(paths.getRelativeIncDir()))
        }
    }

    private fun makeFolderIfNotExists(path: Path) {
        Files.createDirectories(path)
    }

    private fun moduleDependingOnApplicationError(module: BuildModule, dependency: String): Nothing {
        error("Module `${module.path}` cannot depend on application `$dependency`.")
    }

    private fun moduleDependingOnItselfError(module: BuildModule): Nothing {
        error("Module `${module.path}` cannot depend on itself.")
    }

    private fun dependencyNotFoundError(
        dependency: String,
        module: BuildModule,
    ): Nothing {
        error("Dependency `$dependency` required by module `${module.path}` does not exist in project `${this.name}`.")
    }

    fun store() {
        val projectFile = Path.of(FILE_NAME)
        val projectContent = toToml()
        Files.writeString(projectFile, projectContent)
    }

    fun delete() {
        val projectFile = Path.of(FILE_NAME)
        if (Files.exists(projectFile)) {
            Files.delete(projectFile)
        }
    }

    companion object {
        private const val FILE_NAME = "embuild.toml"
        fun exists(): Boolean = Files.exists(Path.of(FILE_NAME))

        fun load(): Project? {
            val projectFile = Path.of(FILE_NAME)
            if (!Files.exists(projectFile)) return null

            val project: Project = Files.readString(projectFile).fromTomlStr()
            project.verifyDependencies() // Verify dependencies after loading
            return project
        }
    }
}