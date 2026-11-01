package io.github.rafap.embuild.error

import io.github.rafap.embuild.cli.ui.Messages

interface ExceptionConverter {
    fun convert(messages: Messages)
}
