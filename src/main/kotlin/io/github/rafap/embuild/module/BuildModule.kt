package io.github.rafap.embuild.module

import io.github.rafap.embuild.core.files.GeneratedFile
import io.github.rafap.embuild.module.metadata.MakeMetadata
import io.github.rafap.embuild.module.metadata.MakeMetadataParser
import io.github.rafap.embuild.module.metadata.variables.Variables
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.nio.file.Path

@Serializable
sealed class BuildModule {
    protected abstract val internalPath: String
    protected abstract var internalCc: String
    protected abstract var internalCflags: List<String>
    protected abstract val internalDependencies: List<String>

    /** User-defined variables from the TOML. */
    @SerialName("variables")
    var userVariables: Variables? = null

    @SerialName("targets")
    var customTargets: MutableMap<String, CustomTarget>? = null

    @SerialName("files")
    var generatedFiles: MutableList<GeneratedFile>? = null

    /** Variables inherited from the project. Runtime only, never written to the TOML. */
    @Transient
    private var inherited: Variables = Variables(name = "<inherited>")

    fun inheritVariables(parent: Variables) {
        inherited = parent
    }

    /**
     * Path with project/user variables expanded. Built-ins are NOT available here,
     * because they are derived from the path itself.
     */
    val path: String
        get() = resolvePath()

    val name: String
        get() = path.substringAfterLast('/')

    /** Built-ins, then project, then module variables (later ones win). */
    val vars: Variables
        get() = builtins(resolvePath()) + inherited + (userVariables ?: emptyUserVars())

    // Fixed name on purpose: using `name` here would recurse (name -> path -> resolvePath).
    private fun emptyUserVars() = Variables("user variables")

    private fun resolvePath(): String =
        (inherited + (userVariables ?: emptyUserVars())).expand(internalPath)

    private fun builtins(modulePath: String): Variables {
        val moduleName = modulePath.substringAfterLast('/')
        val paths = ModulePaths(modulePath)

        return Variables("built-ins of $moduleName").apply {
            this["MODULE_NAME"] = moduleName
            this["MODULE_PATH"] = modulePath
            this["BUILD_DIR"] = paths.getRelativeBuildDir()
            this["SRC_DIR"] = paths.getRelativeSrcDir()
            this["INC_DIR"] = paths.getRelativeIncDir()
            this["PROJECT_ROOT"] = paths.getRelativeToProject()
        }
    }

    val cc: String get() = vars.expand(internalCc)

    fun useVariableAsCompiler(variable: String = "CC") {
        internalCc = $$"${$$variable}"
    }

    fun useVariableAsCflags(variable: String = "CFLAGS") {
        internalCflags = listOf($$"${$$variable}")
    }

    /** Each entry is expanded, then split on whitespace, so `${CFLAGS}` becomes several flags. */
    val cflags: List<String>
        get() = internalCflags.flatMap { splitWords(vars.expand(it)) }

    val dependencies: List<String>
        get() = internalDependencies.flatMap { splitWords(vars.expand(it)) }

    private fun splitWords(text: String): List<String> {
        val words = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0        // parênteses abertos
        var quote: Char? = null

        fun flush() {
            if (current.isNotEmpty()) {
                words += current.toString()
                current.clear()
            }
        }

        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quote != null -> {
                    current.append(c)
                    if (c == '\\' && quote == '"' && i + 1 < text.length) {
                        current.append(text[++i])   // carácter escapado dentro de "..."
                    } else if (c == quote) {
                        quote = null
                    }
                }

                c == '\'' || c == '"' -> {
                    quote = c; current.append(c)
                }

                c == '(' -> {
                    depth++; current.append(c)
                }

                c == ')' -> {
                    if (depth > 0) depth--; current.append(c)
                }

                c.isWhitespace() && depth == 0 -> flush()
                else -> current.append(c)
            }
            i++
        }
        flush()
        return words
    }

    fun addVariable(key: String, value: String) {
        val variables = userVariables ?: emptyUserVars()
        variables[key] = value
        userVariables = variables
    }

    fun check() {
        userVariables?.let { builtins(resolvePath()).checkConflicts(it) }
        vars.verify()
    }

    fun getModulePaths(): ModulePaths = ModulePaths(path)

    fun getMetadata(knownModules: Set<String>, projectRoot: Path = Path.of("").toAbsolutePath()): MakeMetadata {
        val makefile = projectRoot.resolve(getModulePaths().getMakefilePath()).toFile()
        if (!makefile.isFile) return MakeMetadata.EMPTY

        return MakeMetadataParser.parse(makefile.readText(), knownModules)
    }

    fun display() {
        println("Module: $path")
        println("Compiler: $cc")
        println("CFLAGS: ${cflags.joinToString(" ")}")
        println("Dependencies: ${dependencies.joinToString(", ")}")
    }
}