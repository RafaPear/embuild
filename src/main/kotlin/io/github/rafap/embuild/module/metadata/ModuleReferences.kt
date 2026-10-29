package io.github.rafap.embuild.module.metadata

object ModuleReferences {
    /** `@name`, not preceded by a word character or another `@` (so `a@b` is ignored). */
    val REGEX = Regex("""(?<![\w@])@([A-Za-z_][\w-]*)""")

    fun find(text: String): Set<String> =
        REGEX.findAll(text).map { it.groupValues[1] }.toSet()
}