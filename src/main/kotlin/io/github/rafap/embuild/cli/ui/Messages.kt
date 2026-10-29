package io.github.rafap.embuild.cli.ui

import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.mordant.markdown.Markdown
import com.github.ajalt.mordant.rendering.TextAlign
import com.github.ajalt.mordant.rendering.TextColors.*
import com.github.ajalt.mordant.rendering.TextStyle
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.table.grid
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text

/** Prints labeled messages. It never exits the process. */
class Messages(private val terminal: Terminal) {

    fun error(message: String): Nothing {
        print("[ERROR]:", red, message, err = true)
        throw ProgramResult(1) // exits with status 1, but runs finally blocks
    }

    fun warn(message: String) = print("[WARN]:", yellow, message, err = true)
    fun info(message: String) = print("[INFO]:", cyan, message)
    fun ok(message: String) = print("[OK]:", green, message)

    private fun print(
        label: String,
        style: TextStyle,
        message: String,
        err: Boolean = false,
    ) {
        // Colored bodies use plain Text, because Markdown widgets ignore outer colors.
        val body: String = terminal.render(Markdown(message))

        val content = grid {
            padding { right = 1 }
            row {
                cell(style(bold(label)))
                cell(style(body))
            }
        }

        terminal.println(
            content,
            stderr = err,
        )
    }

    fun alert(message: String, title: String = "WARNING") {
        val body: String = terminal.render(Markdown(message))
        terminal.println(
            Panel(
                content = Text(yellow(bold(body)), align = TextAlign.CENTER),
                title = Text(yellow(bold("⚠ $title"))),
                borderStyle = yellow,
                expand = false,
            ),
            stderr = true,
        )
    }

    companion object {
        context(t: Terminal)
        fun <T> T?.errorIfNull(message: String): T {
            if (this == null) Messages(t).error(message)
            return this
        }
    }
}