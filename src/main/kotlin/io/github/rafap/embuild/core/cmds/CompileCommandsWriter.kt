package io.github.rafap.embuild.core.cmds

import io.github.rafap.embuild.core.Project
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
                files.filter { it.fileName.toString().endsWith(".c") }
                    .map { source ->
                        val output = project.root.resolve(module.path)
                            .resolve(module.getModulePaths().getRelativeBuildDir())
                            .resolve("${source.fileName.toString().substringBeforeLast('.')}.o")
                        val includes = buildList {
                            add("-I${module.getModulePaths().getRelativeIncDir()}")
                            module.dependencies.mapNotNull(project::getModule).forEach {
                                add(
                                    "-I" + Path.of(getRelativePath(module.path, it.path))
                                        .resolve(it.getModulePaths().getRelativeIncDir()).toString()
                                )
                            }
                        }
                        val compiler = module.cc
                        val command = buildString {
                            append(compiler)
                            includes.forEach { append(' ').append(shellQuote(it)) }
                            module.cflags.forEach { append(' ').append(it) }
                            append(" -c ").append(shellQuote(source.toString()))
                            append(" -o ").append(shellQuote(output.toString()))
                        }
                        """{"directory":"${
                            jsonEscape(
                                project.root.resolve(module.path).toAbsolutePath().normalize().toString()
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
        val output = project.resolveProjectPath(config.output, "Compilation database output")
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

    private fun shellQuote(value: String): String {
        if (value.isNotEmpty() && value.all { it.isLetterOrDigit() || it in "_@%+=:,./-" }) return value
        return "'${value.replace("'", "'\\''")}'"
    }
}
