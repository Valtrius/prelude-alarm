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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Space on both sides of a timeline. */
val TimelineEdge = 16.dp

/** Width kept between the times and the steps for the line that links them. */
val SpineWidth = 40.dp

/** How far the branch of what happens instead is from the spine, on the side of the times. */
private val BranchGap = 28.dp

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
    onBranch: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.fillMaxWidth().spine(gutter, above, below, mark, onBranch).heightIn(min = 48.dp).padding(horizontal = TimelineEdge, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (time == null) Spacer(Modifier.width(gutter)) else Text(time, style = timeStyle, modifier = Modifier.width(gutter))
        Spacer(Modifier.width(SpineWidth))
        content()
    }
}

/** Draws the line that links a step to the previous and next ones, and the step's mark, on the branch rather than the spine if [onBranch]. */
@Composable
fun Modifier.spine(gutter: Dp, above: Link?, below: Link?, mark: StepMark? = null, onBranch: Boolean = false): Modifier {
    val solid = MaterialTheme.colorScheme.primary
    val dashed = MaterialTheme.colorScheme.outline
    return drawBehind {
        val x = (spineCenter(gutter) - if (onBranch) BranchGap else 0.dp).toPx()
        val middle = size.height / 2
        if (above != null) link(above, x, 0f, middle, solid, dashed)
        if (below != null) link(below, x, middle, size.height, solid, dashed)
        if (mark != null) {
            drawCircle(mark.fill, (mark.radius + 1.dp).toPx(), Offset(x, middle))
            drawCircle(mark.color, mark.radius.toPx(), Offset(x, middle), style = Stroke(2.dp.toPx()))
        }
    }
}

private fun spineCenter(gutter: Dp) = TimelineEdge + gutter + SpineWidth / 2

/** Draws the branch where it leaves the spine if it [starts] there, or as it goes along it. */
@Composable
fun Modifier.branch(gutter: Dp, starts: Boolean): Modifier {
    val color = MaterialTheme.colorScheme.outline
    return drawBehind {
        val spine = spineCenter(gutter).toPx()
        val branch = spine - BranchGap.toPx()
        if (starts) {
            val curve = Path().apply {
                moveTo(spine, 0f)
                cubicTo(spine, size.height / 2, branch, size.height / 2, branch, size.height)
            }
            drawDashed(curve, color)
        } else {
            link(Link.DASHED, branch, 0f, size.height, color, color)
        }
    }
}

fun DrawScope.drawDashed(path: Path, color: Color) {
    val length = PathMeasure().apply { setPath(path, forceClosed = false) }.length
    drawPath(path, color, style = Stroke(2.dp.toPx(), pathEffect = dashes(length)))
}

fun DrawScope.drawDashed(from: Offset, to: Offset, color: Color) =
    drawLine(color, from, to, 2.dp.toPx(), pathEffect = dashes((to - from).getDistance()))

/** Fitted to [length] to begin and end halfway through a dash, so that lines that follow one another look like a single one. */
private fun DrawScope.dashes(length: Float): PathEffect {
    val period = (length / (length / 8.dp.toPx()).roundToInt().coerceAtLeast(1)).coerceAtLeast(1f)
    return PathEffect.dashPathEffect(floatArrayOf(period / 2, period / 2), phase = period / 4)
}

fun DrawScope.link(link: Link, x: Float, from: Float, to: Float, solid: Color, dashed: Color) {
    when (link) {
        Link.SOLID -> drawLine(solid.copy(alpha = 0.5f), Offset(x, from), Offset(x, to), 2.dp.toPx())
        Link.DASHED -> drawDashed(Offset(x, from), Offset(x, to), dashed)
    }
}
