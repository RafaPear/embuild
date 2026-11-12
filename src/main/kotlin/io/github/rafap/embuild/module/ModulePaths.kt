package io.github.rafap.embuild.module

import kotlinx.serialization.Serializable

@Serializable
data class ModulePaths(private val rootDir: String) {
    init {
        require(rootDir.isNotBlank()) { "rootDir must not be blank." }
    }

    val root: String get() = rootDir.trimEnd('/') + "/"

    // Computed getters: no backing field, so they are not serialized.
    fun getBuildDir(): String = "${root}build"
    fun getRelativeBuildDir(): String = "build"
    fun getSrcDir(): String = "${root}src"
    fun getRelativeSrcDir(): String = "src"
    fun getIncDir(): String = "${root}inc"
    fun getRelativeIncDir(): String = "inc"
    fun getMakefilePath(): String = "${root}Makefile"
    fun getRelativeMakefilePath(): String = "Makefile"

    // Returns the relative path needed to reach the project root from this module's rootDir.
    fun getRelativeToProject(): String {
        val segments = mutableListOf<String>()

        for (segment in rootDir.split('/', '\\')) {
            when (segment) {
                "", "." -> Unit
                ".." -> {
                    require(segments.isNotEmpty()) {
                        "Module root cannot escape the project root."
                    }
                    segments.removeAt(segments.lastIndex)
                }

                else -> segments.add(segment)
            }
        }

        return List(segments.size) { ".." }
            .joinToString("/")
            .ifEmpty { "." }
    }
}