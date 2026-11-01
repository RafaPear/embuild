
package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context

class Check : FCliktCommand() {

    override fun help(context: Context): String =
        "Check the current **Embuild** project for errors and inconsistencies."

    override fun run() {
        loadEmbuild().check()
        ok("Project configuration is valid.")
    }
}
