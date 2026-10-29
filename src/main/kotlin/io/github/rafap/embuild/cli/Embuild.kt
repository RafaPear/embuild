package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context

class Embuild : FCliktCommand() {
    override fun help(context: Context): String =
        """
        **Embuild** is a build system for embedded C/C++ projects.

        Manage your projects and build firmware for embedded devices.
        """.trimIndent()

    override fun run() = Unit
}