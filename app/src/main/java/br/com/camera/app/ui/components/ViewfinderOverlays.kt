package br.com.camera.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.camera.app.camera.LevelState
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.GridOverlayType
import br.com.camera.app.model.TrackedFace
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

            GridOverlayType.MEDIUM_FEMALE -> {
                drawPoseGuide(w, h, accentColor, female = true, medium = true)
            }

            GridOverlayType.MEDIUM_MALE -> {
                drawPoseGuide(w, h, accentColor, female = false, medium = true)
            }

            GridOverlayType.FULL_BODY -> {
                drawPoseGuide(w, h, accentColor, female = false, medium = false)
            }

            GridOverlayType.COUPLE -> {
                drawCoupleGuide(w, h, accentColor)
            }

            GridOverlayType.SELFIE_MIRROR -> {
                drawSelfieMirrorGuide(w, h, accentColor)
            }

            GridOverlayType.PRODUCT -> {
                // Centered product "rocket" podium guide
                val podiumH = h * 0.20f
                val podiumW = w * 0.30f
                drawRect(
                    accentColor,
                    topLeft = Offset(w / 2f - podiumW / 2f, h - podiumH),
                    size = Size(podiumW, podiumH),
                    style = Stroke(width = 1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f)))
                )
                drawLine(accentColor, Offset(w / 2f, h - podiumH), Offset(w / 2f, h * 0.42f), 1.3.dp.toPx())
                drawCircle(accentColor, radius = w * 0.07f, center = Offset(w / 2f, h * 0.42f), style = Stroke(1.3.dp.toPx()))
            }

            GridOverlayType.FOOD_PLATE -> {
                // 45° dish framing for plates/bowls
                val r = minOf(w, h) * 0.30f
                drawCircle(
                    accentColor,
                    radius = r,
                    center = Offset(w / 2f, h * 0.46f),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                )
                drawLine(accentColor.copy(alpha = 0.6f), Offset(w * 0.30f, h * 0.62f), Offset(w * 0.70f, h * 0.30f), 1.2.dp.toPx())
                // subtle fork/knife hints
                drawLine(Color.White.copy(alpha = 0.28f), Offset(w * 0.16f, h * 0.34f), Offset(w * 0.28f, h * 0.58f), 1.4.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.28f), Offset(w * 0.84f, h * 0.34f), Offset(w * 0.72f, h * 0.58f), 1.4.dp.toPx())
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

/**
 * Desenha os rostos detectados pelo Camera2 (SIMPLE face detection) nas mesmas
 * coordenadas normalizadas calculadas no CameraController, já com rotação/espelho
 * e ajuste de FILL_CENTER aplicados.
 */
@Composable
fun FaceTrackingOverlay(
    faces: List<TrackedFace>,
    modifier: Modifier = Modifier
) {
    if (faces.isEmpty()) return
    Canvas(modifier = modifier.fillMaxSize()) {
        faces.forEachIndexed { index, face ->
            val b = face.bounds
            val fw = b.width()
            val fh = b.height()
            if (fw <= 0.001f || fh <= 0.001f) return@forEachIndexed
            val left = b.left * size.width
            val top = b.top * size.height
            val width = fw * size.width
            val height = fh * size.height
            if (left > size.width || top > size.height || left + width < 0f || top + height < 0f) {
                return@forEachIndexed
            }
            val main = index == 0
            val color = if (main) CameraColors.Amber else Color.White.copy(alpha = 0.62f)
            val stroke = if (main) 2.dp.toPx() else 1.4.dp.toPx()
            // Soft face oval ring instead of a harsh rectangle.
            val ovalW = width * 1.04f
            val ovalH = height * 1.14f
            val ovalLeft = left + (width - ovalW) / 2f
            val ovalTop = top + (height - ovalH) / 2f
            drawOval(
                color = color.copy(alpha = if (main) 0.72f else 0.42f),
                topLeft = Offset(ovalLeft, ovalTop),
                size = Size(ovalW, ovalH),
                style = Stroke(
                    width = stroke,
                    pathEffect = if (main) null else PathEffect.dashPathEffect(
                        floatArrayOf(8.dp.toPx(), 5.dp.toPx()),
                        0f
                    )
                )
            )
            drawCircle(
                color = color.copy(alpha = 0.9f),
                radius = if (main) 2.2.dp.toPx() else 1.6.dp.toPx(),
                center = Offset(left + width / 2f, ovalTop + ovalH * 0.12f)
            )
        }
    }
}

@Composable
fun FocusReticle(
    x: Float,
    y: Float,
    locked: Boolean,
    evText: String?,
    onEvReset: (() -> Unit)? = null
) {
    val color = if (locked) CameraColors.Amber else Color.White
    val density = LocalDensity.current
    val halfPx = with(density) { 36.dp.roundToPx() }
    Box(
        modifier = Modifier
            .offset { IntOffset((x - halfPx).roundToInt(), (y - halfPx).roundToInt()) }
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
                    .then(
                        if (onEvReset != null) {
                            Modifier.pointerInput(onEvReset) {
                                detectTapGestures(onDoubleTap = { onEvReset() })
                            }
                        } else {
                            Modifier
                        }
                    )
                    .clip(RoundedCornerShape(4.dp))
                    .background(CameraColors.GlassPill)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
    }
}

/**
 * Vertical EV slider attached to the right side of the focus square. It flips to the
 * left side near the right screen edge and stays inside the viewport. Drag coordinates
 * are converted to dp and accumulated so slow drags reach every EV third-stop.
 */
@Composable
fun FocusEvSlider(
    x: Float,
    y: Float,
    evIndex: Int,
    evMin: Int,
    evMax: Int,
    evStep: Float,
    onEvChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val evVal = evIndex * evStep
    val label = String.format("%+.1f", evVal)
    val currentEv by rememberUpdatedState(evIndex)
    val currentOnEvChange by rememberUpdatedState(onEvChange)
    val haptics = LocalHapticFeedback.current
    val zeroIndex = 0.coerceIn(evMin, evMax)
    val fraction = ((evIndex - evMin).toFloat() / (evMax - evMin).coerceAtLeast(1))
        .coerceIn(0f, 1f)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val edge = with(density) { 8.dp.roundToPx() }.toFloat()
        val gap = with(density) { 8.dp.roundToPx() }.toFloat()
        val reticleHalf = with(density) { 33.dp.roundToPx() }.toFloat()
        val sliderW = with(density) { 34.dp.roundToPx() }.toFloat()
        val sliderH = with(density) { 146.dp.roundToPx() }.toFloat()
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        val placeRight = x + reticleHalf + gap + sliderW <= maxW - edge
        val desiredLeft = if (placeRight) x + reticleHalf + gap else x - reticleHalf - gap - sliderW
        val left = desiredLeft.coerceIn(edge, (maxW - sliderW - edge).coerceAtLeast(edge))
        val top = (y - sliderH / 2f).coerceIn(edge, (maxH - sliderH - edge).coerceAtLeast(edge))

        Box(
            modifier = Modifier
                .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                .width(34.dp)
                .height(146.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CameraColors.GlassPill)
                .border(0.7.dp, CameraColors.GlassBorder, RoundedCornerShape(18.dp))
                .pointerInput(evMin, evMax) {
                    var lastDown = 0L
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitPointerEvent(PointerEventPass.Initial)
                                .changes.firstOrNull { it.changedToDown() } ?: continue
                            val now = down.uptimeMillis
                            if (now - lastDown in 1L..320L) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnEvChange(zeroIndex)
                                lastDown = 0L
                            } else {
                                lastDown = now
                            }
                        }
                    }
                }
                .pointerInput(evMin, evMax, evStep) {
                    var dragAccum = 0f
                    var workingIndex = evIndex
                    detectVerticalDragGestures(
                        onDragStart = {
                            workingIndex = currentEv
                            dragAccum = 0f
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val step = if (evStep > 0f) evStep else 1f / 3f
                            dragAccum += (-dragAmount / (42.dp.toPx() * step))
                            val delta = dragAccum.roundToInt()
                            if (delta != 0) {
                                dragAccum -= delta
                                val next = (workingIndex + delta).coerceIn(evMin, evMax)
                                if (next != workingIndex) {
                                    workingIndex = next
                                    currentOnEvChange(next)
                                }
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.WbSunny,
                    contentDescription = "Ajustar exposição",
                    tint = CameraColors.Amber,
                    modifier = Modifier.size(14.dp)
                )
                Text(label, color = CameraColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(5.dp)
                        .height(80.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(CameraColors.GlassBorder)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = 69.dp * fraction)
                            .size(11.dp)
                            .clip(CircleShape)
                            .background(CameraColors.Amber)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text("EV", color = CameraColors.TextSecondary, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Front-camera "ring light" soft screen flash: lights up the AMOLED screen edges
 * with a warm/neutral glow so night selfies don't look washed out.
 */
@Composable
fun FrontFlashRing(
    brightness: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val band = minOf(w, h) * 0.20f
        // Soft ring around the edges
        drawRect(
            color = Color(0xFFFFE3B8).copy(alpha = (0.18f * brightness).coerceIn(0f, 0.5f)),
            topLeft = Offset(0f, 0f),
            size = Size(w, band)
        )
        drawRect(
            color = Color(0xFFFFE3B8).copy(alpha = (0.18f * brightness).coerceIn(0f, 0.5f)),
            topLeft = Offset(0f, h - band),
            size = Size(w, band)
        )
        drawRect(
            color = Color(0xFFFFE3B8).copy(alpha = (0.18f * brightness).coerceIn(0f, 0.5f)),
            topLeft = Offset(0f, 0f),
            size = Size(band, h)
        )
        drawRect(
            color = Color(0xFFFFE3B8).copy(alpha = (0.18f * brightness).coerceIn(0f, 0.5f)),
            topLeft = Offset(w - band, 0f),
            size = Size(band, h)
        )
    }
}

private fun DrawScope.drawPoseGuide(
    w: Float,
    h: Float,
    color: Color,
    female: Boolean,
    medium: Boolean
) {
    val stroke = 1.4.dp.toPx()
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
    val cx = w / 2f

    // Head oval
    val headTop = h * 0.12f
    val headW = w * 0.14f
    val headH = h * 0.13f
    drawOval(
        color = color,
        topLeft = Offset(cx - headW / 2f, headTop),
        size = Size(headW, headH),
        style = Stroke(stroke, pathEffect = dash)
    )

    // Neck hint
    drawLine(color, Offset(cx, headTop + headH), Offset(cx, headTop + headH + h * 0.02f), stroke)

    // Torso -> hips
    val shoulderY = headTop + headH + h * 0.06f
    val hipY = if (medium) h * 0.86f else h * 0.72f
    val shoulderW = w * (if (female) 0.10f else 0.13f)
    val hipW = w * 0.10f
    val torso = Path().apply {
        moveTo(cx - shoulderW, shoulderY)
        quadraticBezierTo(cx + w * (if (female) 0.05f else 0.02f), shoulderY + h * 0.16f, cx - hipW, hipY)
        lineTo(cx + hipW, hipY)
        quadraticBezierTo(cx - w * (if (female) 0.05f else 0.02f), shoulderY + h * 0.16f, cx + shoulderW, shoulderY)
        close()
    }
    drawPath(torso, color, style = Stroke(stroke, pathEffect = dash))

    // Arms
    val armY = shoulderY + h * 0.02f
    val handY = if (medium) hipY - h * 0.04f else h * 0.80f
    val leftArm = Path().apply {
        moveTo(cx - shoulderW, armY)
        quadraticBezierTo(cx - shoulderW - w * 0.12f, armY + h * 0.18f, cx - shoulderW - w * 0.04f, handY)
    }
    val rightArm = Path().apply {
        moveTo(cx + shoulderW, armY)
        quadraticBezierTo(cx + shoulderW + w * 0.12f, armY + h * 0.18f, cx + shoulderW + w * 0.04f, handY)
    }
    drawPath(leftArm, color, style = Stroke(stroke, pathEffect = dash))
    drawPath(rightArm, color, style = Stroke(stroke, pathEffect = dash))

    // Legs (only for full body)
    if (!medium) {
        val legY = h * 0.72f
        val footY = h * 0.88f
        val legSep = w * 0.06f
        val leftLeg = Path().apply {
            moveTo(cx - legSep, legY)
            quadraticBezierTo(cx - legSep * 0.4f, legY + h * 0.09f, cx - legSep, footY)
        }
        val rightLeg = Path().apply {
            moveTo(cx + legSep, legY)
            quadraticBezierTo(cx + legSep * 0.4f, legY + h * 0.09f, cx + legSep, footY)
        }
        drawPath(leftLeg, color, style = Stroke(stroke, pathEffect = dash))
        drawPath(rightLeg, color, style = Stroke(stroke, pathEffect = dash))
    }
}

private fun DrawScope.drawCoupleGuide(
    w: Float,
    h: Float,
    color: Color
) {
    val stroke = 1.4.dp.toPx()
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
    val leftCx = w * 0.34f
    val rightCx = w * 0.66f

    fun drawHead(cx: Float, headTop: Float, size: Float) {
        drawOval(
            color = color,
            topLeft = Offset(cx - size / 2f, headTop),
            size = Size(size, size * 1.15f),
            style = Stroke(stroke, pathEffect = dash)
        )
    }

    fun drawBody(cx: Float, shoulderY: Float, hipY: Float, shoulderW: Float, lean: Float) {
        val torso = Path().apply {
            moveTo(cx - shoulderW, shoulderY)
            quadraticBezierTo(cx + lean, shoulderY + h * 0.14f, cx - shoulderW * 0.6f, hipY)
            lineTo(cx + shoulderW * 0.6f, hipY)
            quadraticBezierTo(cx + lean, shoulderY + h * 0.14f, cx + shoulderW, shoulderY)
            close()
        }
        drawPath(torso, color, style = Stroke(stroke, pathEffect = dash))
        // arms toward each other (couple holds hands)
        val hand = h * 0.58f
        drawLine(color, Offset(cx - shoulderW, shoulderY + h * 0.03f), Offset(cx - shoulderW * 0.3f, hand), stroke)
        drawLine(color, Offset(cx + shoulderW, shoulderY + h * 0.03f), Offset(cx + shoulderW * 0.3f, hand), stroke)
    }

    drawHead(leftCx, h * 0.13f, w * 0.12f)
    drawHead(rightCx, h * 0.13f, w * 0.12f)
    drawBody(leftCx, h * 0.34f, h * 0.76f, w * 0.11f, lean = -w * 0.02f)
    drawBody(rightCx, h * 0.34f, h * 0.76f, w * 0.11f, lean = w * 0.02f)

    // connecting hands line
    drawLine(color, Offset(leftCx + w * 0.03f, h * 0.58f), Offset(rightCx - w * 0.03f, h * 0.58f), stroke)
}

private fun DrawScope.drawSelfieMirrorGuide(
    w: Float,
    h: Float,
    color: Color
) {
    val stroke = 1.4.dp.toPx()
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
    // Selfie held up: head + shoulders toward upper/right, arm hint from bottom-left
    val cx = w * 0.48f
    val headW = w * 0.18f
    drawOval(
        color = color,
        topLeft = Offset(cx - headW / 2f, h * 0.16f),
        size = Size(headW, headW * 1.12f),
        style = Stroke(stroke, pathEffect = dash)
    )
    val shoulderY = h * 0.16f + headW * 1.12f + h * 0.04f
    val torso = Path().apply {
        moveTo(cx - w * 0.16f, shoulderY)
        quadraticBezierTo(cx, shoulderY + h * 0.20f, cx - w * 0.12f, h * 0.74f)
        lineTo(cx + w * 0.12f, h * 0.74f)
        quadraticBezierTo(cx, shoulderY + h * 0.20f, cx + w * 0.16f, shoulderY)
        close()
    }
    drawPath(torso, color, style = Stroke(stroke, pathEffect = dash))
    // raised camera arm
    drawLine(color, Offset(cx - w * 0.16f, shoulderY + h * 0.02f), Offset(cx + w * 0.14f, h * 0.30f), stroke)
    // little phone rectangle
    drawRect(
        color,
        topLeft = Offset(cx + w * 0.14f, h * 0.27f),
        size = Size(w * 0.07f, h * 0.11f),
        style = Stroke(1.3.dp.toPx(), pathEffect = dash)
    )
}
