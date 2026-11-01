package io.github.rafap.embuild.core.doxygen

import io.github.rafap.embuild.module.metadata.variables.StringOrListSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DoxygenConfig(
    val executable: String = "doxygen",
    /** Existing Doxyfile to preserve and use instead of generating one. */
    val doxyfile: String? = null,
    @SerialName("output_dir")
    val outputDirectory: String = "docs/api",
    @SerialName("input")
    @Serializable(with = StringOrListSerializer::class)
    val inputPaths: List<String> = emptyList(),
    /**
     * Paths left out of the documentation (Doxygen `EXCLUDE`). A module path
     * listed here is also removed from the automatic input, which is how
     * vendor libraries such as CMSIS are kept out.
     */
    @Serializable(with = StringOrListSerializer::class)
    val exclude: List<String> = emptyList(),
    /** Glob patterns of files to skip (Doxygen `EXCLUDE_PATTERNS`). */
    @SerialName("exclude_patterns")
    @Serializable(with = StringOrListSerializer::class)
    val excludePatterns: List<String> = listOf("*/build/*"),
    /** Glob patterns of files to scan (Doxygen `FILE_PATTERNS`). */
    @SerialName("file_patterns")
    @Serializable(with = StringOrListSerializer::class)
    val filePatterns: List<String> = listOf("*.c", "*.h", "*.dox"),
    /** Preprocessor definitions for the parser (Doxygen `PREDEFINED`), e.g. `__WFI()=`. */
    @Serializable(with = StringOrListSerializer::class)
    val predefined: List<String> = emptyList(),
    val recursive: Boolean = true,
    @SerialName("extra_args")
    @Serializable(with = StringOrListSerializer::class)
    val extraArguments: List<String> = emptyList(),
)
