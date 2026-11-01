package io.github.rafap.embuild.module

import io.github.rafap.embuild.module.metadata.variables.Variables
import kotlin.test.Test
import kotlin.test.assertEquals

class VariablesTest {
    @Test
    fun referencesExpandInOrder() {
        val variables = Variables("test")
        variables["CC"] = "clang"
        variables["CFLAGS"] = "-Wall"
        variables["COMMAND"] = "\${CC} \${CFLAGS}"

        assertEquals("clang -Wall", variables.resolveJoined("COMMAND"))
    }
}
