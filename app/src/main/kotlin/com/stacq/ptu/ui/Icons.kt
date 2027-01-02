package com.stacq.ptu.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private val black = SolidColor(Color.Black)

/** One pen weight across the set. [fill] shapes are solid, [cut] is left out of them. */
private fun icon(stroke: String = "", fill: String = "", width: Float = 1.9f): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        if (fill.isNotEmpty()) addPath(
            addPathNodes(fill), pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd, fill = black)
        if (stroke.isNotEmpty()) addPath(
            addPathNodes(stroke), stroke = black, strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }.build()

object Icons {
    private const val HOUSE = "M4 10.6 10.7 4.7a2 2 0 0 1 2.6 0L20 10.6V18a2.4 2.4 0 0 1-2.4 2.4H6.4A2.4 2.4 0 0 1 4 18z"
    val home = icon(HOUSE)
    val homeOn = icon(HOUSE, HOUSE)

    private const val SHEET = "M7.4 3.6h6.2L18.8 8.8v9.2a2.4 2.4 0 0 1-2.4 2.4H7.4A2.4 2.4 0 0 1 5 18V6a2.4 2.4 0 0 1 2.4-2.4z"
    val paper = icon("$SHEET M8.8 12.4h6.2M8.8 16h4")
    val paperOn = icon(SHEET, "$SHEET M8.8 11.5h6.2v1.8H8.8z M8.8 15.1h4v1.8h-4z", 1.2f)

    private const val BOOK = "M12 6.4C10 4.8 7 4.3 3.6 4.7v13.4c3.4-.4 6.4.1 8.4 1.7 2-1.6 5-2.1 8.4-1.7V4.7C17 4.3 14 4.8 12 6.4z"
    val book = icon("$BOOK M12 6.4v13.4")
    val bookOn = icon(BOOK, "$BOOK M11.2 8h1.6v9.4h-1.6z", 1.2f)

    private const val MARK = "M7.6 3.8h8.8a1.8 1.8 0 0 1 1.8 1.8v14.6L12 16.2l-6.2 4V5.6a1.8 1.8 0 0 1 1.8-1.8z"
    val saved = icon(MARK)
    val savedOn = icon(MARK, MARK)

    val plus = icon("M12 5v14M5 12h14", width = 2.2f)
    val search = icon("M10.8 4.2a6.6 6.6 0 1 0 0 13.2 6.6 6.6 0 0 0 0-13.2zM15.7 15.7l4.4 4.4", width = 2.1f)
    val filter = icon("M4.6 7.4h14.8M7.6 12h8.8M10.4 16.6h3.2", width = 2.1f)
    val bell = icon("M6.2 16.8V11a5.8 5.8 0 0 1 11.6 0v5.8l1.4 1H4.8zM10.2 20.4h3.6")
    val back = icon("M14.6 5.4 8 12l6.6 6.6", width = 2.3f)
    val close = icon("M6.4 6.4l11.2 11.2M17.6 6.4 6.4 17.6", width = 2.2f)
    val check = icon("M5 12.6l4.6 4.6L19 7.2", width = 2.3f)
    val next = icon("M9.6 6.2l5.8 5.8-5.8 5.8", width = 2f)

    val more = icon(fill = "M6 10.2a1.8 1.8 0 1 0 0 3.6 1.8 1.8 0 0 0 0-3.6zM12 10.2a1.8 1.8 0 1 0 0 3.6 1.8 1.8 0 0 0 0-3.6zM18 10.2a1.8 1.8 0 1 0 0 3.6 1.8 1.8 0 0 0 0-3.6z")
    val gear = icon("M12 9.1a2.9 2.9 0 1 0 0 5.8 2.9 2.9 0 0 0 0-5.8zM10.6 3.8h2.8l.5 2.3 1.5.9 2.3-.8 1.4 2.5-1.8 1.5v1.8l1.8 1.5-1.4 2.5-2.3-.8-1.5.9-.5 2.3h-2.8l-.5-2.3-1.5-.9-2.3.8-1.4-2.5 1.8-1.5v-1.8L4.9 8.7l1.4-2.5 2.3.8 1.5-.9z")
    val down = icon("M6.2 9.4l5.8 5.8 5.8-5.8", width = 2.2f)
    val save = icon("M12 4.2v10.6M7.4 10.6 12 15.2l4.6-4.6M5 19.6h14", width = 2f)
    val link = icon("M10 13.6a3.7 3.7 0 0 0 5.4.3l2.9-2.9a3.7 3.7 0 0 0-5.2-5.2l-1.4 1.4M14 10.4a3.7 3.7 0 0 0-5.4-.3L5.7 13a3.7 3.7 0 0 0 5.2 5.2l1.4-1.4", width = 2f)
    val eye = icon("M2.8 12S6.2 5.8 12 5.8 21.2 12 21.2 12 17.8 18.2 12 18.2 2.8 12 2.8 12zM12 9.2a2.8 2.8 0 1 0 0 5.6 2.8 2.8 0 0 0 0-5.6z", width = 1.9f)
    val waves = icon("M3.8 9.8a12 12 0 0 1 16.4 0M6.9 13.2a7.5 7.5 0 0 1 10.2 0M10 16.5a3 3 0 0 1 4 0M12 19.5v.02", width = 2.1f)
    val send = icon("M12 15V4.4M7.6 8.6 12 4.2l4.4 4.4M6.6 11.6H6a1.8 1.8 0 0 0-1.8 1.8v4.8A1.8 1.8 0 0 0 6 20h12a1.8 1.8 0 0 0 1.8-1.8v-4.8a1.8 1.8 0 0 0-1.8-1.8h-.6")
    val photo = icon("M6.4 4.4h11.2a2 2 0 0 1 2 2v11.2a2 2 0 0 1-2 2H6.4a2 2 0 0 1-2-2V6.4a2 2 0 0 1 2-2zM4.6 16.2l4.2-4.2 3.6 3.6 2.4-2.4 4.6 4.6M15.4 8.8v.02")
    val scan = icon("M4.4 8.4V6.4a2 2 0 0 1 2-2h2M15.6 4.4h2a2 2 0 0 1 2 2v2M19.6 15.6v2a2 2 0 0 1-2 2h-2M8.4 19.6h-2a2 2 0 0 1-2-2v-2M4.4 12h15.2", width = 2f)
    /** Something is wrong here. */
    val warn = icon("M10.3 4.6a2 2 0 0 1 3.4 0l7.2 12.3a2 2 0 0 1-1.7 3H4.8a2 2 0 0 1-1.7-3zM12 9.3v4.4M12 16.6v.02", width = 2f)
    private const val STAR = "M12 3.8l2.5 5.2 5.7.8-4.1 4 1 5.7L12 16.8l-5.1 2.7 1-5.7-4.1-4 5.7-.8z"
    val star = icon(STAR, width = 1.5f)
    val starOn = icon(STAR, STAR, 1.5f)
    val repeated = icon("M5 10.6a7.2 7.2 0 0 1 13-2.6M18.6 4.4v4h-4M19 13.4a7.2 7.2 0 0 1-13 2.6M5.4 19.6v-4h4", width = 2f)
    val find = icon("M11.6 20.4H7.4A2.4 2.4 0 0 1 5 18V6a2.4 2.4 0 0 1 2.4-2.4h6.2L18.8 8.8v1.8M8.8 9.4h3M15.4 13a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM17.6 18.2l2.6 2.6")
    private const val CELL = "h3.4a1.4 1.4 0 0 1 1.4 1.4v3.4a1.4 1.4 0 0 1-1.4 1.4h-3.4a1.4 1.4 0 0 1-1.4-1.4v-3.4a1.4 1.4 0 0 1 1.4-1.4z"
    val grid = icon("M5.8 4.4${CELL}M14.8 4.4${CELL}M5.8 13.4${CELL}M14.8 13.4${CELL}")
    val bin = icon("M4.8 6.8h14.4M9.4 6.6V4.4h5.2v2.2M6.8 6.8l.8 11.6a1.8 1.8 0 0 0 1.8 1.7h5.2a1.8 1.8 0 0 0 1.8-1.7l.8-11.6")
}
