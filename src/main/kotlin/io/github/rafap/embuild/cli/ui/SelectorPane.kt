package io.github.rafap.embuild.cli.ui

import com.github.ajalt.mordant.animation.animation
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.rendering.TextStyles.dim
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.terminal.prompt
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text
import io.github.rafap.embuild.cli.keyboard.Key
import io.github.rafap.embuild.cli.keyboard.KeyReader.Companion.read
import io.github.rafap.embuild.cli.keyboard.Modifiers

/**
 * A panel that lets the user tick any number of [options].
 *
 * - Interactive: arrows / j,k move, Space toggles, `a` toggles all, Enter confirms.
 * - Otherwise (pipes, CI): numbered list and a prompt such as `1,3` or `2-4`.
 *
 * [show] returns `null` if the user cancels or input is closed. The result keeps
 * the order of [options]. With [min] > 0, Enter is refused until enough are ticked.
 */
class SelectorPane<T>(
    terminal: Terminal,
    private val title: String,
    private val options: List<Pair<String, T>>,
    private val preselected: Set<Int> = emptySet(),
    private val min: Int = 0,
) : UiElement<List<T>>(terminal) {

    private val messages = Messages(terminal)

    private data class State(
        val cursor: Int,
        val checked: Set<Int>,
        val error: String? = null,
    )

    init {
        require(options.isNotEmpty()) { "options must not be empty." }
        require(preselected.all { it in options.indices }) { "preselected is out of range." }
        require(min in 0..options.size) { "min must be between 0 and ${options.size}." }
    }

    private fun render(state: State?, hint: String): Panel {
        val lines = options.mapIndexed { index, (label, _) ->
            val box = if (state != null && index in state.checked) "[x]" else "[ ]"
            val line = "$box ${index + 1}. $label"
            when {
                state == null -> "  $line"
                index == state.cursor -> cyan(bold("❯ $line"))
                else -> "  $line"
            }
        }

        // The footer needs a space on each side, so reserve hint + 2.
        val footer = state?.error?.let { yellow("! $it") } ?: " ".repeat(hint.length + 2)
        val content = lines.joinToString("\n") + "\n" + footer

        return Panel(
            content = Text(content),
            title = Text(bold(title)),
            bottomTitle = Text(dim(hint)),
            expand = false,
        )
    }

    private fun pick(checked: Set<Int>): List<T> =
        checked.sorted().map { options[it].second }

    override fun renderInteractive(): List<T>? {
        var state = State(cursor = 0, checked = preselected)
        var result: List<T>? = null

        val animation = terminal.animation<State> {
            render(it, "↑/↓ · Space toggle · a all · Enter · Esc")
        }
        var goBack = false

        try {
            animation.update(state)

            // Never exit the process in here: the raw mode must be closed first.
            terminal.read { key ->
                val modifiers = key.modifiers

                when {
                    key is Key.Cancel -> return@read true

                    key is Key.Escape && !modifiers.ctrl -> {
                        goBack = true
                        return@read true
                    }

                    key is Key.Enter && modifiers == Modifiers() -> {
                        if (state.checked.size >= min) {
                            result = pick(state.checked)
                            return@read true
                        }

                        state = state.copy(error = "Select at least $min.")
                    }

                    key is Key.Up && modifiers == Modifiers() ->
                        state = state.copy(
                            cursor = (state.cursor - 1 + options.size) % options.size,
                            error = null,
                        )

                    key is Key.Down && modifiers == Modifiers() ->
                        state = state.copy(
                            cursor = (state.cursor + 1) % options.size,
                            error = null,
                        )

                    key is Key.Home && modifiers == Modifiers() ->
                        state = state.copy(cursor = 0, error = null)

                    key is Key.End && modifiers == Modifiers() ->
                        state = state.copy(cursor = options.lastIndex, error = null)

                    key is Key.Printable && modifiers == Modifiers() -> {
                        when (key.char) {
                            ' ' -> state = state.copy(
                                checked = state.checked.toggle(state.cursor),
                                error = null,
                            )

                            'a' -> state = state.copy(
                                checked = if (state.checked.size == options.size) {
                                    emptySet()
                                } else {
                                    options.indices.toSet()
                                },
                                error = null,
                            )

                            'k' -> state = state.copy(
                                cursor = (state.cursor - 1 + options.size) % options.size,
                                error = null,
                            )

                            'j' -> state = state.copy(
                                cursor = (state.cursor + 1) % options.size,
                                error = null,
                            )

                            'q' -> return@read true

                            else -> return@read false
                        }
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

    override fun renderNonInteractive(): List<T>? {
        terminal.println(render(state = null, hint = "e.g. 1,3 or 2-4"))

        while (true) {
            val answer = terminal.prompt(
                prompt = "Choose options",
                default = preselected.sorted().joinToString(",") { (it + 1).toString() }
                    .ifEmpty { null },
                showDefault = preselected.isNotEmpty(),
            ) ?: return null // stdin closed

            val indices = parseIndices(answer)
            when {
                indices == null -> messages.warn("Use numbers from 1 to ${options.size}, e.g. `1,3` or `2-4`.")
                indices.size < min -> messages.warn("Select at least $min.")
                else -> return pick(indices)
            }
        }
    }

    /** Parses `1,3` and `2-4` (1-based). Returns null if anything is invalid. Empty means none. */
    private fun parseIndices(raw: String): Set<Int>? {
        val result = mutableSetOf<Int>()
        for (part in raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
            val range = part.split('-').map { it.trim().toIntOrNull() ?: return null }
            val (from, to) = when (range.size) {
                1 -> range[0] to range[0]
                2 -> range[0] to range[1]
                else -> return null
            }
            if (from < 1 || to > options.size || from > to) return null
            (from..to).forEach { result += it - 1 }
        }
        return result
    }

    private fun Set<Int>.toggle(index: Int): Set<Int> =
        if (index in this) this - index else this + index

    companion object {

        /** Lists: `terminal.selectMany("Modules", project.getModules()) { it.name }`. */
        fun <T> Terminal.selectMany(
            title: String,
            options: List<T>,
            preselected: Set<Int> = emptySet(),
            min: Int = 0,
            label: (T) -> String = { it.toString() },
        ): List<T> =
            selectManyLabeled(title, options.map { label(it) to it }, preselected, min)

        fun <T> Terminal.selectManyLabeled(
            title: String,
            options: List<Pair<String, T>>,
            preselected: Set<Int> = emptySet(),
            min: Int = 0,
        ): List<T> =
            SelectorPane(this, title, options, preselected, min).show()
                ?: Messages(this).error("Operation cancelled by user.")
    }
}