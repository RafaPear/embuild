package io.github.rafap.embuild.core

import kotlinx.serialization.json.Json

object JsonOutput {
    private val json = Json { prettyPrint = true }

    fun encode(value: Any): String = when (value) {
        is ProjectSummary -> json.encodeToString(value)
        else -> error("Unsupported JSON output type: ${value::class.simpleName}")
    }
}

@kotlinx.serialization.Serializable
data class ProjectSummary(
    val name: String,
    val activeProfile: String?,
    val profiles: List<String>,
    val variables: Map<String, String>,
    val targets: List<String>,
    val files: List<String>,
    val modules: List<ModuleSummary>,
)

@kotlinx.serialization.Serializable
data class ModuleSummary(
    val name: String,
    val path: String,
    val compiler: String,
    val dependencies: List<String>,
    val cflags: List<String>,
    val linkerFlags: List<String> = emptyList(),
    val files: List<String> = emptyList(),
)
