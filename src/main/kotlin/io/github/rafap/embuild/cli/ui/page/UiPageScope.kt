package io.github.rafap.embuild.cli.ui.page

@UiPageScopeDsl
class UiPageScope<C : Any>(
    builder: UiPageScope<C>.() -> Unit,
) {
    private var rootPage: UiPage<C>? = null
    private var currentPage: UiPage<C>? = null

    init {
        builder()
    }

    fun page(element: (C) -> C?): UiPage<C> = UiPage(element = element)

    infix fun UiPage<C>.then(nextPage: UiPage<C>): UiPage<C> {
        val current = this@UiPageScope.currentPage

        if (this@UiPageScope.rootPage == null) {
            this@UiPageScope.rootPage = this
        } else if (current != null && current !== this) {
            current.then(this)
        }

        this.then(nextPage)
        this@UiPageScope.currentPage = nextPage

        return nextPage
    }

    fun build(): UiPage<C> = checkNotNull(rootPage) {
        "No pages defined in UiPageScope."
    }
}

fun <C : Any> buildPage(
    builder: UiPageScope<C>.() -> Unit,
): UiPage<C> = UiPageScope(builder).build()