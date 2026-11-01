package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context

class Check : FCliktCommand() {

    override fun help(context: Context): String = """
    Validate the current **Embuild** project configuration.

    Checks for configuration errors and inconsistencies before building or executing project targets.

    > **Examples:**
    
        - `embuild check`: Validate the current project.
        - `embuild --debug check`: Validate the project with verbose diagnostic output.
    """.trimIndent()

    override fun run() {
        loadEmbuild().check()
        ok("Project configuration is valid.")
    }
}
