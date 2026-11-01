package io.github.rafap.embuild.cli.ui

import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.terminal.prompt

class Confirmation(
    terminal: Terminal,
    private val message: String,
    private val default: Boolean = false,
) : UiElement<Boolean>(terminal) {
    override fun renderInteractive(): Boolean =
        OptionPane(
            terminal = terminal,
            title = message,
            options = listOf("Yes" to true, "No" to false),
            initialIndex = if (default) 0 else 1,
            letterShortcuts = true,
        ).show() ?: throw GoBackException()

    override fun renderNonInteractive(): Boolean {
        val suffix = if (default) "Y/n" else "y/N"
        terminal.println("$message [$suffix]")
        val answer = terminal.prompt(prompt = "> ", default = if (default) "y" else "n") ?: return default
        return when (answer.trim().lowercase()) {
            "y", "yes" -> true
            "n", "no" -> false
            else -> default
        }
    }

    companion object {
        fun Terminal.confirm(message: String, default: Boolean = false): Boolean =
            Confirmation(this, message, default).show() ?: default
    }
}
