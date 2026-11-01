package io.github.rafap.embuild.module.metadata.variables

import io.github.rafap.embuild.error.ErrorCollector
import io.github.rafap.embuild.error.ErrorCollector.Companion.globalCollector
import kotlinx.serialization.Serializable

@Serializable(with = VariablesSerializer::class)
class Variables(
    private val name: String? = null,
    initial: Map<String, List<String>> = emptyMap(),
) : Iterable<Map.Entry<String, List<String>>> {

    private val values = linkedMapOf<String, List<String>>()

    init {
        initial.forEach { (k, v) -> this[k] = v }
    }

    operator fun get(key: String): List<String>? = values[normalize(key)]

    operator fun set(key: String, value: List<String>) {
        values[normalize(key)] = value
    }

    operator fun set(key: String, value: String) {
        values[normalize(key)] = listOf(value)
    }

    operator fun contains(key: String): Boolean = normalize(key) in values

    fun remove(key: String): List<String>? = values.remove(normalize(key))

    val size: Int get() = values.size
    fun isEmpty(): Boolean = values.isEmpty()

    /** Returns a new Variables; entries from [other] win on conflict. */
    operator fun plus(other: Variables): Variables =
        Variables(name, values).also { result -> other.forEach { (k, v) -> result[k] = v } }

    fun toMap(): Map<String, List<String>> = values.toMap()

    /** Normalized names present in both objects. */
    fun commonNames(other: Variables): Set<String> = values.keys intersect other.values.keys

    /** Emits errors to the global collector for undefined references and cycles. */
    fun verify(): Variables {
        val collector = ErrorCollector()
        val done = mutableSetOf<String>()

        fun check(key: String, path: List<String>) {
            if (key in path) {
                val cycle = path.dropWhile { it != key } + key
                collector.emit(VariablesException.CircularReferenceException(name, cycle))
                return
            }
            if (key in done) return

            for (ref in values.getValue(key).flatMap(::referencesIn).distinct()) {
                if (ref in values) {
                    check(ref, path + key)
                } else {
                    collector.emit(VariablesException.UndefinedReferenceException(name, key, ref))
                }
            }
            done += key
        }

        values.keys.forEach { check(it, emptyList()) }

        if (collector.hasErrors) {
            globalCollector.emit(VariablesException.VerificationFailureException(name, collector))
        }
        return this
    }

    /** Emits an error if [other] defines names that this object already defines. */
    fun checkConflicts(other: Variables): Variables {
        val shared = commonNames(other)
        if (shared.isNotEmpty()) {
            val collector = ErrorCollector()
            collector.emit(VariablesException.ConflictingNamesException(other.name, name ?: "null", shared))
            globalCollector.emit(VariablesException.VerificationFailureException(name, collector))
        }
        return this
    }

    /** Value list of [key] with all `${...}` replaced, or `null` if it doesn't exist. */
    fun resolve(key: String): List<String>? {
        val k = normalize(key)
        return values[k]?.map { expand(it, listOf(k)) }
    }

    /** Resolved value joined with spaces, handy for flags in commands. */
    fun resolveJoined(key: String): String? = resolve(key)?.joinToString(" ")

    private fun expand(text: String, path: List<String>): String =
        REFERENCE.replace(text) { match ->
            val ref = normalize(match.groupValues[1])
            val raw = values[ref]
                ?: error("`${path.lastOrNull() ?: text}` references undefined variable `$ref`")
            check(ref !in path) { "Circular reference: ${(path + ref).joinToString(" -> ")}" }
            raw.joinToString(" ") { expand(it, path + ref) }
        }

    /** Replaces `${...}` in [text] using this object's variables. */
    fun expand(text: String): String = expand(text, emptyList())

    override fun iterator(): Iterator<Map.Entry<String, List<String>>> = values.entries.iterator()

    override fun toString(): String = values.toString()

    companion object {
        private val REFERENCE = Regex("""\$\{([^}]+)}""")

        private fun referencesIn(text: String): List<String> =
            REFERENCE.findAll(text).map { normalize(it.groupValues[1]) }.toList()

        fun normalize(key: String): String =
            key.trim().replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").uppercase().replace(Regex("[^A-Z0-9_]"), "_")
    }
}