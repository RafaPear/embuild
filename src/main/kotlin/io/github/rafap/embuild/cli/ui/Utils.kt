package io.github.rafap.embuild.cli.ui

import com.github.ajalt.mordant.rendering.BorderType
import com.github.ajalt.mordant.rendering.TextAlign
import com.github.ajalt.mordant.rendering.TextAlign.CENTER
import com.github.ajalt.mordant.rendering.TextStyle
import com.github.ajalt.mordant.rendering.Widget
import com.github.ajalt.mordant.widgets.Padding
import com.github.ajalt.mordant.widgets.Panel

fun panel(
    title: Widget? = null,
    bottomTitle: Widget? = null,
    expand: Boolean = false,
    padding: Padding = Padding(1, 1, 1, 1),
    borderType: BorderType? = BorderType.ROUNDED,
    titleAlign: TextAlign = CENTER,
    bottomTitleAlign: TextAlign = titleAlign,
    borderStyle: TextStyle? = null,
    titlePadding: Int? = null,
    content: () -> Widget,
): Panel {
    return Panel(
        title = title,
        bottomTitle = bottomTitle,
        expand = expand,
        padding = padding,
        borderType = borderType,
        titleAlign = titleAlign,
        bottomTitleAlign = bottomTitleAlign,
        borderStyle = borderStyle,
        titlePadding = titlePadding,
        content = content(),
    )
}