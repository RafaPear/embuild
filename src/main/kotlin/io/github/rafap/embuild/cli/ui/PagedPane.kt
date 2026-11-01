package io.github.rafap.embuild.cli.ui

import com.github.ajalt.mordant.animation.animation
import com.github.ajalt.mordant.rendering.Lines
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextStyles.*
import com.github.ajalt.mordant.rendering.Widget
import com.github.ajalt.mordant.table.verticalLayout
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.widgets.Padding
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text
import io.github.rafap.embuild.cli.keyboard.Key
import io.github.rafap.embuild.cli.keyboard.KeyReader.Companion.read
import io.github.rafap.embuild.cli.keyboard.Modifiers

/**
 * A panel holding several [Page]s that the user flips through left and right.
 *
 * - Interactive: ←/→ (or h/l) change page, 1-9 jump to a page, Home/End go to the
 *   first/last page. ↑/↓ (or k/j) scroll a page that is taller than the terminal,
 *   Space/d and u scroll by a screenful. Enter / Esc / q / Ctrl+C close it and
 *   the pane erases itself from the terminal.
 * - Text wraps to the width of the panel, and the panel is re-measured on every redraw.
 * - Otherwise (pipes, CI): every page is printed one after another.
 *
 * Pages are built eagerly by the caller, so any slow work should happen before [show].
 */
class PagedPane(
    terminal: Terminal,
    private val title: String,
    private val pages: List<Page>,
    private val initialIndex: Int = 0,
) : UiElement<Unit>(terminal) {

    class Page(val title: String, val content: Widget)

    class Builder {
        internal val pages = mutableListOf<Page>()

        fun page(title: String, content: () -> Widget) {
            pages += Page(title, content())
        }
    }

    private data class State(val index: Int, val offset: Int = 0)

    /** What the last render of the viewport looked like. */
    private class Scroll {
        var total = 0
        var height = 0
        var offset = 0

        fun signature() = Triple(total, height, offset)
        val scrollable get() = total > height
    }

    /**
     * Shows at most [height] lines of [inner], starting at [offset]. The inner widget is
     * rendered at the width the panel gives us, so wrapping is always correct.
     */
    private class Viewport(
        private val inner: Widget,
        private val offset: Int,
        private val height: Int,
        private val scroll: Scroll,
    ) : Widget by inner {
        // measure() is delegated to the inner widget, so no measurement type is named here.
        override fun render(t: Terminal, width: Int): Lines {
            val all = inner.render(t, width)
            val total = all.lines.size
            val effective = offset.coerceIn(0, maxOf(0, total - height))

            scroll.total = total
            scroll.height = height
            scroll.offset = effective

            if (total <= height) return all
            return Lines(all.lines.subList(effective, effective + height))
        }
    }

    init {
        require(pages.isNotEmpty()) { "pages must not be empty." }
        require(initialIndex in pages.indices) { "initialIndex is out of range." }
    }

    private fun tabLabels(selected: Int): List<String> =
        pages.mapIndexed { index, page ->
            val label = " ${index + 1} ${page.title} "
            if (index == selected) inverse(cyan(bold(label))) else dim(label)
        }

    private fun render(state: State, scroll: Scroll): Widget {
        val size = terminal.updateSize()
        val width: Int = size.width.takeIf { it > 0 } ?: 80
        val height: Int = size.height.takeIf { it > 0 } ?: 24

        // The tab bar wraps when it is wider than the terminal, so count its lines.
        val tabsLength = pages.withIndex().sumOf { (i, p) -> " ${i + 1} ${p.title} ".length + 1 }
        val tabLines = (tabsLength + width - 1) / width
        // tab bar + top and bottom border + one line for the cursor
        val viewHeight = maxOf(3, height - tabLines - 3)

        val page = pages[state.index]
        var hint = "← → page · ↑ ↓ scroll · Enter close"
        if (scroll.scrollable) {
            val first = scroll.offset + 1
            val last = minOf(scroll.offset + scroll.height, scroll.total)
            hint = "← → page · ↑ ↓ scroll ($first-$last/${scroll.total}) · Enter close"
        }

        return verticalLayout {
            cell(Text(tabLabels(state.index).joinToString(" ")))
            cell(
                Panel(
                    content = Viewport(page.content, state.offset, viewHeight, scroll),
                    title = Text(bold("$title · ${page.title}  (${state.index + 1}/${pages.size})")),
                    bottomTitle = Text(dim(hint)),
                    padding = Padding(0, 1, 0, 1), // top, right, bottom, left
                    expand = true,
                )
            )
        }
    }

    override fun renderInteractive() {
        if (pages.size == 1) return renderNonInteractive()

        var state = State(initialIndex)
        val scroll = Scroll()
        val animation = terminal.animation<State> { render(it, scroll) }

        // Draws the state, adopts the clamped scroll offset and redraws once if the
        // scroll hint in the footer was based on stale numbers.
        fun draw() {
            val before = scroll.signature()
            animation.update(state)
            state = state.copy(offset = scroll.offset)
            if (scroll.signature() != before) animation.update(state)
        }

        fun goToPage(index: Int) {
            state = State(index = (index + pages.size) % pages.size)
        }

        fun scrollBy(lines: Int) {
            state = state.copy(offset = (state.offset + lines).coerceAtLeast(0))
        }

        try {
            draw()

            // Never exit the process in here: the raw mode must be closed first.
            terminal.read { key ->
                val modifiers = key.modifiers
                val screenful = maxOf(1, scroll.height - 1)

                when (key) {
                    is Key.Cancel -> return@read true
                    is Key.Escape if !modifiers.ctrl -> return@read true
                    is Key.Enter if modifiers == Modifiers() -> return@read true

                    is Key.Left if modifiers == Modifiers() -> goToPage(state.index - 1)
                    is Key.Right if modifiers == Modifiers() -> goToPage(state.index + 1)
                    is Key.Home if modifiers == Modifiers() -> goToPage(0)
                    is Key.End if modifiers == Modifiers() -> goToPage(pages.lastIndex)
                    is Key.Up if modifiers == Modifiers() -> scrollBy(-1)
                    is Key.Down if modifiers == Modifiers() -> scrollBy(1)

                    is Key.Printable if modifiers == Modifiers() -> {
                        when {
                            key.char == 'h' -> goToPage(state.index - 1)
                            key.char == 'l' -> goToPage(state.index + 1)
                            key.char == 'k' -> scrollBy(-1)
                            key.char == 'j' -> scrollBy(1)
                            key.char == 'u' -> scrollBy(-screenful)
                            key.char == 'd' || key.char == ' ' -> scrollBy(screenful)
                            key.char == 'q' -> return@read true
                            key.char in '1'..'9' && key.char - '1' < pages.size ->
                                goToPage(key.char - '1')

                            else -> return@read false
                        }
                    }

                    else -> return@read false
                }

                draw()
                false
            }
        } finally {
            animation.clear() // erases the pane from the terminal
        }
    }

    override fun renderNonInteractive() {
        pages.forEachIndexed { index, page ->
            terminal.println(
                Panel(
                    content = page.content,
                    title = Text(bold("$title · ${page.title}  (${index + 1}/${pages.size})")),
                    expand = true,
                )
            )
        }
    }

    companion object {
        /**
         * ```
         * terminal.showPages("Project") {
         *     page("Overview") { Text("...") }
         *     page("Modules") { table }
         * }
         * ```
         */
        fun Terminal.showPages(
            title: String,
            initialIndex: Int = 0,
            build: Builder.() -> Unit,
        ) {
            val pages = Builder().apply(build).pages
            PagedPane(this, title, pages, initialIndex).show()
        }
    }
}