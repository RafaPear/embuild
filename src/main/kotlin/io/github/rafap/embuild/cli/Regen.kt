package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import io.github.rafap.embuild.cli.ui.Loading.Companion.loading
import io.github.rafap.embuild.cli.ui.SelectorPane
import io.github.rafap.embuild.core.Embuild
import java.io.File

class Regen : FCliktCommand() {
    override fun help(context: Context): String = """
    Regenerate project files and the local **Embuild** wrapper.

    Update the project configuration, regenerate module Makefiles, or refresh the local wrapper. Select individual operations or regenerate everything at once.

    When no operation is specified, an interactive selector lets you choose what to regenerate.

    > **Examples:**
    
      - `embuild regen`: Choose which project files to regenerate interactively.
      - `embuild regen --regen-project`: Reindex modules and validate the project configuration.
      - `embuild regen --regen-makefiles`: Regenerate Makefiles for all modules.
      - `embuild regen --regen-wrapper`: Refresh the local Embuild wrapper.
      - `embuild regen --regen-all`: Regenerate the project configuration, Makefiles, and wrapper.
    """.trimIndent()

    private val regenWrapper by option(
        "--regen-wrapper", "-w",
        help = "Regenerate the local Embuild distribution wrapper."
    ).flag(default = false)

    private val regenAll by option(
        "--regen-all", "-a",
        help = "Regenerate everything (project files, Makefiles, and wrapper)."
    ).flag(default = false)

    private val regenMakefiles by option(
        "--regen-makefiles", "-m",
        help = "Regenerate only the Makefiles for all modules."
    ).flag(default = false)

    private val regenProject by option(
        "--regen-project", "-p",
        help = "Regenerate the project configuration."
    ).flag(default = false)

    override fun run() {
        val embuild = loadEmbuildAnimated()

        if (!regenWrapper && !regenAll && !regenMakefiles && !regenProject) {
            val selected = SelectorPane(
                terminal, "Select what to regenerate", listOf(
                    "Project configuration" to { regenProject(embuild) },
                    "Makefiles" to { regenMakefiles(embuild) },
                    "Local wrapper" to { regenWrapper(embuild) },
                )
            ).show()?.ifEmpty { error("No options selected.") }
                ?: error("Regeneration cancelled.")

            for (action in selected) action()
            return
        }

        if (regenAll) {
            terminal.loading("Regenerating project files and local wrapper...") {
                regenAll(embuild)
            }
            return
        }

        if (regenProject) regenProject(embuild)
        if (regenMakefiles) regenMakefiles(embuild)
        if (regenWrapper) regenWrapper(embuild)
    }

    fun regenAll(embuild: Embuild) {
        regenProject(embuild)
        regenMakefiles(embuild)
        regenWrapper(embuild)
        embuild.store()
    }

    fun regenProject(embuild: Embuild) {
        info("Regenerating project configuration...")
        embuild.regenerateProject()
        ok("Project configuration regenerated.")
    }

    fun regenMakefiles(embuild: Embuild, silent: Boolean = false) {
        if (!silent) info("Regenerating Makefiles...")
        embuild.ensureApplicationProfiles()
        embuild.writeMakefiles()
        embuild.store()
        if (!silent) ok("Makefiles regenerated.")
    }

    fun regenWrapper(embuild: Embuild) {
        info("Regenerating local Embuild wrapper...")
        val root = embuild.root.toFile().canonicalFile
        val source = runningInstallDir().canonicalFile
        val destination = File(root, "wrapper")
        val wrapper = File(root, "embuild")

        // Se já estamos a correr a cópia local, não a apagues a ela própria.
        if (source != destination.canonicalFile) {
            destination.deleteRecursively()
            source.copyRecursively(destination, overwrite = true)
        }

        // A cópia pode perder as permissões, por isso volta a marcar o launcher.
        val launcher = File(destination, "bin/embuild")
        check(launcher.setExecutable(true, false)) {
            "Could not make ${launcher.absolutePath} executable."
        }

        wrapper.writeText(
            listOf(
                "#!/usr/bin/env bash",
                "set -e",
                "",
                $$"SCRIPT_DIR=\"$(cd -- \"$(dirname -- \"${BASH_SOURCE[0]}\")\" && pwd)\"",
                $$"exec \"$SCRIPT_DIR/wrapper/bin/embuild\" \"$@\"",
                "",
            ).joinToString("\n")
        )
        ok("Local Embuild wrapper regenerated.")
        check(wrapper.setExecutable(true, false)) {
            "Could not make ${wrapper.absolutePath} executable."
        }
    }

    /** Pasta da instalação em execução (a que contém `bin/` e `lib/`). */
    private fun runningInstallDir(): File {
        val location = Init::class.java.protectionDomain.codeSource?.location
            ?: error("Cannot locate the running Embuild installation.")

        val jar = File(location.toURI())
        check(jar.isFile && jar.parentFile.name == "lib") {
            "Embuild must run from an installed distribution (`./gradlew installDist`), " +
                    "not from the IDE or from a class directory."
        }

        val install = jar.parentFile.parentFile
        check(File(install, "bin/embuild").isFile) {
            "Launcher not found in ${install.absolutePath}/bin."
        }
        return install
    }

}