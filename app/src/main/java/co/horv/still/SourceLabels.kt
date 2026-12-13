package co.horv.still

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

internal enum class RowIcon { Temperature, Sun, Rail }

internal val Source.icon: RowIcon? get() = when {
    url?.startsWith("https://api.open-meteo.com/") == true -> when {
        values.first().contains("daily.sunrise") -> RowIcon.Sun
        values.first().contains("temperature_2m") -> RowIcon.Temperature
        else -> null
    }
    url?.startsWith("https://api.septa.org/") == true -> RowIcon.Rail
    else -> null
}

internal fun Source.displayTitle() = when (icon) {
    RowIcon.Temperature -> "Weather · $title"
    RowIcon.Rail -> "SEPTA · ${title.removePrefix("SEPTA · ")}"
    else -> title
}

internal fun Source.homeTitle() = when (icon) {
    RowIcon.Sun -> title.removePrefix("Sun · ")
    RowIcon.Rail -> "SEPTA"
    else -> title
}

@Composable
internal fun SourceIcon(icon: RowIcon, ink: Color) {
    Canvas(Modifier.size(17.dp)) {
        scale(size.width / 24, pivot = Offset.Zero) {
            val stroke = Stroke(1.8f, cap = StrokeCap.Round)
            fun line(x: Float, y: Float, x2: Float, y2: Float) =
                drawLine(ink, Offset(x, y), Offset(x2, y2), 1.8f, StrokeCap.Round)
            when (icon) {
                RowIcon.Sun -> {
                    drawCircle(ink, 5f, Offset(12f, 12f), style = stroke)
                    repeat(8) { rotate(45f * it, Offset(12f, 12f)) { line(12f, 1f, 12f, 3f) } }
                }
                RowIcon.Temperature -> {
                    drawArc(ink, 180f, 180f, false, Offset(9f, 2f), Size(6f, 6f), style = stroke)
                    line(9f, 5f, 9f, 13f); line(15f, 5f, 15f, 13f)
                    drawArc(ink, -53f, 286f, false, Offset(7f, 12f), Size(10f, 10f), style = stroke)
                    line(12f, 10f, 12f, 17f); drawCircle(ink, 2f, Offset(12f, 17f))
                }
                RowIcon.Rail -> {
                    drawRoundRect(ink, Offset(5f, 2f), Size(14f, 16f), CornerRadius(3f), style = stroke)
                    line(5f, 10f, 19f, 10f); line(9f, 18f, 6f, 22f); line(15f, 18f, 18f, 22f)
                    for (x in listOf(9f, 15f)) drawCircle(ink, 1.2f, Offset(x, 14f))
                }
            }
        }
    }
}
