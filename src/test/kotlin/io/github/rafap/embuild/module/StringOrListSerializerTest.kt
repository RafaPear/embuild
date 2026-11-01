package io.github.rafap.embuild.module

import com.akuleshov7.ktoml.Toml
import io.github.rafap.embuild.module.metadata.variables.StringOrListSerializer
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals

class StringOrListSerializerTest {
    @Serializable
    private data class Values(
        @Serializable(with = StringOrListSerializer::class)
        val values: List<String>,
    )

    @Test
    fun readsScalarStringAsSingleElementList() {
        val values = Toml.decodeFromString(Values.serializer(), "values = \"gcc\"")

        assertEquals(listOf("gcc"), values.values)
    }

    @Test
    fun readsArrayAsList() {
        val values = Toml.decodeFromString(Values.serializer(), "values = [\"-Wall\", \"-O2\"]")

        assertEquals(listOf("-Wall", "-O2"), values.values)
    }

    @Test
    fun writesSingleElementAsString() {
        val output = Toml.encodeToString(Values.serializer(), Values(listOf("gcc")))

        assertEquals("values = \"gcc\"", output)
    }

    @Test
    fun writesMultipleElementsAsArray() {
        val output = Toml.encodeToString(Values.serializer(), Values(listOf("-Wall", "-O2")))

        assertEquals("values = [ \"-Wall\", \"-O2\" ]", output)
    }

    @Test
    fun writesEmptyListAsArray() {
        val output = Toml.encodeToString(Values.serializer(), Values(emptyList()))

        assertEquals("values = [ ]", output)
    }
}
