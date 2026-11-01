package io.github.rafap.embuild.core.cmds

import kotlinx.serialization.Serializable

@Serializable
data class CompileCommandsConfig(
    val output: String = "compile_commands.json",
)
