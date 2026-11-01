package io.github.rafap.embuild.core.files

import io.github.rafap.embuild.core.project.Project
import java.nio.file.Files

/** Writes or verifies the files declared in the project configuration. */
internal object GeneratedFilesWriter {

    fun write(project: Project) {
        for ((path1, _, content, executable) in project.getGeneratedFiles()) {
            val path = project.root.resolve(project.projectVariables.expand(path1)).normalize()
            path.parent?.let(Files::createDirectories)
            content?.let { Files.writeString(path, project.projectVariables.expand(it)) }
            require(Files.isRegularFile(path)) {
                "Project file `$path1` does not exist."
            }
            if (executable) {
                require(path.toFile().setExecutable(true, false)) {
                    "Could not make generated file `${path}` executable."
                }
            }
        }
    }
}
