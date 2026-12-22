package dev.prism.android.buddy

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import dev.prism.android.ui.theme.Brand
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws Ace, the mint monkey of the app's own logo, from a [BuddyMotion]. The face sits on a turning ball
 * and every part is lit from the top left, so it reads as 3D. Brushes and paths are made once: a frame
 * makes no garbage worth collecting.
 */
class BuddyArt {
    private val light = Color(0xFFD6F5DC)
    private val fur = Color(0xFF93D9C8)
    private val shade = Color(0xFF4FA9A6)
    private val skin = Color(0xFFFBE3CC)
    private val skinShade = Color(0xFFE9BE9F)
    private val dark = Color(0xFF3A2622)

    private fun ball(x: Float, y: Float, r: Float, a: Color, b: Color, c: Color) =
        Brush.radialGradient(0f to a, 0.5f to b, 1f to c, center = Offset(x - r * 0.35f, y - r * 0.45f), radius = r * 1.55f)

    private val headBrush = ball(0f, 0f, 26f, light, fur, shade)
    private val bodyBrush = ball(50f, 74f, 18f, light, fur, shade)
    private val bellyBrush = ball(50f, 76f, 11f, Color(0xFFFFF3E4), skin, skinShade)
    private val faceBrush = ball(0f, 4f, 21f, Color(0xFFFFF6EA), skin, skinShade)
    private val footBrush = ball(0f, 0f, 7f, Color(0xFFFFF3E4), skin, skinShade)
    private val earBrush = ball(0f, 0f, 9f, light, fur, shade)
    private val phoneBrush = ball(0f, 0f, 8f, Color(0xFFFFB3D3), Brand.pink, Color(0xFFB02A6B))
    private val boxBrush = Brush.linearGradient(listOf(Color(0xFFB9C8FF), Color(0xFF7C7BEA), Brand.violet), Offset(-14f, -9f), Offset(14f, 10f))
    private val fillBrush = Brush.verticalGradient(listOf(Color(0xFF9BF5EE), Brand.teal), -8f, 10f)
    private val lensBrush = Brush.radialGradient(listOf(Color(0x66FFFFFF), Color(0x5546D0C9)), Offset(-3f, -3f), 12f)
    private val path = Path()
    private val face = Path().apply {
        // Two round brows over a wide muzzle, like the logo's face.
        moveTo(0f, -10f)
        cubicTo(5f, -16f, 17f, -14f, 17f, -2f)
        cubicTo(17f, 2f, 21f, 5f, 19f, 10f)
        cubicTo(16f, 19f, 7f, 20.5f, 0f, 20.5f)
        cubicTo(-7f, 20.5f, -16f, 19f, -19f, 10f)
        cubicTo(-21f, 5f, -17f, 2f, -17f, -2f)
        cubicTo(-17f, -14f, -5f, -16f, 0f, -10f)
        close()
    }
    private val star = Path().apply {
        moveTo(0f, -1f); quadraticTo(0.12f, -0.12f, 1f, 0f); quadraticTo(0.12f, 0.12f, 0f, 1f)
        quadraticTo(-0.12f, 0.12f, -1f, 0f); quadraticTo(-0.12f, -0.12f, 0f, -1f); close()
    }

    /** Fills the drawing area with Ace; a jump and the sparks may go a little outside it. */
    fun DrawScope.ace(m: BuddyMotion) {
        val k = size.minDimension / 100f
        withTransform({ translate((size.width - 100f * k) / 2, (size.height - 100f * k) / 2); scale(k, k, Offset.Zero) }) {
            val near = 1f - (m.lift / 26f).coerceIn(0f, 0.6f)
            drawOval(Color.Black.copy(alpha = 0.16f * near), Offset(50f - 19f * near, 94f), Size(38f * near, 5f))
            withTransform({ translate(0f, -m.lift); scale(2f - m.stretch, m.stretch, Offset(50f, 96f)) }) {
                tail(m); legs(); body(); head(m); box(m); arms(m); lens(m)
            }
            notes(m); sparks(m)
        }
    }

    private fun DrawScope.tail(m: BuddyMotion) {
        val s = m.tail
        path.rewind()
        path.moveTo(60f, 86f)
        path.cubicTo(78f, 92f, 90f + s, 80f, 86f + s, 66f)
        path.cubicTo(84f + s * 1.4f, 57f, 92f + s * 1.6f, 52f, 95f + s * 1.5f, 58f)
        drawPath(path, shade, style = Stroke(6.6f, cap = StrokeCap.Round))
        drawPath(path, fur, style = Stroke(4.4f, cap = StrokeCap.Round))
    }

    private fun DrawScope.legs() {
        for (side in SIDES) withTransform({ translate(50f + side * 10f, 91f) }) {
            drawOval(shade, Offset(-6.5f, -7f), Size(13f, 11f))
            drawOval(footBrush, Offset(-7f, -2.5f), Size(14f, 7f))
        }
    }

    private fun DrawScope.body() {
        drawOval(bodyBrush, Offset(33.5f, 56f), Size(33f, 36f))
        drawOval(bellyBrush, Offset(39.5f, 63f), Size(21f, 26f))
    }

    private fun DrawScope.head(m: BuddyMotion) = withTransform({ translate(50f, 38f); rotate(m.tilt, Offset(0f, 22f)) }) {
        val yaw = m.yaw
        val pitch = m.pitch
        // The ears are at the sides of the ball: the one it turns away from comes to the front.
        for (side in SIDES) withTransform({ translate(side * 27f * cos(yaw * 0.6f) - yaw * 4f, 3f - pitch * 3f); scale(1f + side * yaw * 0.16f, 1f, Offset.Zero) }) {
            drawCircle(earBrush, 9f, Offset.Zero)
            drawCircle(skinShade, 5.8f, Offset(side * 0.6f, 0.4f))
            drawCircle(skin, 4.8f, Offset(side * 1f, 1f))
        }
        // The tuft of hair.
        path.rewind()
        path.moveTo(-8f, -22f); path.quadraticTo(-7f - yaw * 2, -31f, -2f - yaw * 3, -30f); path.quadraticTo(-2f, -34f, 4f - yaw * 4, -33f)
        path.quadraticTo(3f, -29f, 9f - yaw * 3, -29f); path.quadraticTo(8f, -25f, 9f, -21f); path.close()
        drawPath(path, fur)
        drawOval(headBrush, Offset(-26.5f, -25f), Size(53f, 49f))

        val fx = yaw * 8f
        val fy = pitch * 6f
        withTransform({ translate(fx, fy); scale(1f - kotlin.math.abs(yaw) * 0.12f, 1f, Offset.Zero) }) {
            drawPath(face, faceBrush)
            val closed = (1f - m.eyes).coerceIn(0f, 1f)
            for (side in SIDES) {
                // Nearer eye a little further out and bigger, as on a ball.
                val s = 1f + side * yaw * 0.14f
                val ex = side * 9f + yaw * 2.4f
                val ey = 0.5f + pitch * 1.5f
                drawOval(Brand.pink.copy(alpha = 0.30f + 0.12f * m.happy), Offset(side * 13.4f + yaw - 3.6f, 7.2f), Size(7.2f, 4.6f))
                val joy = m.happy
                if (joy < 0.95f) {
                    val h = 5.4f * s * (1f - closed) * (1f - joy)
                    if (h > 0.7f) {
                        drawOval(dark, Offset(ex - 4.3f * s, ey - h), Size(8.6f * s, h * 2))
                        drawCircle(Color.White, 1.7f * s * (h / 5.4f).coerceAtMost(1f), Offset(ex - 1.3f * s, ey - h * 0.42f))
                        drawCircle(Color.White.copy(alpha = 0.7f), 0.8f * s * (h / 5.4f).coerceAtMost(1f), Offset(ex + 1.6f * s, ey + h * 0.4f))
                    } else arc(ex, ey, 4f * s, 1.6f, 1f)
                }
                if (joy >= 0.95f) arc(ex, ey + 1f, 4.2f * s, -4.2f, 1f)
                // Eyebrows: up when glad, slanted when worried.
                val by = ey - 8.4f - joy * 1.6f
                drawLine(dark.copy(alpha = 0.55f), Offset(ex - side * 2.6f, by - m.worry * 2.6f), Offset(ex + side * 2.6f, by + 0.6f + m.worry * 1.6f), 1.2f, StrokeCap.Round)
            }
            drawOval(skinShade, Offset(yaw * 3f - 2.6f, 6f), Size(5.2f, 3f))
            drawCircle(dark.copy(alpha = 0.7f), 0.6f, Offset(yaw * 3f - 1.1f, 7.6f))
            drawCircle(dark.copy(alpha = 0.7f), 0.6f, Offset(yaw * 3f + 1.1f, 7.6f))
            arc(yaw * 2.6f, 12.6f, 6f, 4.4f * m.smile, 1f)
        }
        val p = m.phones
        if (p > 0.02f) {
            val up = (1f - p.coerceAtMost(1f)) * 14f
            drawArc(Color(0xFF7A2A66).copy(alpha = p.coerceAtMost(1f)), 188f, 164f, false, Offset(-27.5f - yaw * 1.5f, -27.5f - up), Size(55f, 52f), style = Stroke(3.6f, cap = StrokeCap.Round))
            for (side in SIDES) withTransform({ translate(side * 27.5f * cos(yaw * 0.6f) - yaw * 3f, 3f - up); scale(p * 0.8f, p, Offset.Zero) }) { drawCircle(phoneBrush, 8f, Offset.Zero) }
        }
    }

    /** A curved line from side to side; [bend] below 0 arches up. */
    private fun DrawScope.arc(x: Float, y: Float, half: Float, bend: Float, alpha: Float) {
        path.rewind()
        path.moveTo(x - half, y); path.quadraticTo(x, y + bend, x + half, y)
        drawPath(path, dark.copy(alpha = alpha), style = Stroke(1.5f, cap = StrokeCap.Round))
    }

    private fun DrawScope.arms(m: BuddyMotion) {
        for (side in SIDES) {
            val hx = if (side < 0) m.leftX else m.rightX
            val hy = if (side < 0) m.leftY else m.rightY
            val sx = 50f + side * 13f
            val sy = 66f
            path.rewind()
            path.moveTo(sx, sy)
            path.quadraticTo((sx + hx) / 2 + side * 5f, (sy + hy) / 2 + 4f, hx, hy)
            drawPath(path, shade, style = Stroke(8f, cap = StrokeCap.Round))
            drawPath(path, fur, style = Stroke(6f, cap = StrokeCap.Round))
            drawCircle(skinShade, 4.5f, Offset(hx, hy))
            drawCircle(skin, 3.9f, Offset(hx - 0.4f, hy - 0.5f))
        }
    }

    /** The folder from the logo: arrows fall in, and it fills up with the download. */
    private fun DrawScope.box(m: BuddyMotion) {
        val b = m.box
        if (b < 0.02f) return
        withTransform({ translate(50f, 83f); scale(b, b, Offset(0f, 8f)) }) {
            val fall = (m.rhythm / PI.toFloat()) % 1f
            withTransform({ translate(0f, -23f + fall * 14f) }) {
                val a = sin(fall * PI.toFloat()).coerceIn(0f, 1f)
                path.rewind()
                path.moveTo(-2.2f, -6f); path.lineTo(2.2f, -6f); path.lineTo(2.2f, 0f); path.lineTo(5.6f, 0f); path.lineTo(0f, 6f); path.lineTo(-5.6f, 0f); path.lineTo(-2.2f, 0f); path.close()
                drawPath(path, Brand.sky.copy(alpha = a)); drawPath(path, Color.White.copy(alpha = a * 0.9f), style = Stroke(0.9f))
            }
            drawRoundRect(boxBrush, Offset(-14f, -9f), Size(28f, 19f), CornerRadius(4f))
            clipRect(-12f, 8f - 15f * m.fill, 12f, 8f) { drawRoundRect(fillBrush, Offset(-12f, -7f), Size(24f, 15f), CornerRadius(2.6f)) }
            drawRoundRect(Color.White.copy(alpha = 0.65f), Offset(-14f, -9f), Size(28f, 19f), CornerRadius(4f), style = Stroke(1f))
            drawLine(Color.White, Offset(0f, -4f), Offset(0f, 3f), 1.8f, StrokeCap.Round)
            drawLine(Color.White, Offset(-3f, 0.4f), Offset(0f, 3.4f), 1.8f, StrokeCap.Round)
            drawLine(Color.White, Offset(3f, 0.4f), Offset(0f, 3.4f), 1.8f, StrokeCap.Round)
        }
    }

    private fun DrawScope.lens(m: BuddyMotion) {
        val l = m.lens
        if (l < 0.02f) return
        withTransform({ translate(m.rightX, m.rightY); scale(l, l, Offset.Zero); rotate(m.yaw * 8f, Offset.Zero) }) {
            drawLine(Brand.purple, Offset(0f, 2f), Offset(-3f, -8f), 3.2f, StrokeCap.Round)
            withTransform({ translate(-6f, -18f) }) {
                drawCircle(lensBrush, 10f, Offset.Zero)
                drawCircle(Brand.violet, 10f, Offset.Zero, style = Stroke(2.6f))
                drawArc(Color.White.copy(alpha = 0.9f), 190f, 60f, false, Offset(-6.6f, -6.6f), Size(13.2f, 13.2f), style = Stroke(1.4f, cap = StrokeCap.Round))
            }
        }
    }

    private fun DrawScope.notes(m: BuddyMotion) {
        if (m.notes < 0.02f) return
        for (i in 0..2) {
            val t = (m.rhythm * 0.09f + i / 3f) % 1f
            val a = sin(t * PI.toFloat()) * m.notes
            val side = if (i % 2 == 0) 1f else -1f
            val x = 50f + side * (36f + t * 8f) + sin(t * 9f + i) * 3f
            val y = 44f - t * 40f
            val c = NOTE_COLORS[i].copy(alpha = a)
            drawOval(c, Offset(x - 3f, y - 2f), Size(5.4f, 4f))
            drawLine(c, Offset(x + 1.8f, y), Offset(x + 1.8f, y - 9f), 1.4f, StrokeCap.Round)
            drawLine(c, Offset(x + 1.8f, y - 9f), Offset(x + 5f, y - 6.6f), 1.8f, StrokeCap.Round)
        }
    }

    private fun DrawScope.sparks(m: BuddyMotion) {
        if (m.spark < 0.02f) return
        for (i in 0..5) {
            val turn = i / 6f * 2f * PI.toFloat() + 0.3f
            val r = 43f + 5f * sin(m.time * 3f + i)
            val s = m.spark * (3.2f + 1.6f * sin(m.time * 5f + i * 1.7f))
            withTransform({ translate(50f + cos(turn) * r, 44f + sin(turn) * r * 0.9f); scale(s, s, Offset.Zero) }) { drawPath(star, SPARK_COLORS[i % 3]) }
        }
    }

    private companion object {
        val SIDES = floatArrayOf(-1f, 1f)
        val NOTE_COLORS = listOf(Brand.pink, Brand.violet, Brand.teal)
        val SPARK_COLORS = listOf(Brand.yellow, Brand.pink, Brand.teal)
    }
}
