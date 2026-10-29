package io.github.rafap.embuild.module

import kotlinx.serialization.Serializable

@Serializable
data class StaticLibrary(
    override val path: String,
    override val cc: String,
    override val cflags: List<String> = emptyList(),
    override val dependencies: List<String> = emptyList(),
) : BuildModule()

