package io.github.rafap.embuild.cli.ui.textinput

// `cursor` is an index in 0..text.length. Immutable, so copy() is always safe.
data class TextInputState(
    val text: String = "",
    val cursor: Int = 0,
    val error: String? = null,
) {
    fun insert(c: Char) =
        copy(
            text = text.substring(0, cursor) + c + text.substring(cursor),
            cursor = cursor + 1,
            error = null,
        )

    fun backspace() =
        if (cursor == 0) copy(error = null)
        else copy(
            text = text.removeRange(cursor - 1, cursor),
            cursor = cursor - 1,
            error = null,
        )

    fun moveTo(index: Int) =
        copy(cursor = index.coerceIn(0, text.length), error = null)

    fun moveLeft() = moveTo(cursor - 1)

    fun moveRight() = moveTo(cursor + 1)

    fun moveHome() = moveTo(0)

    fun moveEnd() = moveTo(text.length)

    fun skipToNextWord(): TextInputState {
        val end = text.indexOfFirstFrom(cursor) { it.isWhitespace() }
        val start = text.indexOfFirstFrom(end) { !it.isWhitespace() }

        return moveTo(if (start == -1) text.length else start)
    }

    fun skipToPreviousWord(): TextInputState {
        var index = (cursor - 1).coerceAtLeast(0)

        while (index > 0 && text[index - 1].isWhitespace()) index--
        while (index > 0 && !text[index - 1].isWhitespace()) index--

        return moveTo(index)
    }

    fun deleteToStart() =
        copy(text = text.substring(cursor), cursor = 0, error = null)

    fun deleteToEnd() =
        copy(text = text.substring(0, cursor), error = null)

    fun deletePreviousWord(): TextInputState {
        val previous = skipToPreviousWord().cursor

        return copy(
            text = text.removeRange(previous, cursor),
            cursor = previous,
            error = null,
        )
    }

    private fun String.indexOfFirstFrom(
        start: Int,
        predicate: (Char) -> Boolean,
    ): Int {
        if (start < 0) return -1

        for (index in start.coerceAtMost(length) until length) {
            if (predicate(this[index])) return index
        }

        return -1
    }
}