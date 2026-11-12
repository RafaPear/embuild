package io.github.rafap.embuild.module.metadata.variables

import io.github.rafap.embuild.error.ErrorCollector

sealed class VariablesException(message: String) : Exception(message) {
    abstract val name: String?

    class CircularReferenceException(override val name: String?, cycle: List<String>) :
        VariablesException("Circular reference in $name: ${cycle.joinToString(" -> ")}")

    class UndefinedReferenceException(override val name: String?, key: String, ref: String) :
        VariablesException("Undefined reference in $name: **'$key'** references undefined variable '$ref'.")

    class IllegalNameException(override val name: String?, key: String) :
        VariablesException("Illegal variable name in $name: **'$key'** is a reserved name and cannot be used.")

    class ConflictingNamesException(
        override val name: String?,   // quem redefine
        other: String,            // quem já definia
        names: Set<String>,
    ) : VariablesException(
        "`$name` redefines ${names.joinToString { "`$it`" }} already defined by `$other`"
    )

    class VerificationFailureException(override val name: String?, val collector: ErrorCollector) :
        VariablesException("Verification failed for variables in $name.")
}