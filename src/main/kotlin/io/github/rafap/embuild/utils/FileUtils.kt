package io.github.rafap.embuild.utils

import java.nio.file.Path

/**
 * Computes the relative path from one path to another.
 *
 * Both paths are converted to absolute, normalized paths before
 * computing the relative path.
 *
 * @param from the starting path.
 * @param to the target path.
 * @return the relative path from [from] to [to].
 * @throws IllegalArgumentException if the paths belong to different file systems.
 */
fun getRelativePath(from: String, to: String): String =
    getRelativePath(Path.of(from), Path.of(to))

/**
 * Computes the relative path from one path to another.
 *
 * @param from the starting path.
 * @param to the target path.
 * @return the relative path from [from] to [to].
 * @throws IllegalArgumentException if the paths belong to different file systems.
 */
fun getRelativePath(from: Path, to: Path): String =
    from.toAbsolutePath()
        .normalize()
        .relativize(to.toAbsolutePath().normalize())
        .toString()