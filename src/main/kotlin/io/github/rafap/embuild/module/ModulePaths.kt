package io.github.rafap.embuild.module

import kotlinx.serialization.Serializable

@Serializable
data class ModulePaths(val rootDir: String) {
    init {
        require(rootDir.isNotBlank()) { "rootDir must not be blank." }
    }

    private val root: String get() = rootDir.trimEnd('/') + "/"

    // Computed getters: no backing field, so they are not serialized.
    fun getBuildDir(): String = "${root}build"
    fun getRelativeBuildDir(): String = "build"
    fun getSrcDir(): String = "${root}src"
    fun getRelativeSrcDir(): String = "src"
    fun getIncDir(): String = "${root}inc"
    fun getRelativeIncDir(): String = "inc"
    fun getMakefilePath(): String = "${root}Makefile"
    fun getRelativeMakefilePath(): String = "Makefile"

}