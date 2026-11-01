package io.github.rafap.embuild.module

import io.github.rafap.embuild.module.metadata.variables.StringOrListSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StaticLibrary(
    @SerialName("path") override val internalPath: String,
    @SerialName("cc") override var internalCc: String,

    @SerialName("cflags")
    @Serializable(with = StringOrListSerializer::class)
    override val internalCflags: List<String> = emptyList(),

    @SerialName("dependencies")
    @Serializable(with = StringOrListSerializer::class)
    override val internalDependencies: List<String> = emptyList(),
) : BuildModule()
