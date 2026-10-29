package io.github.rafap.embuild.cli.ui.page

import io.github.rafap.embuild.cli.ui.GoBackException
import kotlin.reflect.KParameter
import kotlin.reflect.jvm.isAccessible

@UiPageScopeDsl
class UiPage<C : Any>(
    val element: (C) -> C?,
) {
    private var backPage: UiPage<C>? = null
    private var nextPage: UiPage<C>? = null
    private var rootPage: UiPage<C> = this

    fun show(context: C): C? = try {
        rootPage.execute(context)
    } catch (_: GoBackException) {
        null
    }

    inline fun <reified R : C> show(): C? {
        val ctor = R::class.constructors.firstOrNull { constructor ->
            constructor.parameters.all { parameter ->
                parameter.kind == KParameter.Kind.VALUE && parameter.isOptional
            }
        } ?: throw IllegalArgumentException(
            "Class ${R::class.simpleName} must have a no-arg constructor " +
                    "or a constructor with only optional parameters."
        )

        ctor.isAccessible = true
        return show(ctor.callBy(emptyMap()))
    }

    private fun execute(context: C): C? =
        try {
            val result = element(context) ?: return null
            val next = nextPage ?: return result
            next.execute(result)
        } catch (_: GoBackException) {
            backPage?.execute(context)
        }

    fun then(nextPage: UiPage<C>): UiPage<C> {
        require(nextPage !== this) {
            "A page cannot navigate to itself."
        }
        require(this.nextPage == null) {
            "This page already has a next page."
        }

        var current: UiPage<C>? = this
        while (current != null) {
            require(current !== nextPage) {
                "Linking these pages would create a navigation cycle."
            }
            current = current.backPage
        }

        nextPage.backPage = this
        nextPage.rootPage = rootPage
        this.nextPage = nextPage

        return nextPage
    }
}

