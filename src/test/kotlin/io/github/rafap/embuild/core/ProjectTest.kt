package io.github.rafap.embuild.core

import io.github.rafap.embuild.core.project.Project
import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.utils.fromTomlStr
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import java.nio.file.Files

class ProjectTest {
    @Test
    fun profileVariablesOverrideProjectValuesAtRuntime() {
        val project = Project("demo")
        project.setVariable("CFLAGS", "-Wall")
        project.addProfile("debug", BuildProfile(listOf("CFLAGS=-O0 -g")))
        project.setProfile("debug")

        assertEquals("-O0 -g", project.vars.resolveJoined("CFLAGS"))
    }

    @Test
    fun existingDoxyfileIsValidatedAndPreserved() {
        val root = Files.createTempDirectory("embuild-doxyfile")
        Files.writeString(
            root.resolve("embuild.toml"),
            """
                name = "demo"

                [doxygen]
                doxyfile = "config/Doxyfile"
            """.trimIndent(),
        )
        val doxyfile = root.resolve("config/Doxyfile")
        try {
            Project.setSearchPath(root)
            val project = Project.load()!!
            assertFailsWith<IllegalArgumentException> { project.check() }

            Files.createDirectories(doxyfile.parent)
            Files.writeString(doxyfile, "PROJECT_NAME = custom")
            project.check()
            project.writeModules()

            assertEquals("PROJECT_NAME = custom", Files.readString(doxyfile))
        } finally {
            Project.setSearchPath(null)
            Files.walk(root).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach(Files::delete)
            }
        }
    }

    @Test
    fun moduleCompilerCanUseProjectVariable() {
        val project = Project("demo")
        project.setVariable("CC", "clang")
        project.addModule(Application("app", "\${CC}"))
        project.fillModuleVariables()

        assertEquals("clang", project.getModule("app")?.cc)
    }

    @Test
    fun addingApplicationCreatesNormalAndDebugProfiles() {
        val project = Project("demo")
        project.addModule(Application("apps/demo", "\${CC}"))

        assertEquals(
            mapOf("APP" to "apps/demo"),
            project.getProfiles().getValue("demo").asMap(),
        )
        assertEquals(
            mapOf("APP" to "apps/demo", "OPENOCD_GDB" to ""),
            project.getProfiles().getValue("demo-debug").asMap(),
        )
    }

    @Test
    fun regenerationRestoresMissingApplicationProfiles() {
        val project: Project = """
            name = "demo"

            [applications.demo]
            path = "apps/demo"
            cc = "gcc"
        """.trimIndent().fromTomlStr()

        assertEquals(2, project.ensureApplicationProfiles())
        assertEquals(
            setOf("demo", "demo-debug"),
            project.getProfiles().keys,
        )
        assertEquals(0, project.ensureApplicationProfiles())
    }

    @Test
    fun applicationProfilesAreAdjacentWhenRegenerated() {
        val project: Project = """
            name = "demo"

            [profiles.beta-debug]
            variables = ["APP=apps/beta", "OPENOCD_GDB="]

            [profiles.custom]
            variables = "CC=clang"

            [profiles.alpha]
            variables = "APP=apps/alpha"

            [applications.alpha]
            path = "apps/alpha"
            cc = "gcc"

            [applications.beta]
            path = "apps/beta"
            cc = "gcc"
        """.trimIndent().fromTomlStr()

        project.ensureApplicationProfiles()

        assertEquals(
            listOf("alpha", "alpha-debug", "beta", "beta-debug", "custom"),
            project.getProfiles().keys.toList(),
        )
    }

    @Test
    fun projectRootIsDiscoveredFromChildDirectory() {
        val root = Files.createTempDirectory("embuild-root")
        Files.writeString(root.resolve("embuild.toml"), "name = \"demo\"")
        val child = Files.createDirectories(root.resolve("nested/child"))

        assertEquals(root.toAbsolutePath().normalize(), Project.findRoot(child))
    }

    @Test
    fun removingModuleDeletesItsDirectory() {
        val root = Files.createTempDirectory("embuild-remove-module")
        Files.writeString(
            root.resolve("embuild.toml"),
            """
                name = "demo"

                [applications.app]
                path = "app"
                cc = "gcc"

                [profiles.app]
                variables = "APP=app"

                [profiles.app-debug]
                variables = ["APP=app", "OPENOCD_GDB="]

                [profiles.custom]
                variables = "CC=clang"
            """.trimIndent(),
        )
        val moduleDirectory = Files.createDirectories(root.resolve("app"))
        Files.writeString(moduleDirectory.resolve("source.c"), "void source(void) {}")

        try {
            Project.setSearchPath(root)
            val project = Project.load()!!
            project.setProfile("app")
            project.removeModule("app")

            assertTrue(Files.notExists(moduleDirectory))
            assertTrue(project.getModule("app") == null)
            assertEquals(setOf("custom"), project.getProfiles().keys)
            assertEquals(null, project.selectedProfile())
        } finally {
            Project.setSearchPath(null)
            Files.walk(root).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach(Files::delete)
            }
        }

        @Test
        fun referencedProjectFileMustExist() {
            val root = Files.createTempDirectory("embuild-referenced-file")
            Files.writeString(
                root.resolve("embuild.toml"),
                """
                    name = "demo"

                    [[files]]
                    path = "firmware/linker.ld"
                """.trimIndent(),
            )
            try {
                Project.setSearchPath(root)
                val project = Project.load()!!
                assertFailsWith<IllegalArgumentException> { project.check() }
                Files.createDirectories(root.resolve("firmware"))
                Files.writeString(root.resolve("firmware/linker.ld"), "SECTIONS {}")
                project.check()
            } finally {
                Project.setSearchPath(null)
                Files.walk(root).use { paths ->
                    paths.sorted(Comparator.reverseOrder()).forEach(Files::delete)
                }
            }

            @Test
            fun namedProjectFileBecomesValidatedVariable() {
                val root = Files.createTempDirectory("embuild-named-file")
                Files.writeString(
                    root.resolve("embuild.toml"),
                    """
                        name = "demo"

                        [variables]
                        LINK_FLAGS = [ "-T", "${'$'}{LINKER_SCRIPT}" ]

                        [[files]]
                        name = "LINKER_SCRIPT"
                        path = "firmware/linker.ld"
                    """.trimIndent(),
                )
                try {
                    Project.setSearchPath(root)
                    val project = Project.load()!!
                    assertFailsWith<IllegalArgumentException> { project.check() }
                    Files.createDirectories(root.resolve("firmware"))
                    Files.writeString(root.resolve("firmware/linker.ld"), "SECTIONS {}")
                    project.check()
                    assertEquals("firmware/linker.ld", project.projectVariables.resolveJoined("LINKER_SCRIPT"))
                } finally {
                    Project.setSearchPath(null)
                    Files.walk(root).use { paths ->
                        paths.sorted(Comparator.reverseOrder()).forEach(Files::delete)
                    }
                }
            }
        }
    }
}
