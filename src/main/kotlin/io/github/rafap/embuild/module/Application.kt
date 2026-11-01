package io.github.rafap.embuild.module

import io.github.rafap.embuild.module.metadata.variables.StringOrListSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Application(
    @SerialName("path") override val internalPath: String,
    @SerialName("cc") override var internalCc: String,

    @SerialName("cflags")
    @Serializable(with = StringOrListSerializer::class)
    override val internalCflags: List<String> = emptyList(),

    @SerialName("dependencies")
    @Serializable(with = StringOrListSerializer::class)
    override val internalDependencies: List<String> = emptyList(),

    @SerialName("ldflags")
    @Serializable(with = StringOrListSerializer::class)
    private val internalLdflags: List<String> = emptyList(),
) : BuildModule() {
    val ldflags: List<String> get() = internalLdflags.map { vars.expand(it) }
}