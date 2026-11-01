package io.github.rafap.embuild.module.metadata

import io.github.rafap.embuild.module.metadata.variables.MakeVariable

object MakeMetadataParser {
    private val DOC_LINE = Regex("""^\s*#\s*;;\s*(.*)$""")
    private val VARIABLE =
        Regex("""^\s*([A-Za-z_][A-Za-z0-9_.]*)\s*(?:\?=|::=|:=|=)\s*(.*?)\s*$""")
    private val TARGET = Regex("""^\s*([a-zA-Z0-9_.-]+)\s*:(?!=)""")
    private val SUPPORTED = setOf("doc", "description", "usage")

    private class DocLine(val number: Int, val text: String)

    private class Section(val line: Int, val key: String, first: String) {
        val text = mutableListOf(first)
        val value: String?
            get() = text.map(String::trim)
                .filter(String::isNotBlank)
                .joinToString("\n")
                .ifBlank { null }
    }

    private class Doc(
        val description: String?,
        val usage: String?,
        val usageLine: Int?,
        val references: Set<String>,
    )

    fun parse(makefile: String, knownModules: Set<String>): MakeMetadata {
        val targets = mutableListOf<MakeTarget>()
        val variables = mutableListOf<MakeVariable>()
        val block = mutableListOf<DocLine>()

        // Consumes the pending doc block, attaching it to `declaration`.
        fun flush(declaration: String?) {
            if (block.isEmpty()) return
            val firstLine = block.first().number
            val doc = parseDoc(block.toList(), knownModules)
            block.clear()
            if (doc == null) return

            val variable = declaration?.let(VARIABLE::matchEntire)
            val target = declaration?.let(TARGET::find)

            when {
                variable != null -> {
                    if (doc.usage != null) {
                        throw MakeMetadataException(
                            doc.usageLine ?: firstLine,
                            "@usage is only supported on targets, not on variables.",
                        )
                    }
                    variables += MakeVariable(
                        name = variable.groupValues[1],
                        defaultValue = variable.groupValues[2],
                        description = doc.description,
                        references = doc.references,
                    )
                }

                target != null -> targets += MakeTarget(
                    name = target.groupValues[1],
                    description = doc.description,
                    usage = doc.usage,
                    references = doc.references,
                )

                else -> throw MakeMetadataException(
                    firstLine,
                    "@doc block is not followed by a target or a variable.",
                )
            }
        }

        for ((index, line) in makefile.lines().withIndex()) {
            val doc = DOC_LINE.matchEntire(line)
            when {
                doc != null -> block += DocLine(index + 1, doc.groupValues[1].trim())
                line.isBlank() -> Unit // blank lines may separate doc and declaration
                else -> flush(line)
            }
        }
        flush(null) // dangling block at EOF

        return MakeMetadata(targets, variables)
    }

    private fun parseDoc(block: List<DocLine>, known: Set<String>): Doc? {
        val sections = parseSections(block)
        if (sections.none { it.key == "doc" }) return null

        sections.firstOrNull { it.key !in SUPPORTED }?.let {
            throw MakeMetadataException(
                it.line,
                "Unknown directive '@${it.key}'. Supported: " +
                        SUPPORTED.joinToString(", ") { key -> "@$key" } + ".",
            )
        }

        fun single(key: String): Section? {
            val found = sections.filter { it.key == key }
            if (found.size > 1) {
                throw MakeMetadataException(found[1].line, "Duplicate @$key directive.")
            }
            return found.firstOrNull()
        }

        val description = single("description")
        val usage = single("usage")

        return Doc(
            description = description?.value,
            usage = usage?.value,
            usageLine = usage?.line,
            references = listOfNotNull(description, usage)
                .flatMap { checkReferences(it, known) }
                .toSet(),
        )
    }

    private fun parseSections(block: List<DocLine>): List<Section> {
        val sections = mutableListOf<Section>()
        for (line in block) {
            if (line.text.startsWith("@")) {
                val key = line.text.drop(1).takeWhile { !it.isWhitespace() }
                val value = line.text.drop(1 + key.length).trim()
                sections += Section(line.number, key, value)
            } else if (line.text.isNotBlank()) {
                val current = sections.lastOrNull() ?: throw MakeMetadataException(
                    line.number,
                    "Text '${line.text}' must follow a directive such as @doc.",
                )
                current.text += line.text
            }
        }
        return sections
    }

    private fun checkReferences(section: Section, known: Set<String>): Set<String> {
        val references = ModuleReferences.find(section.value ?: return emptySet())
        references.firstOrNull { it !in known }?.let { unknown ->
            throw MakeMetadataException(
                section.line,
                "Unknown module '@$unknown' referenced in @${section.key}. " +
                        "Known modules: ${known.sorted().joinToString().ifEmpty { "none" }}.",
            )
        }
        return references
    }
}