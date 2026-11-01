package io.github.rafap.embuild.core.cmds

import io.github.rafap.embuild.core.project.Project
import io.github.rafap.embuild.utils.getRelativePath
import java.nio.file.Files
import java.nio.file.Path

/** Writes `compile_commands.json` for editor tooling. */
internal object CompileCommandsWriter {

    fun write(project: Project) {
        val config = project.compileCommands ?: return
        val entries = project.getModules().flatMap { module ->
            val sourceDirectory = project.root.resolve(module.path)
                .resolve(module.getModulePaths().getRelativeSrcDir()).normalize()
            if (!Files.isDirectory(sourceDirectory)) return@flatMap emptyList()

            Files.walk(sourceDirectory).use { files ->
                files.filter { it.toString().matches(Regex(""".*\.(c|cc|cpp|cxx)$""")) }
                    .map { source ->
                        val output = project.root.resolve(module.path)
                            .resolve(module.getModulePaths().getRelativeBuildDir())
                            .resolve("${source.fileName.toString().substringBeforeLast('.')}.o")
                        val includes = buildList {
                            add(module.getModulePaths().getRelativeIncDir())
                            module.dependencies.mapNotNull(project::getModule).forEach {
                                add(
                                    Path.of(getRelativePath(module.path, it.path))
                                        .resolve(it.getModulePaths().getRelativeIncDir()).toString()
                                )
                            }
                        }.joinToString(" ") { "-I$it" }
                        val compiler = if (source.toString().endsWith(".c")) module.cc else
                            (module.vars.resolve("CXX")?.singleOrNull() ?: module.cc)
                        val command = listOf(compiler)
                            .plus(includes)
                            .plus(module.cflags)
                            .plus(listOf("-c", source.toString(), "-o", output.toString()))
                            .joinToString(" ")
                        """{"directory":"${
                            jsonEscape(
                                Path.of(module.path).toAbsolutePath().toString()
                            )
                        }","file":"${
                            jsonEscape(
                                source.toAbsolutePath().toString()
                            )
                        }","command":"${jsonEscape(command)}"}"""
                    }
                    .toList()
            }
        }
        val output = project.root.resolve(project.projectVariables.expand(config.output)).normalize()
        output.parent?.let(Files::createDirectories)
        Files.writeString(output, entries.joinToString(prefix = "[\n", postfix = "\n]\n", separator = ",\n"))
    }

    private fun jsonEscape(value: String): String = buildString {
        value.forEach { character ->
            when (character) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(character)
            }
        }
    }
}
