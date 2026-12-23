package br.com.camera.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.camera.app.camera.LevelState
import br.com.camera.app.model.GridOverlayType
import br.com.camera.app.ui.theme.CameraColors
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CompositionGridOverlay(
    gridType: GridOverlayType,
    modifier: Modifier = Modifier
) {
    if (gridType == GridOverlayType.NONE) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val lineColor = Color.White.copy(alpha = 0.28f)
        val accentColor = CameraColors.Amber.copy(alpha = 0.45f)
        val stroke = 1.dp.toPx()

        when (gridType) {
            GridOverlayType.THIRDS -> {
                drawLine(lineColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
                drawLine(lineColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), stroke)
                drawLine(lineColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
                drawLine(lineColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), stroke)

                // Subtle golden power-point intersections
                val pts = listOf(
                    Offset(w / 3f, h / 3f),
                    Offset(w * 2f / 3f, h / 3f),
                    Offset(w / 3f, h * 2f / 3f),
                    Offset(w * 2f / 3f, h * 2f / 3f)
                )
                pts.forEach { drawCircle(accentColor, radius = 3.dp.toPx(), center = it) }
            }

            GridOverlayType.GOLDEN_SPIRAL -> {
                val phi = 0.618f
                val invPhi = 1f - phi
                drawLine(lineColor, Offset(w * phi, 0f), Offset(w * phi, h), stroke)
                drawLine(lineColor, Offset(w * invPhi, 0f), Offset(w * invPhi, h), stroke)
                drawLine(lineColor, Offset(0f, h * phi), Offset(w, h * phi), stroke)
                drawLine(lineColor, Offset(0f, h * invPhi), Offset(w, h * invPhi), stroke)

                // Graceful spiral arc visual guide
                val path = Path().apply {
                    moveTo(0f, h)
                    cubicTo(0f, h * 0.25f, w * 0.25f, 0f, w, 0f)
                    cubicTo(w, h * 0.62f, w * 0.68f, h, w * 0.38f, h)
                    cubicTo(w * 0.22f, h, w * 0.22f, h * 0.56f, w * 0.42f, h * 0.56f)
                    cubicTo(w * 0.56f, h * 0.56f, w * 0.60f, h * 0.40f, w * 0.54f, h * 0.36f)
                }
                drawPath(path, accentColor, style = Stroke(width = 1.6.dp.toPx()))
            }

            GridOverlayType.SYMMETRY -> {
                val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                drawLine(accentColor, Offset(w / 2f, 0f), Offset(w / 2f, h), stroke, pathEffect = dash)
                drawLine(lineColor, Offset(0f, h / 2f), Offset(w, h / 2f), stroke, pathEffect = dash)
                drawCircle(accentColor, radius = 26.dp.toPx(), center = Offset(w / 2f, h / 2f), style = Stroke(stroke))
            }

            GridOverlayType.PORTRAIT -> {
                // Eye-line upper third
                drawLine(
                    accentColor,
                    Offset(w * 0.12f, h * 0.31f),
                    Offset(w * 0.88f, h * 0.31f),
                    1.3.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                )
                // Head oval silhouette guide
                drawOval(
                    color = Color.White.copy(alpha = 0.36f),
                    topLeft = Offset(w * 0.33f, h * 0.18f),
                    size = Size(w * 0.34f, h * 0.28f),
                    style = Stroke(width = 1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                )
                // Shoulder arcs
                val shoulders = Path().apply {
                    moveTo(w * 0.14f, h * 0.84f)
                    quadraticBezierTo(w * 0.22f, h * 0.54f, w * 0.43f, h * 0.50f)
                    moveTo(w * 0.86f, h * 0.84f)
                    quadraticBezierTo(w * 0.78f, h * 0.54f, w * 0.57f, h * 0.50f)
                }
                drawPath(
                    shoulders,
                    Color.White.copy(alpha = 0.32f),
                    style = Stroke(width = 1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                )
            }

            GridOverlayType.FLAT_LAY -> {
                // Central dish/product circle + crosshairs
                val radius = minOf(w, h) * 0.32f
                drawCircle(
                    accentColor,
                    radius = radius,
                    center = Offset(w / 2f, h / 2f),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                )
                drawLine(lineColor, Offset(w / 2f - 28.dp.toPx(), h / 2f), Offset(w / 2f + 28.dp.toPx(), h / 2f), stroke)
                drawLine(lineColor, Offset(w / 2f, h / 2f - 28.dp.toPx()), Offset(w / 2f, h / 2f + 28.dp.toPx()), stroke)
                // Safe margin frame
                val marginX = w * 0.08f
                val marginY = h * 0.10f
                drawRect(
                    color = lineColor,
                    topLeft = Offset(marginX, marginY),
                    size = Size(w - marginX * 2f, h - marginY * 2f),
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            GridOverlayType.NONE -> Unit
        }
    }
}

@Composable
fun HorizonLevelOverlay(
    level: LevelState,
    isFlatLayMode: Boolean,
    modifier: Modifier = Modifier
) {
    val animatedAngle by animateFloatAsState(targetValue = level.rollDegrees.coerceIn(-35f, 35f), label = "levelAngle")
    val barColor = if (level.isLevel) CameraColors.Emerald else Color.White.copy(alpha = 0.65f)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (isFlatLayMode && level.pitchDegrees < 22f) {
            // Flat-lay 90° bullseye indicator!
            val flatOk = level.pitchDegrees < 6f
            val color = if (flatOk) CameraColors.Emerald else CameraColors.Amber
            Canvas(modifier = Modifier.size(64.dp)) {
                drawCircle(color.copy(alpha = 0.5f), radius = 22.dp.toPx(), style = Stroke(1.8.dp.toPx()))
                val shiftX = (level.rollDegrees / 20f).coerceIn(-1f, 1f) * 14.dp.toPx()
                val shiftY = ((level.pitchDegrees - 3f) / 20f).coerceIn(-1f, 1f) * 14.dp.toPx()
                drawCircle(color, radius = 5.dp.toPx(), center = Offset(center.x + shiftX, center.y + shiftY))
            }
        } else {
            // Classic electronic horizon line
            Canvas(modifier = Modifier.size(width = 180.dp, height = 36.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f

                // Fixed reference wings
                drawLine(Color.White.copy(alpha = 0.35f), Offset(10f, cy), Offset(cx - 28.dp.toPx(), cy), 1.5.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.35f), Offset(cx + 28.dp.toPx(), cy), Offset(size.width - 10f, cy), 1.5.dp.toPx())

                // Rotating artificial horizon bar
                rotate(degrees = -animatedAngle, pivot = Offset(cx, cy)) {
                    drawLine(
                        color = barColor,
                        start = Offset(cx - 24.dp.toPx(), cy),
                        end = Offset(cx + 24.dp.toPx(), cy),
                        strokeWidth = if (level.isLevel) 2.5.dp.toPx() else 1.8.dp.toPx()
                    )
                    drawCircle(barColor, radius = 2.6.dp.toPx(), center = Offset(cx, cy))
                }
            }

            if (abs(level.rollDegrees) >= 1.5f) {
                Text(
                    text = String.format("%.0f°", abs(level.rollDegrees)),
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = 20.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CameraColors.GlassPill)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
fun MiniHistogram(
    bins: FloatArray,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(CameraColors.GlassPill)
            .border(0.6.dp, CameraColors.GlassBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(
            text = "HISTOGRAMA",
            color = CameraColors.TextSecondary,
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp
        )
        Spacer(Modifier.height(3.dp))
        Canvas(modifier = Modifier.size(width = 86.dp, height = 30.dp)) {
            if (bins.isEmpty()) return@Canvas
            val path = Path().apply {
                moveTo(0f, size.height)
                bins.forEachIndexed { idx, value ->
                    val x = (idx.toFloat() / (bins.size - 1).coerceAtLeast(1)) * size.width
                    val y = size.height - (value.coerceIn(0f, 1f) * size.height)
                    lineTo(x, y)
                }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(path, Color.White.copy(alpha = 0.30f))
            drawPath(path, CameraColors.Amber.copy(alpha = 0.85f), style = Stroke(width = 1.2.dp.toPx()))
        }
    }
}

@Composable
fun FocusReticle(
    x: Float,
    y: Float,
    locked: Boolean,
    evText: String?
) {
    val color = if (locked) CameraColors.Amber else Color.White
    Box(
        modifier = Modifier
            .offset { IntOffset((x - 108f).roundToInt(), (y - 108f).roundToInt()) }
            .size(72.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .border(1.6.dp, color, RoundedCornerShape(10.dp))
        )
        if (locked) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-22).dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(CameraColors.Amber)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.Black, modifier = Modifier.size(10.dp))
                Spacer(Modifier.width(3.dp))
                Text("AE/AF", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (evText != null) {
            Text(
                text = evText,
                color = CameraColors.Amber,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 20.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CameraColors.GlassPill)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
    }
}
