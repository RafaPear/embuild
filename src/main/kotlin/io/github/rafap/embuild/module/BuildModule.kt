package io.github.rafap.embuild.module

import io.github.rafap.embuild.module.metadata.MakeMetadata
import io.github.rafap.embuild.module.metadata.MakeMetadataParser
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
sealed class BuildModule {
    abstract val path: String
    abstract val cc: String
    abstract val cflags: List<String>
    abstract val dependencies: List<String> // module names

    val name: String get() = path.substringAfterLast('/')

    fun getModulePaths(): ModulePaths = ModulePaths(path)


    fun getMetadata(knownModules: Set<String>): MakeMetadata {
        val makefile = File(getModulePaths().getMakefilePath())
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

