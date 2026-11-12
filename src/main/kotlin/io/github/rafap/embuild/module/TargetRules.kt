package io.github.rafap.embuild.module

object TargetRules {
    val nonOverridableNames: Set<String> = setOf("all")
    val builtInNames: Set<String> = nonOverridableNames + setOf("build", "clean")
    private val namePattern = Regex("[A-Za-z0-9_.-]+")

    fun isValidName(name: String): Boolean = name.matches(namePattern)

    fun isBuiltIn(name: String): Boolean = name in builtInNames
    fun isOverridable(name: String): Boolean = name !in nonOverridableNames

    fun validateName(name: String) {
        require(isValidName(name)) {
            "Invalid target name `$name`."
        }
    }

    fun validateCustomName(name: String, existing: Set<String> = emptySet()) {
        validateName(name)
        require(isOverridable(name)) { "Target `$name` is reserved." }
        require(name !in existing) { "Target `$name` already exists." }
    }
}
