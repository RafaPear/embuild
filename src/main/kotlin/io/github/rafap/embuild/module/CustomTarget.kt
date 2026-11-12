package io.github.rafap.embuild.module

import kotlinx.serialization.Serializable

@Serializable
data class CustomTarget(
    val dependencies: List<String>? = null,
    val commands: List<String>? = null,
    val description: String? = null,
    val usage: String? = null,
    val phony: Boolean? = null,
)
