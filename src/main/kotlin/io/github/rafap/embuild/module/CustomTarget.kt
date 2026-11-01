package io.github.rafap.embuild.module

import kotlinx.serialization.Serializable

@Serializable
data class CustomTarget(
    val dependencies: List<String> = emptyList(),
    val commands: List<String> = emptyList(),
    val description: String? = null,
    val usage: String? = null,
)
