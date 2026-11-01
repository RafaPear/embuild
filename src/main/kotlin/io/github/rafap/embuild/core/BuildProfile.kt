package io.github.rafap.embuild.core

import com.akuleshov7.ktoml.annotations.TomlComments
import io.github.rafap.embuild.module.metadata.variables.StringOrListSerializer
import kotlinx.serialization.Serializable

@Serializable
data class BuildProfile(
    @TomlComments(lines = ["Variable overrides passed to the build when this profile is selected."])
    @Serializable(with = StringOrListSerializer::class)
    val variables: List<String> = emptyList(),
) {
    fun asMap(): Map<String, String> = variables.mapNotNull { entry ->
        entry.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] }
    }.toMap()
}
