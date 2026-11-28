package io.github.rafap.embuild.cli

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

class LocalLaunchersTest {
    @Test
    fun writesWindowsLauncherAlongsideUnixLauncher() {
        val root = Files.createTempDirectory("embuild-local-launchers")
        try {
            LocalLaunchers.write(root.toFile(), windowsHost = true)

            val windowsLauncher = Files.readString(root.resolve("embuild.bat"))
            assertContains(windowsLauncher, "@echo off\r\n")
            assertContains(windowsLauncher, "call \"%~dp0wrapper\\bin\\embuild.bat\" %*\r\n")
            assertContains(windowsLauncher, "exit /b %ERRORLEVEL%\r\n")
            assertTrue(Files.exists(root.resolve("embuild")))
        } finally {
            Files.walk(root).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach(Files::delete)
            }
        }
    }
}
