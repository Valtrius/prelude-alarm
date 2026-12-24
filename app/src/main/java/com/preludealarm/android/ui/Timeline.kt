package com.preludealarm.android.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Space on both sides of a timeline. */
val TimelineEdge = 16.dp

/** Width kept between the times and the steps for the line that links them. */
val SpineWidth = 40.dp

/** How the spine reaches a step: its time is known, or depends on whether the alarm is dismissed, and when. */
enum class Link { SOLID, DASHED }

/** The mark of a step on the spine, hollow when [fill] is the color behind it. */
class StepMark(val color: Color, val fill: Color = color, val radius: Dp = 5.dp)

val timelineTimeStyle: TextStyle
    @Composable get() = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum", textAlign = TextAlign.End)

/** The width that fits the widest of [times]. */
@Composable
fun timelineGutter(times: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    val style = timelineTimeStyle.copy(fontWeight = FontWeight.Medium)
    return with(LocalDensity.current) { times.maxOf { measurer.measure(it, style).size.width }.toDp() }
}

@Composable
fun TimelineRow(
    time: String?,
    gutter: Dp,
    above: Link?,
    below: Link?,
    mark: StepMark,
    modifier: Modifier = Modifier,
    timeStyle: TextStyle = timelineTimeStyle,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.fillMaxWidth().spine(gutter, above, below, mark).heightIn(min = 48.dp).padding(horizontal = TimelineEdge, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (time == null) Spacer(Modifier.width(gutter)) else Text(time, style = timeStyle, modifier = Modifier.width(gutter))
        Spacer(Modifier.width(SpineWidth))
        content()
    }
}

/** Draws the line that links a step to the previous and next ones, and the step's mark. */
@Composable
fun Modifier.spine(gutter: Dp, above: Link?, below: Link?, mark: StepMark? = null): Modifier {
    val solid = MaterialTheme.colorScheme.primary
    val dashed = MaterialTheme.colorScheme.outline
    return drawBehind {
        val x = (TimelineEdge + gutter + SpineWidth / 2).toPx()
        val middle = size.height / 2
        if (above != null) link(above, x, 0f, middle, solid, dashed)
        if (below != null) link(below, x, middle, size.height, solid, dashed)
        if (mark != null) {
            drawCircle(mark.fill, (mark.radius + 1.dp).toPx(), Offset(x, middle))
            drawCircle(mark.color, mark.radius.toPx(), Offset(x, middle), style = Stroke(2.dp.toPx()))
        }
    }
}

fun DrawScope.link(link: Link, x: Float, from: Float, to: Float, solid: Color, dashed: Color) {
    val width = 2.dp.toPx()
    when (link) {
        Link.SOLID -> drawLine(solid.copy(alpha = 0.5f), Offset(x, from), Offset(x, to), width)
        Link.DASHED -> drawLine(dashed, Offset(x, from), Offset(x, to), width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
    }
}
