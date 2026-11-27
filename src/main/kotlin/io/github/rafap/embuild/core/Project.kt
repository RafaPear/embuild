package io.github.rafap.embuild.core

import com.akuleshov7.ktoml.annotations.TomlComments
import io.github.rafap.embuild.core.cmds.CompileCommandsConfig
import io.github.rafap.embuild.core.cmds.CompileCommandsWriter
import io.github.rafap.embuild.core.doxygen.DoxygenConfig
import io.github.rafap.embuild.core.doxygen.DoxygenWriter
import io.github.rafap.embuild.core.files.GeneratedFile
import io.github.rafap.embuild.core.files.GeneratedFilesWriter
import io.github.rafap.embuild.module.*
import io.github.rafap.embuild.module.generator.ApplicationMakefileGen
import io.github.rafap.embuild.module.generator.ProjectMakefileGen
import io.github.rafap.embuild.module.generator.StaticLibraryMakefileGen
import io.github.rafap.embuild.module.metadata.variables.Variables
import io.github.rafap.embuild.utils.fromTomlStr
import io.github.rafap.embuild.utils.toToml
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

@Serializable
class Project(val name: String) {
    @SerialName("config_version")
    @TomlComments(lines = ["Embuild configuration format version."])
    val configVersion: Int = CURRENT_CONFIG_VERSION

    @TomlComments(lines = ["Project-wide variables shared by modules and custom targets."])
    private val variables: Variables = Variables(name)

    @SerialName("profiles")
    @TomlComments(lines = ["Named variable sets for different build and deployment configurations."])
    private val profiles: MutableMap<String, BuildProfile> = linkedMapOf()

    @SerialName("profile")
    private var activeProfile: String? = null
    private val dependencies: MutableMap<String, StaticLibrary> = mutableMapOf()
    private val applications: MutableMap<String, Application> = mutableMapOf()

    @Transient
    private var rootDirectory: Path = Path.of("").toAbsolutePath().normalize()
    private var targets: MutableMap<String, CustomTarget>? = null

    @SerialName("files")
    @TomlComments(lines = ["Files generated before the build, such as linker scripts or helper tools."])
    private val generatedFiles: MutableList<GeneratedFile> = mutableListOf()

    @SerialName("doxygen")
    var doxygen: DoxygenConfig? = null

    @SerialName("compile_commands")
    var compileCommands: CompileCommandsConfig? = null

    /** Only valid after `fillModuleVariables()`: it reads module paths, which may use project variables. */
    val vars: Variables
        get() = builtins() + variables + activeProfileVariables() + fileVariables()
    val projectVariables: Variables
        get() = Variables(name) + variables + activeProfileVariables() + fileVariables()
    val root: Path get() = rootDirectory

    fun getProfiles(): Map<String, BuildProfile> = profiles.toMap()
    fun selectedProfile(): String? = activeProfile

    fun selectedProfileVariables(): Map<String, String> =
        activeProfile?.let { profiles.getValue(it).asMap() } ?: emptyMap()

    fun setProfile(name: String?) {
        require(name == null || name in profiles) {
            "Build profile `${name}` does not exist."
        }
        activeProfile = name
    }

    fun addProfile(name: String, profile: BuildProfile) {
        require(name.matches(Regex("[A-Za-z0-9_.-]+"))) {
            "Profile names may only contain letters, numbers, '.', '_' and '-'."
        }
        require(name !in profiles) { "Build profile `$name` already exists." }
        profiles[name] = profile
    }

    private fun activeProfileVariables(): Variables =
        activeProfile?.let { name ->
            Variables("profile `$name`", profiles.getValue(name).asMap().mapValues { listOf(it.value) })
        } ?: Variables("active profile")

    fun variable(name: String): List<String>? = variables.resolve(name)

    fun setVariable(name: String, value: String) {
        variables[name] = value
    }

    private fun setVariable(name: String, values: List<String>) {
        variables[name] = values
    }

    fun removeVariable(name: String) {
        variables.remove(name)
    }

    fun configuredCompiler(): String? = variable("CC")?.singleOrNull()?.ifBlank { null }

    fun useProjectCompiler(module: BuildModule): Boolean {
        val compiler = configuredCompiler() ?: return false
        return module.cc == compiler
    }

    fun refactorDuplicateDefinitions(): Map<String, Int> {
        val changed = linkedMapOf<String, Int>()
        val modules = getModules()

        fun adopt(key: String, values: List<String>, apply: (BuildModule) -> Unit) {
            if (values.isEmpty()) return
            val matches = modules.filter { module ->
                when (key) {
                    "CC" -> module.cc == values.singleOrNull()
                    "CFLAGS" -> module.cflags == values
                    else -> false
                }
            }
            if (matches.size < 2) return
            setVariable(key, values)
            matches.forEach(apply)
            changed[key] = matches.size
        }

        val compiler = modules.groupingBy { it.cc }.eachCount().maxByOrNull { it.value }
        if (compiler != null && compiler.value >= 2) {
            adopt("CC", listOf(compiler.key)) { it.useVariableAsCompiler() }
        }
        val cflags = modules.groupingBy { it.cflags }.eachCount().maxByOrNull { it.value }
        if (cflags != null && cflags.value >= 2) {
            adopt("CFLAGS", cflags.key) { it.useVariableAsCflags() }
        }

        val applications = getApplications()
        val ldflags = applications.groupingBy { it.ldflags }.eachCount().maxByOrNull { it.value }
        if (ldflags != null && ldflags.value >= 2) {
            val matches = applications.filter { it.ldflags == ldflags.key }
            setVariable("LDFLAGS", ldflags.key)
            matches.forEach { it.useVariableAsLdflags() }
            changed["LDFLAGS"] = matches.size
        }
        return changed
    }

    private fun builtins(): Variables {
        val vars = Variables(name = name)
        vars["PROJECT_NAME"] = name
        for (module in getModules()) {
            vars["MODULE_${module.name}_PATH"] = module.path
        }
        return vars
    }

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
        require(application.name !in dependencies) {
            "A module named ${application.name} already exists"
        }
        applications[application.name] = application
        addApplicationProfiles(application)
    }

    fun ensureApplicationProfiles(): Int {
        val before = profiles.size
        applications.values.forEach(::addApplicationProfiles)
        orderApplicationProfiles()
        return profiles.size - before
    }

    private fun addApplicationProfiles(application: Application) {
        val app = application.name
        val appProfile = BuildProfile(
            listOf(
                "APP=${application.path}", "APP_NAME=$app"
            )
        )
        profiles.putIfAbsent(app, appProfile)
        profiles.putIfAbsent(
            "$app-debug",
            BuildProfile(
                listOf(
                    "APP=${application.path}", "APP_NAME=$app"
                )
            ),
        )
    }

    private fun orderApplicationProfiles() {
        val ordered = linkedMapOf<String, BuildProfile>()
        applications.keys.sorted().forEach { application ->
            profiles[application]?.let { ordered[application] = it }
            profiles["$application-debug"]?.let { ordered["$application-debug"] = it }
        }
        profiles.forEach { (name, profile) ->
            if (name !in ordered) ordered[name] = profile
        }
        profiles.clear()
        profiles.putAll(ordered)
    }

    fun addStaticLibrary(staticLibrary: StaticLibrary) {
        require(staticLibrary.name !in dependencies) {
            "Static library ${staticLibrary.name} already exists"
        }
        require(staticLibrary.name !in applications) {
            "A module named ${staticLibrary.name} already exists"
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
    fun getTransitiveDependencies(module: BuildModule): List<StaticLibrary> {
        fun visit(name: String, path: List<String>): List<StaticLibrary> {
            val dependency = dependencies[name]
                ?: dependencyNotFoundError(name, module)
            if (dependency.name in path) {
                error("Circular dependency: ${(path + dependency.name).joinToString(" -> ") { "`$it`" }}.")
            }
            return listOf(dependency) + dependency.dependencies.flatMap {
                visit(it, path + dependency.name)
            }
        }

        return module.dependencies.flatMap { visit(it, listOf(module.name)) }
            .distinctBy { it.name }
    }

    fun getTargets(): Map<String, CustomTarget> = targets.orEmpty()
    fun getGeneratedFiles(): List<GeneratedFile> = generatedFiles.toList()

    fun addGeneratedFile(file: GeneratedFile) {
        require(file.path.isNotBlank()) { "Generated file path cannot be blank." }
        validateFileName(file)
        require(generatedFiles.none { it.path == file.path }) {
            "Generated file `${file.path}` already exists."
        }
        generatedFiles += file
    }

    fun replaceGeneratedFile(path: String, file: GeneratedFile) {
        val index = generatedFiles.indexOfFirst { it.path == path }
        require(index >= 0) { "Generated file `$path` does not exist." }
        require(file.path == path) {
            "Replacement path `${file.path}` must match `$path`."
        }
        generatedFiles[index] = file
    }

    fun removeGeneratedFile(path: String) {
        require(generatedFiles.removeIf { it.path == path }) {
            "Generated file `$path` does not exist."
        }
    }

    fun addTarget(name: String, target: CustomTarget) {
        TargetRules.validateCustomName(name)
        val projectTargets = targets ?: linkedMapOf<String, CustomTarget>().also { targets = it }
        require(name !in projectTargets) { "Project target `$name` already exists." }
        projectTargets[name] = target
    }

    fun replaceTarget(name: String, target: CustomTarget) {
        val projectTargets = targets ?: emptyMap()
        require(name in projectTargets) { "Project target `$name` does not exist." }
        TargetRules.validateName(name)
        targets!![name] = target
    }

    fun removeTarget(name: String) {
        val projectTargets = targets ?: emptyMap()
        require(name in projectTargets) { "Project target `$name` does not exist." }
        targets!!.remove(name)
        if (targets!!.isEmpty()) targets = null
    }

    fun removeModule(name: String) {
        val module = getModule(name)
        require(module != null) {
            "Module `$name` does not exist in project `${this.name}`."
        }

        val dependents = getModules()
            .filter { name in it.dependencies }
            .map { it.name }

        require(dependents.isEmpty()) {
            "Module `$name` is required by: " + dependents.joinToString { "`$it`" } + "."
        }

        val moduleDirectory = rootDirectory.resolve(vars.expand(module.path)).normalize()
        require(moduleDirectory != rootDirectory && moduleDirectory.startsWith(rootDirectory)) {
            "Module `${module.path}` must be inside the project directory."
        }

        val removedApplication = applications.remove(name)
        if (removedApplication != null) {
            profiles.remove(name)
            profiles.remove("$name-debug")
            if (activeProfile == name || activeProfile == "$name-debug") {
                activeProfile = null
            }
        } else {
            dependencies.remove(name)
        }
        if (Files.exists(moduleDirectory)) {
            Files.walk(moduleDirectory).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach(Files::delete)
            }
        }
    }

    fun replaceModule(module: BuildModule) {
        when (module) {
            is StaticLibrary -> {
                require(module.name in dependencies) { "Static library `${module.name}` does not exist." }
                require(module.name !in applications) {
                    "A module named `${module.name}` already exists as an application."
                }
                dependencies[module.name] = module
            }

            is Application -> {
                require(module.name in applications) { "Application `${module.name}` does not exist." }
                require(module.name !in dependencies) {
                    "A module named `${module.name}` already exists as a static library."
                }
                applications[module.name] = module
            }
        }
    }

    fun verifyDependencies(): Boolean {
        val modules = dependencies.values + applications.values
        for (module in modules) {
            for (dependency in module.dependencies) {
                if (dependency == module.name)
                    moduleDependingOnItselfError(module)
                if (module is Application && dependency in applications)
                    moduleDependingOnApplicationError(module, dependency)
                if (dependency !in dependencies)
                    dependencyNotFoundError(dependency, module)
            }
        }

        val visiting = mutableSetOf<String>()
        val visited = mutableSetOf<String>()
        fun visit(module: StaticLibrary, path: List<String>) {
            if (module.name in visiting) {
                val cycle = path.dropWhile { it != module.name } + module.name
                error("Circular dependency: ${cycle.joinToString(" -> ") { "`$it`" }}.")
            }
            if (!visited.add(module.name)) return

            visiting += module.name
            module.dependencies.forEach { dependency ->
                visit(dependencies.getValue(dependency), path + dependency)
            }
            visiting -= module.name
        }

        dependencies.values.forEach { visit(it, listOf(it.name)) }
        return true
    }

    fun optimizeDependencies(): List<String> {
        val unusedDependencies = unusedDependencies()
        unusedDependencies.forEach(::removeModule)
        return unusedDependencies
    }

    /** Returns every library unreachable from applications, without deleting any files. */
    fun unusedDependencies(): List<String> {
        val remaining = dependencies.keys.toMutableSet()
        val unused = mutableListOf<String>()

        while (remaining.isNotEmpty()) {
            val usedByRemainingModules = mutableSetOf<String>()
            applications.values.forEach { application ->
                application.dependencies.filterTo(usedByRemainingModules) { it in remaining }
            }
            remaining.forEach { name ->
                dependencies.getValue(name).dependencies
                    .filterTo(usedByRemainingModules) { it in remaining }
            }

            val unreferenced = remaining - usedByRemainingModules
            if (unreferenced.isEmpty()) break
            unused += unreferenced
            remaining.removeAll(unreferenced)
        }

        return unused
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

    /** Run after `fillModuleVariables()`. */
    fun check() {
        reindex()
        vars.verify(Variables.VerifyStrategy.CIRCULAR)
        //vars.verify()
        vars.checkIllegalNames()
        for (module in getModules()) {
            resolveProjectPath(module.path, "Module directory")
            module.check()
            verifyModuleFiles(module)
        }
        verifyGeneratedFiles()
        verifyDoxygenConfig()
        verifyCompileCommandsConfig()
        verifyTargets()
    }

    /** Resolve a generated or managed path and reject lexical or symlink escapes. */
    internal fun resolveProjectPath(path: String, description: String): Path {
        return resolvePathInside(rootDirectory, projectVariables.expand(path), description)
    }

    private fun resolvePathInside(base: Path, path: String, description: String): Path {
        val root = base.toAbsolutePath().normalize()
        val resolved = root.resolve(path).toAbsolutePath().normalize()
        require(resolved != root && resolved.startsWith(root)) {
            "$description `$path` must be inside `$base`."
        }

        val realRoot = root.toRealPath()
        var existing: Path? = resolved
        while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
            existing = existing.parent
        }
        val realExisting = runCatching { existing?.toRealPath() }.getOrNull()
        require(realExisting != null && realExisting.startsWith(realRoot)) {
            "$description `$path` must resolve inside `$base`."
        }
        return resolved
    }

    private fun verifyDoxygenConfig() {
        val config = doxygen ?: return
        val doxyfile = config.doxyfile
        if (doxyfile == null) {
            resolveProjectPath(config.outputDirectory, "Doxygen output directory")
            return
        }
        val path = resolveProjectPath(doxyfile, "Doxyfile")
        require(Files.isRegularFile(path)) {
            "Referenced Doxyfile `$doxyfile` does not exist."
        }
    }

    private fun verifyCompileCommandsConfig() {
        compileCommands?.let { config ->
            resolveProjectPath(config.output, "Compilation database output")
        }
    }

    private fun verifyGeneratedFiles() {
        val names = mutableSetOf<String>()
        generatedFiles.forEach { file ->
            val path = resolveProjectPath(file.path, "Project file")
            file.name?.let {
                val normalized = Variables.normalize(it)
                require(names.add(normalized)) {
                    "Project file variable `$it` is defined more than once."
                }
            }
            if (file.content == null) {
                require(Files.isRegularFile(path)) {
                    "Referenced project file `${file.path}` does not exist."
                }
            }
        }
    }

    private fun validateFileName(file: GeneratedFile) {
        file.name?.let {
            require(it.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) {
                "Project file variable `$it` is not a valid variable name."
            }
        }
    }

    private fun fileVariables(): Variables {
        val base = Variables(name) + variables + activeProfileVariables()
        return Variables("project files").also { result ->
            generatedFiles.forEach { file ->
                validateFileName(file)
                file.name?.let { name ->
                    require(name !in base) {
                        "Project file variable `$name` conflicts with an existing project variable."
                    }
                    result[name] = base.expand(file.path)
                }
            }
        }
    }

    private fun verifyModuleFiles(module: BuildModule) {
        val moduleRoot = resolveProjectPath(module.path, "Module directory")
        module.generatedFiles.orEmpty().forEach { file ->
            val path = resolvePathInside(moduleRoot, module.vars.expand(file.path), "Module file")
            if (file.content == null) {
                require(Files.isRegularFile(path)) {
                    "Referenced module file `${file.path}` does not exist in `${module.path}`."
                }
            }
        }
    }

    private fun verifyTargets() {
        val projectTargets = targets.orEmpty()
        require(projectTargets.keys.none { it in TargetRules.nonOverridableNames }) {
            "Project targets cannot override built-in targets."
        }
        for ((name, target) in projectTargets) {
            TargetRules.validateName(name)
            target.dependencies?.forEach {
                TargetRules.validateName(it.substringAfterLast(':'))
            }
        }
        verifyTargetCycles(projectTargets)
        for (module in getModules()) {
            require(module.customTargets.orEmpty().keys.none { it in TargetRules.nonOverridableNames }) {
                "Module `${module.name}` target cannot override a built-in target."
            }
            for ((name, target) in module.customTargets.orEmpty()) {
                TargetRules.validateName(name)
                target.dependencies?.forEach(TargetRules::validateName)
            }
            verifyTargetCycles(module.customTargets.orEmpty())
        }
    }

    private fun verifyTargetCycles(targets: Map<String, CustomTarget>) {
        val visiting = mutableSetOf<String>()
        val visited = mutableSetOf<String>()
        fun visit(name: String, path: List<String>) {
            if (name in visiting) {
                val cycle = path.dropWhile { it != name } + name
                error("Circular target dependency: ${cycle.joinToString(" -> ")}.")
            }
            if (!visited.add(name)) return
            visiting += name
            targets[name]?.dependencies
                ?.filter { it in targets }
                ?.forEach { visit(it, path + it) }
            visiting -= name
        }
        targets.keys.forEach { visit(it, listOf(it)) }
    }

    /**
     * Two passes: module paths may use project variables (`${LABS_DIR}/lab5`), so modules first
     * inherit the plain project variables. Only then can `vars` read module paths safely.
     */
    fun fillModuleVariables() {
        val modules = dependencies.values + applications.values

        val early = Variables(name).also { it["PROJECT_NAME"] = name } + variables
        modules.forEach { it.inheritVariables(early) }

        val full = vars
        for (module in modules) {
            module.userVariables?.let { full.checkConflicts(it) }
            module.inheritVariables(full)
        }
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
            val modulePath = resolveProjectPath(module.path, "Module directory")

            Files.createDirectories(modulePath)
            Files.writeString(modulePath.resolve("Makefile"), makefileContent)

            val paths = module.getModulePaths()

            makeFolderIfNotExists(modulePath.resolve(paths.getRelativeSrcDir()))
            makeFolderIfNotExists(modulePath.resolve(paths.getRelativeIncDir()))
            writeModuleFiles(module, modulePath)
        }
        GeneratedFilesWriter.write(this)
        DoxygenWriter.write(this)
        CompileCommandsWriter.write(this)

        Files.writeString(root.resolve("Makefile"), ProjectMakefileGen(this).generateMakefile())
    }

    private fun writeModuleFiles(module: BuildModule, moduleRoot: Path) {
        module.generatedFiles.orEmpty().forEach { file ->
            val path = resolvePathInside(moduleRoot, module.vars.expand(file.path), "Module file")
            path.parent?.let(Files::createDirectories)
            file.content?.let { Files.writeString(path, module.vars.expand(it)) }
            require(Files.isRegularFile(path)) {
                "Module file `${file.path}` does not exist in `${module.path}`."
            }
            if (file.executable) {
                require(path.toFile().setExecutable(true, false)) {
                    "Could not make module file `${path}` executable."
                }
            }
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

    private fun dependencyNotFoundError(dependency: String, module: BuildModule): Nothing {
        error("Dependency `$dependency` required by module `${module.path}` does not exist in project `${this.name}`.")
    }

    fun store() {
        if (targets?.isEmpty() == true) targets = null
        getModules().forEach { module ->
            if (module.customTargets?.isEmpty() == true) module.customTargets = null
        }
        val projectFile = rootDirectory.resolve(FILE_NAME)
        val projectContent = toToml()
        Files.writeString(projectFile, projectContent)
    }

    fun delete() {
        val projectFile = rootDirectory.resolve(FILE_NAME)
        if (Files.exists(projectFile)) {
            Files.delete(projectFile)
        }
    }

    companion object {
        const val CURRENT_CONFIG_VERSION = 1
        private const val FILE_NAME = "embuild.toml"
        private var searchPath: Path? = null

        fun setSearchPath(path: Path?) {
            searchPath = path?.toAbsolutePath()?.normalize()
        }

        fun exists(): Boolean = findRoot() != null

        fun findRoot(start: Path = searchPath ?: Path.of("").toAbsolutePath()): Path? {
            var current = start.toAbsolutePath().normalize()
            if (Files.isRegularFile(current)) current = current.parent ?: return null
            while (true) {
                if (Files.isRegularFile(current.resolve(FILE_NAME))) return current
                val parent = current.parent ?: return null
                if (parent == current) return null
                current = parent
            }
        }

        fun load(): Project? {
            val root = findRoot() ?: return null
            val projectFile = root.resolve(FILE_NAME)
            if (!Files.exists(projectFile)) return null

            val project: Project = Files.readString(projectFile).fromTomlStr()
            project.rootDirectory = root
            require(project.configVersion <= CURRENT_CONFIG_VERSION) {
                "Project configuration version ${project.configVersion} is newer than supported version $CURRENT_CONFIG_VERSION."
            }
            return project
        }
    }
}
