package io.github.rafap.embuild.core.files

import kotlinx.serialization.Serializable

/**
 * A project file declared by the project configuration.
 *
 * Content is expanded with project variables before it is written. This is
 * If [content] is present, the file is generated. If it is absent, [path]
 * references an existing project file that Embuild verifies.
 */
@Serializable
data class GeneratedFile(
    val path: String,
    val name: String? = null,
    val content: String? = null,
    val executable: Boolean = false,
)
