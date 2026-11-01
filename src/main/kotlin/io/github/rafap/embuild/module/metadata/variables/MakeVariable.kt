package io.github.rafap.embuild.module.metadata.variables

import io.github.rafap.embuild.module.metadata.MakeNamed

data class MakeVariable(
    override val name: String,
    val defaultValue: String,
    override val description: String? = null,
    val references: Set<String> = emptySet(),
) : MakeNamed {
    fun ref() = $$"$($$name)"
}