package io.github.rafap.embuild.cli.ui

import com.github.ajalt.mordant.animation.animation
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.rendering.TextStyles.dim
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.terminal.prompt
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text
import io.github.rafap.embuild.cli.keyboard.Key
import io.github.rafap.embuild.cli.keyboard.KeyReader.Companion.read
import io.github.rafap.embuild.cli.keyboard.Modifiers
import io.github.rafap.embuild.cli.ui.Messages.Companion.errorIfNull

/**
 * A panel that lets the user pick one of [options].
 *
 * - Interactive terminals: arrows / j,k to move, 1-9 to jump, Enter to select.
 * - With [letterShortcuts], pressing the first letter of an option selects and confirms it.
 * - Otherwise (pipes, CI): numbered list and a prompt.
 *
 * [show] returns `null` if the user cancels (Esc, q, Ctrl+C) or input is closed.
 */
class OptionPane<T>(
    terminal: Terminal,
    private val title: String,
    private val options: List<Pair<String, T>>,
    private val initialIndex: Int = 0,
    private val letterShortcuts: Boolean = false,
) : UiElement<T>(terminal) {

    init {
        require(options.isNotEmpty()) { "options must not be empty." }
        require(initialIndex in options.indices) { "initialIndex is out of range." }
    }

    private fun render(selected: Int?, hint: String): Panel {
        val lines = options.mapIndexed { index, (label, _) ->
            val line = "${index + 1}. $label"
            if (index == selected) cyan(bold("❯ $line")) else "  $line"
        }

        // The footer needs a space on each side, so reserve hint + 2.
        val content = lines.joinToString("\n") + "\n" + " ".repeat(hint.length + 2)

        return Panel(
            content = Text(content),
            title = Text(bold(title)),
            bottomTitle = Text(dim(hint)),
            expand = false,
        )
    }

    override fun renderInteractive(): T? {
        if (options.size == 1) {
            // No need to show a menu if there's only one option.
            return options[0].second
        }

        var selected = initialIndex
        var cancelled = false
        var goBack = false

        val hint = if (letterShortcuts) {
            val letters = options.joinToString("/") { it.first.first().lowercase() }
            "↑/↓ · Enter · $letters · Esc"
        } else {
            "↑/↓ move · Enter select · Esc cancel"
        }

        val animation = terminal.animation<Int> { render(it, hint) }

        try {
            animation.update(selected)

            // Never exit the process in here: the raw mode must be closed first.
            terminal.read { key ->
                val modifiers = key.modifiers

                when (key) {
                    is Key.Cancel -> {
                        cancelled = true
                        return@read true
                    }

                    is Key.Escape if !modifiers.ctrl -> {
                        goBack = true
                        return@read true
                    }

                    is Key.Backspace if modifiers == Modifiers() -> {
                        goBack = true
                        return@read true
                    }

                    is Key.Enter if modifiers == Modifiers() ->
                        return@read true

                    is Key.Up if modifiers == Modifiers() ->
                        selected = (selected - 1 + options.size) % options.size

                    is Key.Down if modifiers == Modifiers() ->
                        selected = (selected + 1) % options.size

                    is Key.Home if modifiers == Modifiers() ->
                        selected = 0

                    is Key.End if modifiers == Modifiers() ->
                        selected = options.lastIndex

                    is Key.Printable if modifiers == Modifiers() -> {
                        val letterMatch = if (letterShortcuts) {
                            options.indexOfFirst {
                                it.first.startsWith(key.char, ignoreCase = true)
                            }
                        } else {
                            -1
                        }

                        when {
                            letterMatch >= 0 -> {
                                selected = letterMatch
                                return@read true
                            }

                            key.char == 'k' ->
                                selected = (selected - 1 + options.size) % options.size

                            key.char == 'j' ->
                                selected = (selected + 1) % options.size

                            key.char == 'q' -> {
                                cancelled = true
                                return@read true
                            }

                            key.char in '1'..'9' && key.char - '1' < options.size ->
                                selected = key.char - '1'

                            else -> return@read false
                        }
                    }

                    else -> return@read false
                }

                animation.update(selected)
                false
            }
        } finally {
            animation.clear()
        }

        if (goBack) throw GoBackException() // The raw mode is closed here. The caller decides what to do with this.

        // The raw mode is closed here. The caller decides what to do with null.
        return if (cancelled) null else options[selected].second
    }

    override fun renderNonInteractive(): T? {
        if (options.size == 1) {
            // No need to show a menu if there's only one option.
            return options[0].second
        }
        terminal.println(render(selected = null, hint = "type a number"))

        val answer = terminal.prompt(
            prompt = "Choose an option",
            default = (initialIndex + 1).toString(),
            choices = options.indices.map { (it + 1).toString() },
        ) ?: return null // stdin closed

        return options[answer.toInt() - 1].second
    }

    companion object {
        /** Lists: `terminal.choose("Compiler", listOf("gcc", "clang"))`. */
        fun <T> Terminal.choose(
            title: String,
            options: List<T>,
            initialIndex: Int = 0,
            label: (T) -> String = { it.toString() },
        ): T =
            chooseLabeled(title, options.map { label(it) to it }, initialIndex)

        /** Pre-labelled options: `terminal.chooseLabeled("Action", listOf("Add" to a, "Remove" to b))`. */
        fun <T> Terminal.chooseLabeled(
            title: String,
            options: List<Pair<String, T>>,
            initialIndex: Int = 0,
        ): T =
            OptionPane(this, title, options, initialIndex)
                .show()
                .errorIfNull("Operation cancelled by user.")

        fun <T> Terminal.chooseOrNull(
            title: String,
            options: List<T>,
            initialIndex: Int = 0,
            label: (T) -> String = { it.toString() },
        ): T? =
            OptionPane(this, title, options.map { label(it) to it }, initialIndex).show()

        /** Yes/no question. Press `y` or `n` (or use the arrows and Enter). */
        fun Terminal.askYesNo(message: String, default: Boolean = true): Boolean =
            OptionPane(
                terminal = this,
                title = message,
                options = listOf("Yes" to true, "No" to false),
                initialIndex = if (default) 0 else 1,
                letterShortcuts = true,
            ).show().errorIfNull("Operation cancelled by user.")
    }
}
