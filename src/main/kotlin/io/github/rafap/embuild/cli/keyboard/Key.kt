package io.github.rafap.embuild.cli.keyboard

/** Teclas já normalizadas, para os widgets não dependerem dos nomes do Mordant. */
sealed interface Key {
    val modifiers: Modifiers

    data class Printable(
        val char: Char,
        override val modifiers: Modifiers = Modifiers(),
    ) : Key

    data class Enter(
        override val modifiers: Modifiers = Modifiers(),
    ) : Key

    data class Escape(
        override val modifiers: Modifiers = Modifiers(),
    ) : Key

    data class Backspace(
        override val modifiers: Modifiers = Modifiers(),
    ) : Key

    data class Up(
        override val modifiers: Modifiers = Modifiers(),
    ) : Key

    data class Down(
        override val modifiers: Modifiers = Modifiers(),
    ) : Key

    data class Left(
        override val modifiers: Modifiers = Modifiers(),
    ) : Key

    data class Right(
        override val modifiers: Modifiers = Modifiers(),
    ) : Key

    data class Home(
        override val modifiers: Modifiers = Modifiers(),
    ) : Key

    data class End(
        override val modifiers: Modifiers = Modifiers(),
    ) : Key

    /** Esc ou Ctrl+C. */
    data class Cancel(
        override val modifiers: Modifiers = Modifiers(ctrl = true),
    ) : Key
}