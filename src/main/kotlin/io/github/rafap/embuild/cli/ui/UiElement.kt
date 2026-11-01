package io.github.rafap.embuild.cli.ui

import com.github.ajalt.mordant.terminal.Terminal

abstract class UiElement<T>(protected val terminal: Terminal) {
    private val messages by lazy { Messages(terminal) }

    protected abstract fun renderNonInteractive(): T?
    protected open fun renderInteractive(): T? = renderNonInteractive()
    fun show(): T? =
        if (terminal.isInteractive) renderInteractive() else renderNonInteractive()

    fun error(message: String): Nothing = messages.error(message)
    fun warn(message: String) = messages.warn(message)
    fun info(message: String) = messages.info(message)
    fun ok(message: String) = messages.ok(message)
}

val Terminal.isInteractive: Boolean
    get() = terminalInfo.inputInteractive