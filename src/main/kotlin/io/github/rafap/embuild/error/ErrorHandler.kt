package io.github.rafap.embuild.error

import com.github.ajalt.mordant.terminal.Terminal
import io.github.rafap.embuild.cli.ui.Messages
import io.github.rafap.embuild.debugMode
import io.github.rafap.embuild.error.ErrorCollector.Companion.globalCollector
import kotlin.reflect.KClass

class ErrorHandler(
    private val terminal: Terminal = Terminal(),
    private val collector: ErrorCollector = globalCollector,
) {
    typealias Handler<T> = (Messages, T) -> Unit

    private val handlers = mutableListOf<Pair<KClass<*>, Handler<Throwable>>>()

    private var fallbackHandler: Handler<Throwable> = { messages, e ->
        messages.printError("An unexpected error occurred: ${e.message}")
        if (debugMode) messages.debug(e.pretty())
    }

    /** Registers a handler for [E] and its subclasses. The first matching handler wins. */
    inline fun <reified E : Throwable> on(noinline handler: Handler<E>): ErrorHandler =
        addHandler(E::class) { messages, e -> handler(messages, e as E) }

    fun addHandler(type: KClass<*>, handler: Handler<Throwable>): ErrorHandler = apply {
        handlers += type to handler
    }

    /** Replaces the handler used when no registered type matches. */
    fun fallback(handler: Handler<Throwable>): ErrorHandler = apply {
        fallbackHandler = handler
    }

    /** Returns `true` if the block ran without exceptions or collected errors. */
    fun run(block: () -> Unit): Boolean {
        val messages = Messages(terminal)
        var failed = false

        try {
            block()
        } catch (e: ErrorCollector.ErrorCollectionRequestedException) {
            failed = true
        } catch (e: Exception) {
            failed = true
            handle(messages, e)
        }

        // Snapshot and clear first, so a handler that emits errors can't loop forever.
        val collected = collector.errors
        collector.clear()
        if (collected.isNotEmpty()) {
            failed = true
            collected.forEach {
                handle(messages, it)
                terminal.println()
            }
        }

        return !failed
    }

    private fun handle(messages: Messages, error: Throwable) {
        val handler = handlers.firstOrNull { (type, _) -> type.isInstance(error) }?.second ?: fallbackHandler
        handler(messages, error)
        messages.debug(error.pretty())
    }

    fun Throwable.pretty(): String {
        return "${this::class.simpleName}: ${message}\n\tat ${stackTrace.joinToString("\n\tat ")}"
    }
}