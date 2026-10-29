package io.github.rafap.embuild.module.metadata

data class MakeTarget(
    override val name: String,
    override val description: String? = null,
    val usage: String? = null,
    /** Names of the modules referenced (`@module`) in description/usage. */
    val references: Set<String> = emptySet(),
) : MakeNamed

