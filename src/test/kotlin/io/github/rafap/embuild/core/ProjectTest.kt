package io.github.rafap.embuild.core

import io.github.rafap.embuild.module.Application
import io.github.rafap.embuild.module.StaticLibrary
import io.github.rafap.embuild.utils.fromTomlStr
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.nio.file.Files
import java.nio.file.Path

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
        withProject("""
            name = "demo"

            [doxygen]
            doxyfile = "config/Doxyfile"
        """) { root, project ->
            val doxyfile = root.resolve("config/Doxyfile")
            assertFailsWith<IllegalArgumentException> { project.check() }

            Files.createDirectories(doxyfile.parent)
            Files.writeString(doxyfile, "PROJECT_NAME = custom")
            project.check()
            project.writeModules()

            assertEquals("PROJECT_NAME = custom", Files.readString(doxyfile))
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

        val expected = mapOf("APP" to "apps/demo", "APP_NAME" to "demo")
        assertEquals(expected, project.getProfiles().getValue("demo").asMap())
        assertEquals(expected, project.getProfiles().getValue("demo-debug").asMap())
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
        assertEquals(setOf("demo", "demo-debug"), project.getProfiles().keys)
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
        try {
            Files.writeString(root.resolve("embuild.toml"), "name = \"demo\"")
            val child = Files.createDirectories(root.resolve("nested/child"))

            assertEquals(root.toAbsolutePath().normalize(), Project.findRoot(child))
        } finally {
            deleteTree(root)
        }
    }

    @Test
    fun removingModuleDeletesItsDirectory() {
        withProject("""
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
        """) { root, project ->
            val moduleDirectory = Files.createDirectories(root.resolve("app"))
            Files.writeString(moduleDirectory.resolve("source.c"), "void source(void) {}")
            project.setProfile("app")
            project.removeModule("app")

            assertTrue(Files.notExists(moduleDirectory))
            assertTrue(project.getModule("app") == null)
            assertEquals(setOf("custom"), project.getProfiles().keys)
            assertEquals(null, project.selectedProfile())
        }
    }

    @Test
    fun referencedProjectFileMustExist() {
        withProject("""
            name = "demo"

            [[files]]
            path = "firmware/linker.ld"
        """) { root, project ->
            assertFailsWith<IllegalArgumentException> { project.check() }
            Files.createDirectories(root.resolve("firmware"))
            Files.writeString(root.resolve("firmware/linker.ld"), "SECTIONS {}")
            project.check()
        }
    }

    @Test
    fun namedProjectFileBecomesValidatedVariable() {
        withProject("""
            name = "demo"

            [variables]
            LINK_FLAGS = [ "-T", "${'$'}{LINKER_SCRIPT}" ]

            [[files]]
            name = "LINKER_SCRIPT"
            path = "firmware/linker.ld"
        """) { root, project ->
            assertFailsWith<IllegalArgumentException> { project.check() }
            Files.createDirectories(root.resolve("firmware"))
            Files.writeString(root.resolve("firmware/linker.ld"), "SECTIONS {}")
            project.check()
            assertEquals("firmware/linker.ld", project.projectVariables.resolveJoined("LINKER_SCRIPT"))
        }
    }

    @Test
    fun generatedProjectFilesCannotEscapeProjectRoot() {
        withProject("""
            name = "demo"

            [[files]]
            path = "../outside.txt"
            content = "must not be written"
        """) { _, project ->
            assertFailsWith<IllegalArgumentException> { project.check() }
            assertFailsWith<IllegalArgumentException> { project.writeModules() }
        }
    }

    @Test
    fun moduleDirectoriesCannotEscapeProjectRoot() {
        val outside = Files.createTempDirectory("embuild-outside-module")
        try {
            withProject("name = \"demo\"") { _, project ->
                project.addModule(StaticLibrary(outside.toString(), "cc"))

                assertFailsWith<IllegalArgumentException> { project.check() }
                assertFailsWith<IllegalArgumentException> { project.writeModules() }
                assertFalse(Files.exists(outside.resolve("Makefile")))
            }
        } finally {
            deleteTree(outside)
        }
    }

    @Test
    fun generatedModuleFilesCannotEscapeThroughSymlinks() {
        val outside = Files.createTempDirectory("embuild-outside-module-file")
        try {
            withProject("""
                name = "demo"

                [applications.app]
                path = "app"
                cc = "cc"

                [[applications.app.files]]
                path = "external/payload.txt"
                content = "must not be written outside the module"
            """) { root, project ->
                val module = Files.createDirectories(root.resolve("app"))
                Files.createSymbolicLink(module.resolve("external"), outside)

                assertFailsWith<IllegalArgumentException> { project.check() }
                assertFailsWith<IllegalArgumentException> { project.writeModules() }
                assertFalse(Files.exists(outside.resolve("payload.txt")))
            }
        } finally {
            deleteTree(outside)
        }
    }

    @Test
    fun compilationDatabaseOutputCannotEscapeProjectRoot() {
        withProject("""
            name = "demo"

            [compile_commands]
            output = "../compile_commands.json"
        """) { _, project ->
            assertFailsWith<IllegalArgumentException> { project.check() }
            assertFailsWith<IllegalArgumentException> { project.writeModules() }
        }
    }

    @Test
    fun generatedDoxygenOutputCannotEscapeProjectRoot() {
        withProject("""
            name = "demo"

            [applications.app]
            path = "app"
            cc = "cc"

            [doxygen]
            output_dir = "../api"
        """) { _, project ->
            assertFailsWith<IllegalArgumentException> { project.check() }
        }
    }

    @Test
    fun compileCommandsUseTheModuleDirectoryAndOnlyCFiles() {
        withProject("""
            name = "demo"

            [applications.board-a]
            path = "apps/board a"
            cc = "arm-none-eabi-gcc"

            [compile_commands]
            output = "compile_commands.json"
        """) { root, project ->
            val source = Files.createDirectories(root.resolve("apps/board a/src"))
            Files.writeString(source.resolve("main.c"), "int main(void) { return 0; }")
            Files.writeString(source.resolve("helper.cpp"), "int helper() { return 0; }")
            project.fillModuleVariables()
            project.check()
            project.writeModules()

            val entries = Json.parseToJsonElement(
                Files.readString(root.resolve("compile_commands.json")),
            ).jsonArray
            assertEquals(1, entries.size)
            val entry = entries.single().jsonObject
            assertEquals(
                root.resolve("apps/board a").toAbsolutePath().toString(),
                entry.getValue("directory").jsonPrimitive.content,
            )
            val sourcePath = entry.getValue("file").jsonPrimitive.content
            assertTrue(sourcePath.endsWith("main.c"))
            assertTrue(entry.getValue("command").jsonPrimitive.content.contains("'$sourcePath'"))
        }
    }

    @Test
    fun optimizeDependenciesRemovesOrphanedLibraryChains() {
        withProject("""
            name = "demo"

            [dependencies.unused]
            path = "libs/unused"
            cc = "cc"
            dependencies = "helper"

            [dependencies.helper]
            path = "libs/helper"
            cc = "cc"
        """) { root, project ->
            Files.createDirectories(root.resolve("libs/unused"))
            Files.createDirectories(root.resolve("libs/helper"))
            val candidates = project.unusedDependencies().toSet()
            assertEquals(setOf("unused", "helper"), candidates)
            assertTrue(Files.exists(root.resolve("libs/unused")))
            assertTrue(Files.exists(root.resolve("libs/helper")))

            val removed = project.optimizeDependencies().toSet()

            assertEquals(setOf("unused", "helper"), removed)
            assertNull(project.getModule("unused"))
            assertNull(project.getModule("helper"))
            assertFalse(Files.exists(root.resolve("libs/unused")))
            assertFalse(Files.exists(root.resolve("libs/helper")))
        }
    }

    private fun withProject(toml: String, block: (Path, Project) -> Unit) {
        val root = Files.createTempDirectory("embuild-project-test")
        Files.writeString(root.resolve("embuild.toml"), toml.trimIndent())
        try {
            Project.setSearchPath(root)
            block(root, requireNotNull(Project.load()))
        } finally {
            Project.setSearchPath(null)
            deleteTree(root)
        }
    }

    private fun deleteTree(path: Path) {
        Files.walk(path).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach(Files::delete)
        }
    }
}
