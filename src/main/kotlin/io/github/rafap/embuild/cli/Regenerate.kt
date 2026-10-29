package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import io.github.rafap.embuild.Project

class Regenerate : FCliktCommand() {
    override fun help(context: Context): String =
        """
        Regenerate the Makefiles for all modules in the current Embuild project.
        This command will read the project configuration and regenerate the Makefiles
        for all modules, ensuring that the build system is up to date with the latest
        configuration.
        """.trimIndent()

    override fun run() {
        info("Loading project configuration...")

        val project = Project.load()
            ?: throw UsageError(
                "No Embuild project found in the current directory.\n" +
                        "Run this command from the root of an Embuild project."
            )

        regen(project)
    }

    fun regen(project: Project) {
        info("Reindexing modules...")
        project.reindex()
        info("Verifying dependencies...")
        project.verifyDependencies()
        info("Writing Makefiles...")
        project.writeModules()
        ok("Project regenerated successfully.")
        project.store() // Save the project state after regeneration
    }
}