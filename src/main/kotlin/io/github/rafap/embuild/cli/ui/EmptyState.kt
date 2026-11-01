package io.github.rafap.embuild.cli.ui

import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text

object EmptyState {
    fun show(
        terminal: Terminal,
        title: String,
        message: String,
        action: String? = null,
    ) {
        val body = if (action == null) message else "$message\n\nNext step: $action"
        terminal.println(
            Panel(
                content = Text(body),
                title = Text(bold(title)),
                expand = false,
            )
        )
    }
}
