package io.github.rafap.embuild.cli.ui

import com.github.ajalt.mordant.markdown.Markdown
import com.github.ajalt.mordant.rendering.TextColors.*
import com.github.ajalt.mordant.rendering.TextStyle
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.table.grid
import com.github.ajalt.mordant.terminal.Terminal
import kotlin.system.exitProcess

abstract class UiElement<T>(protected val terminal: Terminal) {
    protected abstract fun renderNonInteractive(): T?
    protected open fun renderInteractive(): T? = renderNonInteractive()
    fun show(): T? =
        if (terminal.terminalInfo.inputInteractive) renderInteractive() else renderNonInteractive()

    fun error(message: String): Nothing {
        printMessage("[ERROR]:", red, message, err = true)
        exitProcess(1)
    }

    fun warn(message: String) =
        printMessage("[WARN]:", yellow, message, err = true)

    fun info(message: String) =
        printMessage("[INFO]:", cyan, message)

    fun ok(message: String) =
        printMessage("[OK]:", green, message)

    private fun printMessage(
        label: String,
        style: TextStyle,
        message: String,
        err: Boolean = false,
    ) {
        val md = terminal.render(Markdown(message))
        terminal.println(
            grid {
                padding { right = 1 }
                row {
                    cell(style(bold(label)))
                    cell(style(md))
                }
            },
            stderr = err
        )
    }
}