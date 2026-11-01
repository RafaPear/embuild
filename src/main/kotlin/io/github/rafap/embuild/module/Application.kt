package io.github.rafap.embuild.module

import com.akuleshov7.ktoml.annotations.TomlComments
import io.github.rafap.embuild.module.metadata.variables.StringOrListSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Application(
    @SerialName("path") override val internalPath: String,
    @TomlComments(lines = ["Compiler command or project variable reference."])
    @SerialName("cc") override var internalCc: String,

    @SerialName("cflags")
    @TomlComments(lines = ["Compiler flags for this application."])
    @Serializable(with = StringOrListSerializer::class)
    override var internalCflags: List<String> = emptyList(),

    @SerialName("dependencies")
    @Serializable(with = StringOrListSerializer::class)
    override val internalDependencies: List<String> = emptyList(),

    @SerialName("ldflags")
    @TomlComments(lines = ["Linker flags for this application."])
    @Serializable(with = StringOrListSerializer::class)
    private var internalLdflags: List<String> = emptyList(),
) : BuildModule() {
    val ldflags: List<String> get() = internalLdflags.map { vars.expand(it) }

    fun useVariableAsLdflags(variable: String = "LDFLAGS") {
        internalLdflags = listOf($$"${$$variable}")
    }
}