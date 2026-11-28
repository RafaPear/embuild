package io.github.rafap.embuild.cli

import java.io.File

internal object LocalLaunchers {
    fun write(projectRoot: File, windowsHost: Boolean = isWindowsHost()) {
        val unixLauncher = File(projectRoot, "embuild")
        unixLauncher.writeText(
            listOf(
                "#!/usr/bin/env bash",
                "set -e",
                "",
                $$"SCRIPT_DIR=\"$(cd -- \"$(dirname -- \"${BASH_SOURCE[0]}\")\" && pwd)\"",
                $$"exec \"$SCRIPT_DIR/wrapper/bin/embuild\" \"$@\"",
                "",
            ).joinToString("\n")
        )

        val windowsLauncher = File(projectRoot, "embuild.bat")
        windowsLauncher.writeText(
            listOf(
                "@echo off",
                "setlocal",
                "call \"%~dp0wrapper\\bin\\embuild.bat\" %*",
                "exit /b %ERRORLEVEL%",
                "",
            ).joinToString("\r\n")
        )

        if (!windowsHost) {
            val installedLauncher = File(projectRoot, "wrapper/bin/embuild")
            check(installedLauncher.setExecutable(true, false)) {
                "Could not make ${installedLauncher.absolutePath} executable."
            }
            check(unixLauncher.setExecutable(true, false)) {
                "Could not make ${unixLauncher.absolutePath} executable."
            }
        }
    }

    private fun isWindowsHost(): Boolean =
        System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
}
