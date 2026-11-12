package io.github.rafap.embuild.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import io.github.rafap.embuild.cli.ui.Confirmation.Companion.confirm
import io.github.rafap.embuild.cli.ui.textinput.TextPrompt.Companion.ask

class Refactor : FCliktCommand(name = "refactor") {
    override fun help(context: Context): String = """
    Refactor the current **Embuild** project configuration.

    Centralize shared compiler settings and repeated build flags at project level, reducing duplicated definitions across modules. You can also configure the project-wide C compiler and optionally update modules to use it.

    **Examples:**
    
      - `embuild refactor`: Configure the project-wide C compiler interactively.
      - `embuild refactor --compiler clang`: Set Clang as the project compiler.
      - `embuild refactor --compiler gcc --yes`: Set GCC and automatically adopt it in matching modules.
      - `embuild refactor --duplicates`: Find and centralize duplicated compiler and linker definitions.
      - `embuild refactor --duplicates --compiler clang`: Centralize duplicated settings and configure the project compiler.
    """.trimIndent()

    private val compiler by option(
        "-c", "--compiler",
        help = "Define the project C compiler and adopt matching module compilers.",
    )
    private val noAdopt by option(
        "-n", "--no-adopt",
        help = "Define CC without changing existing modules.",
    ).flag()
    private val yes by option("-y", "--yes", help = "Accept the requested refactoring without prompting.").flag()
    private val duplicates by option(
        "-d", "--duplicates",
        help = "Find repeated compiler, CFLAGS, and LDFLAGS definitions and centralize them.",
    ).flag()

    override fun run() {
        val embuild = loadEmbuildAnimated()
        if (duplicates) {
            val changes = embuild.refactorDuplicateDefinitions()
            embuild.regenerate()
            if (changes.isEmpty()) info("No duplicated definitions were safe to centralize.")
            else changes.forEach { (name, count) ->
                ok("Centralized `$name` for $count module(s).")
            }
            if (compiler == null) return
        }
        val value = compiler ?: terminal.ask(
            "Project C compiler",
            default = embuild.configuredCompiler ?: "cc",
        )

        val adopt = !noAdopt && (yes || terminal.confirm(
            $$"Replace modules using `$$value` with the project variable ${CC}?",
            default = true,
        ))
        val adopted = embuild.configureCompiler(value, adoptModules = adopt)
        embuild.regenerate()

        if (adopt) {
            ok($$"Project compiler set to `$$value`; $$adopted module(s) now use ${CC}.")
        } else {
            ok("Project compiler set to `$value`.")
        }
    }
}
