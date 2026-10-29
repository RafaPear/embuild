package io.github.rafap.embuild.utils

import com.akuleshov7.ktoml.Toml
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.encodeToString
import kotlin.reflect.full.companionObject
import kotlin.reflect.full.companionObjectInstance
import kotlin.reflect.full.memberFunctions


inline fun <reified T> T.toToml(): String = Toml.encodeToString(this)
inline fun <reified T> String.fromTomlStr(): T {
    val serializer = T::class.companionObject?.memberFunctions
        ?.find { it.name == "serializer" }
        ?.call(T::class.companionObjectInstance) as? DeserializationStrategy<*>
        ?: throw IllegalArgumentException("No serializer found for class ${T::class.simpleName}")

    return Toml.decodeFromString(serializer, this) as? T
        ?: throw IllegalArgumentException("Failed to deserialize TOML string to ${T::class.simpleName}")
}