package com.jeiel85.ssokssok.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.jeiel85.ssokssok.core.FALL
import com.jeiel85.ssokssok.core.Guest
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** The meadow's greens, the letters, the panels, and the two colours of the foods. */
val GRASS = Color(0xFF9AD672)
val GRASS_DEEP = Color(0xFF6DBB58)
val INK = Color(0xFF2F4A1E)
val PANEL = Color(0xFFFFFBEA)
val LEAF = Color(0xFF3E8E3A)
val NUT = Color(0xFF9A5B2B)
val CARROT = Color(0xFFE8731E)
val TINTS = listOf(NUT, CARROT)

class Art(val burrow: ImageBitmap, val animals: List<ImageBitmap>, val foods: List<ImageBitmap>)

/** Where the hole is in the picture of the mound, as parts of its width and height: its middle and its half-widths. */
private const val HOLE_X = .484f
private const val HOLE_Y = .60f
private const val HOLE_RX = .16f
private const val HOLE_RY = .158f
/** How wide each animal is drawn, as a part of the mound's width, and how far down its picture its paws are. */
private val WIDTHS = listOf(.68f, .50f)
private val PAWS = listOf(.70f, .80f)

fun DrawScope.meadow() {
    drawRect(Brush.verticalGradient(listOf(GRASS, GRASS_DEEP)))
    // A few lighter patches, the same every time.
    for (i in 0 until 9) {
        val x = size.width * ((i * 37 % 100) / 100f); val y = size.height * ((i * 61 % 100) / 100f)
        drawCircle(Color.White.copy(alpha = .07f), size.minDimension * (.10f + (i % 3) * .05f), Offset(x, y))
    }
}

/**
 * A burrow filling the canvas: the mound at its foot and, if someone is in it, the animal as far out as it is at `time` (in ticks).
 * The animal is drawn over the mound, cut off where the front of the hole is.
 */
fun DrawScope.burrow(art: Art, guest: Guest?, time: Float) {
    val w = size.width; val h = size.height
    val mw = minOf(w * .98f, h / .98f); val mh = mw * art.burrow.height / art.burrow.width
    val left = (w - mw) / 2; val top = h - mh - h * .02f
    val at = IntOffset(left.roundToInt(), top.roundToInt()); val big = IntSize(mw.roundToInt(), mh.roundToInt())
    drawImage(art.burrow, dstOffset = at, dstSize = big)
    val out = guest?.out(time) ?: 0f; if (guest == null || out <= 0f) return
    val cx = left + mw * HOLE_X; val cy = top + mh * HOLE_Y; val rx = mw * HOLE_RX; val ry = mh * HOLE_RY
    val pic = art.animals[guest.kind]; val aw = mw * WIDTHS[guest.kind]; val ah = aw * pic.height / pic.width
    // Handed the wrong food it shakes its head on the way down; with the right one it gives a little hop.
    val dx = if (guest.wrong) sin((time - guest.until) / FALL * 3 * PI).toFloat() * aw * .07f else 0f
    val hop = if (guest.fed) sin(((time - (guest.until - com.jeiel85.ssokssok.core.CHEER)) / 4f).coerceIn(0f, 1f) * PI).toFloat() * ah * .06f else 0f
    val y = cy + ry * .9f - ah * .86f * out - hop
    // It shows above the middle of the hole and inside the hole, and nowhere else: so it stands in the hole, behind the grass in front of it.
    val above = Path().apply { addRect(Rect(left - mw, top - mw * 2, left + mw * 2, cy)) }; val hole = Path().apply { addOval(Rect(cx - rx, cy - ry, cx + rx, cy + ry)) }
    clipPath(Path.combine(PathOperation.Union, above, hole)) {
        drawImage(pic, dstOffset = IntOffset((cx - aw / 2 + dx).roundToInt(), y.roundToInt()), dstSize = IntSize(aw.roundToInt(), ah.roundToInt()))
        if (guest.fed) {
            val food = art.foods[guest.kind]; val fw = aw * .36f; val fh = fw * food.height / food.width
            drawImage(food, dstOffset = IntOffset((cx - fw / 2).roundToInt(), (y + ah * PAWS[guest.kind] - fh * .6f).roundToInt()), dstSize = IntSize(fw.roundToInt(), fh.roundToInt()))
        }
    }
}
