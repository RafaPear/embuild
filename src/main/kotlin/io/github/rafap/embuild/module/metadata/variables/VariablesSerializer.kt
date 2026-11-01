package io.github.rafap.embuild.module.metadata.variables

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

object VariablesSerializer : KSerializer<Variables> {

    private val delegate = MapSerializer(
        String.serializer(),
        StringOrListSerializer
    )

    override val descriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: Variables) =
        delegate.serialize(encoder, value.toMap())

    override fun deserialize(decoder: Decoder): Variables =
        Variables(initial = delegate.deserialize(decoder))
}