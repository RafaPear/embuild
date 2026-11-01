package io.github.rafap.embuild.module.metadata.variables

import com.akuleshov7.ktoml.exceptions.TomlDecodingException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Accepts a single TOML string or an array of strings.
 *
 * A one-element list is emitted as a string to keep generated TOML compact;
 * empty and multi-element lists are emitted as arrays.
 */
@Suppress("OPT_IN_TO_INHERITANCE_ERROR")
object StringOrListSerializer : KSerializer<List<String>> {
    private val list = ListSerializer(String.serializer())

    override val descriptor: SerialDescriptor = object : SerialDescriptor by list.descriptor {
        override val isInline: Boolean = true
    }

    override fun serialize(encoder: Encoder, value: List<String>) {
        if (value.size == 1) {
            encoder.encodeString(value.first())
            return
        }

        encoder.encodeSerializableValue(list, value)
    }

    override fun deserialize(decoder: Decoder): List<String> =
        try {
            listOf(decoder.decodeString())
        } catch (_: TomlDecodingException) {
            list.deserialize(decoder)
        }
}
