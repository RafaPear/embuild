package io.github.rafap.embuild.cli.ui.textinput

import com.github.ajalt.mordant.animation.animation
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.rendering.TextStyles.dim
import com.github.ajalt.mordant.rendering.TextStyles.inverse
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.terminal.prompt
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text
import io.github.rafap.embuild.cli.keyboard.Key
import io.github.rafap.embuild.cli.keyboard.KeyReader.Companion.read
import io.github.rafap.embuild.cli.keyboard.Modifiers
import io.github.rafap.embuild.cli.ui.GoBackException
import io.github.rafap.embuild.cli.ui.Messages
import io.github.rafap.embuild.cli.ui.Messages.Companion.errorIfNull
import io.github.rafap.embuild.cli.ui.UiElement

class TextPrompt(
    terminal: Terminal,
    private val message: String,
    private val default: String? = null,
    private val allowEmpty: Boolean = false,
    private val validate: (String) -> String? = { null },
) : UiElement<String>(terminal) {

    private val messages = Messages(terminal)

    init {
        require(default == null || default.isNotBlank()) { "default must not be blank." }
        default?.let { d ->
            validate(d)?.let { problem ->
                throw IllegalArgumentException("default `$d` is not valid: $problem")
            }
        }
    }

    /** Returns the final value, or an error message if [raw] is not acceptable. */
    private fun check(raw: String): Pair<String?, String?> {
        val value = raw.trim()
        return when {
            value.isEmpty() && default != null -> default to null
            value.isEmpty() && allowEmpty -> "" to null
            value.isEmpty() -> null to "A value is required."
            else -> validate(value)?.let { null to it } ?: (value to null)
        }
    }

    private fun render(state: TextInputState): Panel {
        val showDefault = state.text.isEmpty() && default != null
        val plain = if (showDefault) default else state.text
        val width = maxOf(40, message.length + 4, plain.length + 5)

        // The cursor is drawn as an inverted character (or a space at the end).
        val input = if (showDefault) {
            dim("❯ $plain".padEnd(width))
        } else {
            val before = state.text.substring(0, state.cursor)
            val at = state.text.getOrNull(state.cursor)?.toString() ?: " "
            val after = state.text.drop(state.cursor + 1)
            val used = 2 + state.text.length + if (state.cursor == state.text.length) 1 else 0
            cyan("❯ $before") + inverse(at) + cyan(after) + " ".repeat((width - used).coerceAtLeast(0))
        }

        val body = input + "\n" + (state.error?.let { yellow("! $it") } ?: "")

        return Panel(
            content = Text(body),
            title = Text(bold(message)),
            bottomTitle = Text(dim("Enter · Esc")),
            expand = false,
        )
    }

    override fun renderInteractive(): String? {
        var state = TextInputState()
        var defaultApplied = false
        var result: String? = null

        val animation = terminal.animation<TextInputState> { render(it) }
        var goBack = false

        try {
            animation.update(state)

            // The handler returns true to stop. Never exit the process in here.
            terminal.read { key ->
                val modifiers = key.modifiers

                val isTyping = key is Key.Printable &&
                        key.modifiers == Modifiers()

                if (!defaultApplied && default != null && !isTyping) {
                    state = state.copy(
                        text = default,
                        cursor = default.length,
                    )
                    defaultApplied = true
                }

                when (key) {
                    is Key.Cancel -> return@read true
                    is Key.Escape if !modifiers.ctrl -> {
                        goBack = true
                        return@read true
                    }

                    is Key.Enter if !modifiers.ctrl -> {
                        val (value, error) = check(state.text)

                        if (value != null) {
                            result = value
                            return@read true
                        }

                        state = state.copy(error = error)
                    }

                    is Key.Left if modifiers.shift ->
                        state = state.skipToPreviousWord()

                    is Key.Right if modifiers.shift ->
                        state = state.skipToNextWord()

                    is Key.Left -> state = state.moveLeft()
                    is Key.Right -> state = state.moveRight()
                    is Key.Home -> state = state.moveHome()
                    is Key.End -> state = state.moveEnd()
                    is Key.Backspace if modifiers.shift ->
                        state = state.deletePreviousWord()

                    is Key.Backspace -> state = state.backspace()
                    is Key.Printable if key.char == 'a' &&
                            modifiers.ctrl ->
                        state = state.moveHome()

                    is Key.Printable if key.char == 'e' &&
                            modifiers.ctrl ->
                        state = state.moveEnd()

                    is Key.Printable if key.char == 'u' &&
                            modifiers.ctrl ->
                        state = state.deleteToStart()

                    is Key.Printable if key.char == 'k' &&
                            modifiers.ctrl ->
                        state = state.deleteToEnd()

                    is Key.Printable if key.char == 'w' &&
                            modifiers.ctrl ->
                        state = state.deletePreviousWord()

                    is Key.Printable if !modifiers.ctrl -> {
                        state = if (!defaultApplied && default != null) {
                            TextInputState(
                                text = key.char.toString(),
                                cursor = 1,
                            )
                        } else {
                            state.insert(key.char)
                        }

                        defaultApplied = true
                    }

                    else -> return@read false
                }

                animation.update(state)
                false
            }
        } finally {
            animation.clear() // erases the box from the terminal
        }

        if (goBack) throw GoBackException()

        return result
    }

    // `prompt` reads plain lines, so it also works with pipes.
    override fun renderNonInteractive(): String? {
        while (true) {
            val answer = terminal.prompt(
                prompt = message,
                default = default,
                showDefault = default != null,
            ) ?: return null // stdin closed

            val (value, error) = check(answer)
            if (value != null) return value
            messages.warn(error!!)
        }
    }

    companion object {
        fun Terminal.ask(
            message: String,
            default: String? = null,
            allowEmpty: Boolean = false,
            validate: (String) -> String? = { null },
        ): String =
            TextPrompt(this, message, default, allowEmpty, validate).show()
                .errorIfNull("Operation cancelled by user.")
    }
}
