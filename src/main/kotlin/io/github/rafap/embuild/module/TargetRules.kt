package io.github.rafap.embuild.module

object TargetRules {
    val builtInNames: Set<String> = setOf("all", "build", "clean")
    private val namePattern = Regex("[A-Za-z0-9_.-]+")

    fun isValidName(name: String): Boolean = name.matches(namePattern)

    fun isBuiltIn(name: String): Boolean = name in builtInNames

    fun validateName(name: String) {
        require(isValidName(name)) {
            "Invalid target name `$name`."
        }
    }

    fun validateCustomName(name: String, existing: Set<String> = emptySet()) {
        validateName(name)
        require(!isBuiltIn(name)) {
            "Target `$name` is reserved."
        }
        require(name !in existing) {
            "Target `$name` already exists."
        }
    }
}
