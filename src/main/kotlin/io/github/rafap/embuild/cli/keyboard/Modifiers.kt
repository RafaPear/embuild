package io.github.rafap.embuild.cli.keyboard

/** Modificadores associados a uma tecla. */
data class Modifiers(
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
)