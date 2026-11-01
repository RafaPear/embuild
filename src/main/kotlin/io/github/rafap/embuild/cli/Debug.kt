
package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import io.github.rafap.embuild.cli.ui.GoBackException

class Debug : FCliktDebugCommand() {

    override fun help(context: Context): String =
        """
        **Debug the project configuration.**
    
        > This command is intended for developers and advanced users to help debug issues with the project configuration.
        """.trimIndent()
    override fun run() {
        enforceDebugMode()
        throw GoBackException()
    }
}
