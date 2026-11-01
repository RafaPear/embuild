package io.github.rafap.embuild.cli.ui

import com.github.ajalt.mordant.markdown.Markdown
import com.github.ajalt.mordant.rendering.TextAlign
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.magenta
import com.github.ajalt.mordant.rendering.TextColors.red
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.rendering.TextStyle
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.table.grid
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text
import io.github.rafap.embuild.debugMode

/** Prints labeled messages. It never exits the process. */
class Messages(private val terminal: Terminal) {

    fun error(message: String): Nothing {
        printError(message)
        throw kotlin.error(message)
    }

    fun error(exception: Exception): Nothing {
        printError(exception.message ?: "An unexpected error occurred: $exception")
        throw exception
    }

    fun printError(message: String, markdown: Boolean = true) {
        print("[ERROR]:", red, message, err = true, markdown = markdown)
    }

    fun warn(message: String) = print("[WARN]:", yellow, message, err = true)
    fun info(message: String) = print("[INFO]:", cyan, message)
    fun ok(message: String) = print("[OK]:", green, message)
    fun debug(message: String) {
        if (debugMode) print("[DEBUG]:", magenta, message, markdown = false)
    }

    private fun print(
        label: String,
        style: TextStyle,
        message: String,
        err: Boolean = false,
        markdown: Boolean = true,
    ) {
        // Colored bodies use plain Text, because Markdown widgets ignore outer colors.
        val body: String = if (markdown) terminal.render(Markdown(message)) else terminal.render(Text(message))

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

        context(t: Terminal)
        fun <T> T?.errorIfNull(exception: Exception): T {
            if (this == null) Messages(t).error(exception)
            return this
        }
    }
}