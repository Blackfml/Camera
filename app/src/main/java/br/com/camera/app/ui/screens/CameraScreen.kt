package br.com.camera.app.ui.screens

import android.os.SystemClock
import br.com.camera.app.ui.*

import androidx.activity.compose.BackHandler
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.viewinterop.AndroidView
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.CoachingTip
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.FlashOption
import br.com.camera.app.model.GridOverlayType
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.SceneType
import br.com.camera.app.model.VideoStabilizationMode
import br.com.camera.app.ui.CameraUiState
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.components.ZebraPeakingOverlay
import br.com.camera.app.ui.components.applyPreviewRenderEffect
import br.com.camera.app.processing.SunLightPredictor
import br.com.camera.app.ui.components.CoachHud
import br.com.camera.app.ui.components.CompositionGridOverlay
import br.com.camera.app.ui.components.FocusEvSlider
import br.com.camera.app.ui.components.FaceTrackingOverlay
import br.com.camera.app.ui.components.FocusReticle
import br.com.camera.app.ui.components.FrontFlashRing
import br.com.camera.app.ui.components.HorizonLevelOverlay
import br.com.camera.app.ui.components.MiniHistogram
import br.com.camera.app.ui.components.FipStyleBar
import br.com.camera.app.ui.components.LocalMotion3D
import br.com.camera.app.ui.components.PresetCarouselBar
import br.com.camera.app.ui.components.ProControlsBar
import br.com.camera.app.ui.components.glow
import br.com.camera.app.ui.components.press3d
import br.com.camera.app.ui.components.pressScale
import br.com.camera.app.ui.theme.CameraColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    state: CameraUiState,
    viewModel: CameraViewModel
) {
    BackHandler(enabled = state.cleanMode) { viewModel.toggleCleanMode() }
    val activePreviewOrientation = state.deviceOrientationDegrees
    val targetIconRotation = previewViewRotationForDegrees(activePreviewOrientation)
    val uiIconRotation by animateFloatAsState(
        targetValue = targetIconRotation,
        animationSpec = tween(240),
        label = "uiIconRotation"
    )
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    DisposableEffect(Unit) {
        onDispose { viewModel.releaseCamera() }
    }
    var sunPrediction by remember { mutableStateOf(SunLightPredictor.predictForDevice(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            sunPrediction = withContext(Dispatchers.IO) {
                SunLightPredictor.predictForDevice(context.applicationContext)
            }
            delay(60_000L)
        }
    }

    var focusPoint by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var focusVisible by remember { mutableStateOf(false) }
    var flashAlpha by remember { mutableStateOf(0f) }

    val isVideoMode = state.mode == CameraMode.VIDEO
    val isNormalMode = state.mode == CameraMode.NORMAL
    val videoAccent = CameraColors.Danger
    val motion3DEnabled = motion3DAllowed(
        isRecording = state.isRecording,
        isTimelapseActive = state.isTimelapseActive,
        isTimelapseEncoding = state.isTimelapseEncoding,
        isHevcEncoding = state.isHevcEncoding
    )
    val presetLid by animateFloatAsState(
        targetValue = if (state.showPresetStrip) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "presetLid"
    )
    val proLid by animateFloatAsState(
        targetValue = if (state.showProSliders) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "proLid"
    )
    val topStatusPillVisible = state.isRecording ||
        (state.settings.coachingEnabled && !state.coachHudDismissed)
    val enhancePreview = state.settings.smartPostProcess && !isVideoMode && !isNormalMode
    val previewRecipe = when {
        isNormalMode -> EnhancementRecipe()
        state.mode == CameraMode.FIP -> state.settings.fipStyle.previewRecipe()
        state.selectedPreset == PhotoPreset.AUTO_AI -> state.autoAiPreviewRecipe
        else -> state.selectedPreset.baseRecipe
    }

    LaunchedEffect(focusPoint, state.manual.focusLocked) {
        if (focusPoint != null && !state.manual.focusLocked) {
            focusVisible = true
            delay(2800L)
            focusVisible = false
        }
    }

    LaunchedEffect(state.captureFlashTrigger) {
        if (state.captureFlashTrigger > 0) {
            flashAlpha = 0.72f
            delay(70L)
            flashAlpha = 0f
        }
    }

    val animatedFlash by animateFloatAsState(targetValue = flashAlpha, label = "shutterFlash")

    CompositionLocalProvider(LocalMotion3D provides motion3DEnabled) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraColors.Obsidian)
    ) {
        // === FULL-SCREEN LIVE VIEWFINDER (edge-to-edge, behind the controls) ===
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(state.mode, state.minZoom, state.maxZoom, activePreviewOrientation) {
                    val swipeThreshold = 64.dp.toPx()
                    val tapSlop = viewConfiguration.touchSlop
                    val doubleTapSlop = 80.dp.toPx()
                    var lastTapAt = 0L
                    var lastTapPos = Offset.Zero
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startTime = SystemClock.uptimeMillis()
                        var lastX = down.position.x
                        var lastY = down.position.y
                        var totalDx = 0f
                        var totalDy = 0f
                        var multiTouch = false
                        var zoomed = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (event.changes.size > 1 || pressedCount > 1) multiTouch = true
                            if (multiTouch) {
                                val zoom = event.calculateZoom()
                                if (zoom > 0f && zoom != 1f) {
                                    val live = viewModel.state.value
                                    viewModel.setZoom(live.currentZoom * zoom)
                                    zoomed = true
                                    event.changes.forEach { it.consume() }
                                }
                            } else {
                                val change = event.changes.firstOrNull() ?: break
                                totalDx += change.position.x - lastX
                                totalDy += change.position.y - lastY
                                lastX = change.position.x
                                lastY = change.position.y
                                if (abs(totalDx) > tapSlop || abs(totalDy) > tapSlop) change.consume()
                            }
                            if (event.changes.none { it.pressed }) break
                        }
                        if (!multiTouch && !zoomed) {
                            val duration = SystemClock.uptimeMillis() - startTime
                            val moved = abs(totalDx) > tapSlop || abs(totalDy) > tapSlop
                            if (!moved) {
                                val now = SystemClock.uptimeMillis()
                                val live = viewModel.state.value
                                val panelsOpen = live.showPresetStrip || live.showProSliders
                                val isDouble = now - lastTapAt <= 300L &&
                                    (down.position - lastTapPos).getDistance() < doubleTapSlop
                                if (panelsOpen) {
                                    viewModel.collapseControlPanels()
                                    lastTapAt = 0L
                                    lastTapPos = down.position
                                } else if (duration >= 550L) {
                                    focusPoint = down.position.x to down.position.y
                                    focusVisible = true
                                    viewModel.tapToFocus(
                                        down.position.x,
                                        down.position.y,
                                        lock = true
                                    )
                                    lastTapAt = 0L
                                } else if (isDouble) {
                                    viewModel.switchLens()
                                    lastTapAt = 0L
                                } else {
                                    focusPoint = down.position.x to down.position.y
                                    focusVisible = true
                                    viewModel.tapToFocus(
                                        down.position.x,
                                        down.position.y,
                                        lock = false
                                    )
                                    lastTapAt = now
                                    lastTapPos = down.position
                                }
                            } else if (abs(totalDx) >= swipeThreshold && abs(totalDx) > abs(totalDy) * 1.5f) {
                                val modes = CameraMode.entries
                                val dir = if (totalDx < 0) 1 else modes.lastIndex
                                viewModel.setMode(modes[(state.mode.ordinal + dir).mod(Math.max(1, modes.size))])
                                lastTapAt = 0L
                            }
                        }
                    }
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        viewModel.initAndBind(lifecycleOwner, this)
                    }
                },
                update = { pv ->
                    if (pv.scaleType != PreviewView.ScaleType.FILL_CENTER) {
                        pv.scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    // Real GPU preview: AGSL on Android 13+ and ColorMatrix RenderEffect on 12/12L.
                    applyPreviewRenderEffect(
                        view = pv,
                        recipe = previewRecipe,
                        enhanceEnabled = enhancePreview,
                        preferAgsl = state.settings.agslPreview
                    )
                },
                modifier = Modifier.fillMaxSize()
            )

            // Composition Guides (Thirds / Golden / Symmetry / Portrait / Flat-lay)
            if (!state.cleanMode) {
                CompositionGridOverlay(gridType = state.settings.gridOverlay)
            }

            if (!state.cleanMode && state.settings.faceTrackingEnabled && !isVideoMode && state.faces.isNotEmpty()) {
                FaceTrackingOverlay(faces = state.faces)
            }

            if (!state.cleanMode) {
                ZebraPeakingHost(
                    viewModel = viewModel,
                    showZebra = state.settings.showZebraStripes,
                    showPeaking = state.settings.showFocusPeaking
                )
            }

            // Front camera ring light (soft AMOLED screen flash for night selfies)
            val frontFlashOn = state.lensFacing == androidx.camera.core.CameraSelector.LENS_FACING_FRONT &&
                (state.flash == FlashOption.ON || state.flash == FlashOption.AUTO)
            if (frontFlashOn && !state.cleanMode) {
                FrontFlashRing(brightness = if (animatedFlash > 0.01f) 1f else 0.55f)
            }

            if (!state.cleanMode && !isVideoMode) {
                val sun = sunPrediction
                val showSunChip = !topStatusPillVisible || sun.isGoldenNow ||
                    (sun.goldenMinutes ?: 999) < 90
                if (showSunChip) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = if (topStatusPillVisible) 116.dp else 64.dp, end = 12.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (sun.isGoldenNow) CameraColors.AmberSoft else CameraColors.GlassPill)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(sun.label, color = if (sun.isGoldenNow) CameraColors.Amber else CameraColors.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Electronic Horizon Level
            if (state.settings.showLevel && !state.cleanMode) {
                HorizonLevelOverlay(
                    level = state.level,
                    isFlatLayMode = state.settings.gridOverlay == GridOverlayType.FLAT_LAY
                )
            }

            // Focus Reticle + vertical EV slider (tap to focus, then drag up/down to adjust exposure)
            val fp = focusPoint
            if (!state.cleanMode && fp != null && (focusVisible || state.manual.focusLocked)) {
                val evVal = state.manual.evIndex * state.manual.evStep
                val evLabel = if (evVal != 0f) String.format("%+.1f EV", evVal) else null
                FocusReticle(
                    x = fp.first,
                    y = fp.second,
                    locked = state.manual.focusLocked,
                    evText = evLabel,
                    onEvReset = viewModel::resetAutoExposure
                )
                FocusEvSlider(
                    x = fp.first,
                    y = fp.second,
                    evIndex = state.manual.evIndex,
                    evMin = state.manual.evMinIndex,
                    evMax = state.manual.evMaxIndex,
                    evStep = state.manual.evStep,
                    onEvChange = viewModel::setEvIndex
                )
            }
        }

        if (!state.cleanMode) {
        // === UI CHROME OVERLAY (sits on top of the preview) ===
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Reserve room for the top quick bar
            Spacer(Modifier.height(56.dp))

            // Framing overlays between the bars (empty areas let taps reach the preview below)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                // Mini Live Histogram (optional)
                if (state.settings.showHistogram) {
                    LiveHistogramHost(
                        viewModel = viewModel,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    )
                }

                // Recording indicator (replaces coach pill while recording)
                if (state.isRecording) {
                    RecordingPill(
                        elapsedMs = state.recordingDurationMs,
                        paused = state.isRecordingPaused,
                        qualityLabel = "${state.videoQuality.shortLabel} · ${state.videoFps}fps",
                        accent = videoAccent,
                        audioDb = state.videoAudioDb,
                        audioActive = state.videoAudioActive,
                        locked = state.aeAfLocked,
                        thermalWarning = state.thermalWarning,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                    )
                } else if (state.settings.coachingEnabled && !state.coachHudDismissed) {
                    // Smart Coaching Pill & Expandable Mentor Card
                    CoachHudHost(
                        viewModel = viewModel,
                        tip = state.currentTip,
                        expanded = state.showCoachExpanded,
                        onToggleExpand = viewModel::toggleCoachExpanded,
                        onDismiss = viewModel::dismissCoachHud,
                        onApplyAction = viewModel::applyCoachingTipAction,
                        onOpenFullGuide = viewModel::openTipsLibrary,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp, start = 10.dp, end = 10.dp)
                    )
                }

                // Zoom selector pills floating above the bottom deck
                if (!(isVideoMode && state.isRecording)) {
                    ZoomPillsRow(
                        currentZoom = state.currentZoom,
                        minZoom = state.minZoom,
                        maxZoom = state.maxZoom,
                        onSelectZoom = viewModel::setZoom,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 66.dp)
                    )
                }
                if (isVideoMode && state.isRecording && !state.usingUltraWide) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 28.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(CameraColors.GlassPill)
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ZoomIn,
                            contentDescription = "Zoom suave",
                            tint = CameraColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Slider(
                            value = state.currentZoom.coerceIn(state.minZoom, state.maxZoom),
                            onValueChange = viewModel::setZoom,
                            valueRange = state.minZoom..state.maxZoom,
                            colors = SliderDefaults.colors(
                                thumbColor = CameraColors.Amber,
                                activeTrackColor = CameraColors.Amber,
                                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier
                                .width(170.dp)
                                .padding(start = 6.dp)
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f×", state.currentZoom),
                            color = CameraColors.TextPrimary,
                            fontSize = 11.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier.width(38.dp)
                        )
                    }
                }

                // Active Preset / Auto IA badge (bottom-right) or video quality chip
                if (isVideoMode) {
                    val evLabel = if (state.manual.evIndex != 0) {
                        String.format(" · %+.1f EV", state.manual.evIndex * state.manual.evStep)
                    } else ""
                    val lockLabel = if (state.aeAfLocked) " · AE/AF TRAV." else ""
                    Text(
                        text = "${state.videoQuality.shortLabel} · ${state.videoFps}fps$evLabel$lockLabel",
                        color = if (state.isRecording) videoAccent else CameraColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = if (state.isRecording) 66.dp else 12.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { viewModel.resetAutoExposure() })
                            }
                            .clip(RoundedCornerShape(8.dp))
                            .background(CameraColors.GlassPill)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                } else if (!isNormalMode) {
                    val autoRecipe = state.autoAiPreviewRecipe
                    val autoHints = buildList {
                        if (autoRecipe.dehaze > 0.08f) add("−Névoa")
                        if (autoRecipe.exposureEv > 0.05f) add("+Luz") else if (autoRecipe.exposureEv < -0.05f) add("−Luz")
                        if (autoRecipe.vibrance > 0.16f) add("+Cor")
                        if (autoRecipe.shadows > 0.16f) add("+Sombras")
                        if (autoRecipe.highlights < -0.14f) add("−Realces")
                        if (autoRecipe.temperature > 0.05f) add("Quente") else if (autoRecipe.temperature < -0.04f) add("Frio")
                    }
                    if (state.selectedPreset != PhotoPreset.AUTO_AI || state.manual.evIndex != 0 || state.settings.smartPostProcess) {
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                        ) {
                            if (state.selectedPreset == PhotoPreset.AUTO_AI && state.settings.smartPostProcess) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CameraColors.AmberSoft)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = CameraColors.Amber,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    val sceneHint = rememberAutoSceneHint(viewModel)
                                    val hints = if (sceneHint.isNotEmpty()) listOf(sceneHint) + autoHints else autoHints
                                    Text(
                                        text = if (hints.isEmpty()) "Auto IA"
                                        else "Auto IA · ${hints.take(2).joinToString(" · ")}",
                                        color = CameraColors.Amber,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (state.manual.evIndex != 0) {
                                if (state.selectedPreset == PhotoPreset.AUTO_AI && state.settings.smartPostProcess) {
                                    Spacer(Modifier.height(4.dp))
                                }
                                Text(
                                    text = String.format("%+.1f EV", state.manual.evIndex * state.manual.evStep),
                                    color = CameraColors.Amber,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .pointerInput(Unit) {
                                            detectTapGestures(onDoubleTap = { viewModel.resetAutoExposure() })
                                        }
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CameraColors.GlassPill)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (state.selectedPreset != PhotoPreset.AUTO_AI) {
                                if (state.manual.evIndex != 0) Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (state.mode == CameraMode.FIP) "FIP · ${state.settings.fipStyle.label}" else state.selectedPreset.label,
                                    color = CameraColors.TextPrimary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CameraColors.GlassPill)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            // === BOTTOM DECK: MODES + SHUTTER + ACTIONS (overlaid on preview with gradient scrim) ===
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.30f to Color.Black.copy(alpha = 0.30f),
                            0.72f to Color.Black.copy(alpha = 0.70f),
                            1f to Color.Black.copy(alpha = 0.90f)
                        )
                    )
                    .blockTouchesBehind()
                    .navigationBarsPadding()
                    .padding(top = 8.dp, bottom = 12.dp)
            ) {
                if (state.mode == CameraMode.FIP) {
                    FipStyleBar(
                        selectedStyle = state.settings.fipStyle,
                        onSelect = viewModel::setFipStyle
                    )
                    Spacer(Modifier.height(2.dp))
                }

                // Portrait mode: adjustable background blur (FX 0..16)
                if (state.mode == CameraMode.PORTRAIT && !isVideoMode) {
                    PortraitFxRow(
                        fx = state.settings.portraitFx,
                        onFxChange = viewModel::setPortraitFx
                    )
                    Spacer(Modifier.height(2.dp))
                }

                AnimatedVisibility(visible = state.showPresetStrip && !isNormalMode) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val progress = presetLid.coerceIn(0f, 1f)
                                rotationX = if (motion3DEnabled) (1f - progress) * -12f else 0f
                                alpha = progress
                                translationY = (1f - progress) * 16f
                                transformOrigin = TransformOrigin(0.5f, 0f)
                                if (motion3DEnabled) cameraDistance = 12f * density
                            }
                    ) {
                        PresetCarouselBar(
                            selectedPreset = state.selectedPreset,
                            onSelect = viewModel::selectPreset
                        )
                    }
                }
                AnimatedVisibility(visible = state.showProSliders && !isNormalMode) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val progress = proLid.coerceIn(0f, 1f)
                                rotationX = if (motion3DEnabled) (1f - progress) * -12f else 0f
                                alpha = progress
                                translationY = (1f - progress) * 16f
                                transformOrigin = TransformOrigin(0.5f, 0f)
                                if (motion3DEnabled) cameraDistance = 12f * density
                            }
                    ) {
                        ProControlsBar(
                            manual = state.manual,
                            isoRange = state.isoRange,
                            shutterRangeNs = state.shutterRangeNs,
                            supportsManualSensor = state.supportsManualSensor,
                            onEvChange = viewModel::setEvIndex,
                            onIsoChange = viewModel::setManualIso,
                            onShutterChange = viewModel::setManualShutter,
                            onWbChange = viewModel::setWbMode,
                            onFocusChange = viewModel::setManualFocus,
                            onKelvinChange = viewModel::setKelvin,
                            onReset = viewModel::resetManualSettings
                        )
                    }
                }

                // Secondary utility bar: horizontal scroll on every mode, compact pills.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .glow(CameraColors.Amber, spread = 6.dp, alpha = 0.16f)
                        .clip(RoundedCornerShape(50))
                        .background(CameraColors.GlassPill)
                        .border(0.6.dp, CameraColors.GlassBorder, RoundedCornerShape(50))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isVideoMode) {
                        MiniToolButton(
                            iconRotation = uiIconRotation,
                            icon = Icons.Rounded.Videocam,
                            label = state.videoQuality.shortLabel,
                            active = false,
                            onClick = viewModel::cycleVideoQuality
                        )
                        MiniToolButton(
                            iconRotation = uiIconRotation,
                            icon = Icons.Rounded.Speed,
                            label = "${state.videoFps} fps",
                            active = state.videoFps >= 60,
                            onClick = viewModel::cycleVideoFps
                        )
                        MiniToolButton(
                            iconRotation = uiIconRotation,
                            icon = Icons.Rounded.Timelapse,
                            label = if (state.timelapseInterval == br.com.camera.app.model.TimelapseInterval.OFF) "Timelapse" else "TL ${state.timelapseInterval.label}",
                            active = state.timelapseInterval != br.com.camera.app.model.TimelapseInterval.OFF,
                            onClick = viewModel::cycleTimelapseInterval
                        )
                        MiniToolButton(
                            iconRotation = uiIconRotation,
                            icon = Icons.Rounded.CenterFocusStrong,
                            label = state.videoStabilization.label,
                            active = state.videoStabilization != VideoStabilizationMode.OFF,
                            onClick = viewModel::cycleVideoStabilization
                        )
                        MiniToolButton(
                            iconRotation = uiIconRotation,
                            icon = if (state.settings.videoMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            label = if (state.settings.videoMuted) "Mudo" else "Áudio",
                            active = !state.settings.videoMuted,
                            onClick = viewModel::toggleVideoMute
                        )
                        if (state.flash == FlashOption.ON) {
                            MiniToolButton(
                            iconRotation = uiIconRotation,
                                icon = Icons.Rounded.FlashOn,
                                label = "Tocha ${when (state.torchStrengthLevel) { 1 -> "Baixa"; 2 -> "Média"; else -> "Alta" }}",
                                active = true,
                                onClick = viewModel::cycleTorchStrength
                            )
                        }
                        MiniToolButton(
                            iconRotation = uiIconRotation,
                            icon = if (state.aeAfLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            label = "AE/AF",
                            active = state.aeAfLocked,
                            onClick = viewModel::toggleAeAfLock
                        )
                        MiniToolButton(
                            iconRotation = uiIconRotation,
                            icon = Icons.Rounded.Lightbulb,
                            label = "Dicas",
                            active = false,
                            onClick = viewModel::openTipsLibrary
                        )
                    } else {
                        if (state.mode != CameraMode.FIP && !isNormalMode) {
                            MiniToolButton(
                                iconRotation = uiIconRotation,
                                icon = Icons.Rounded.AutoAwesome,
                                label = state.selectedPreset.label,
                                active = state.showPresetStrip,
                                onClick = viewModel::togglePresetStrip
                            )
                            MiniToolButton(
                                iconRotation = uiIconRotation,
                                icon = Icons.Rounded.Tune,
                                label = "Ajustes",
                                active = state.showProSliders,
                                onClick = viewModel::toggleProSliders
                            )
                            MiniToolButton(
                                iconRotation = uiIconRotation,
                                icon = Icons.Rounded.Nightlight,
                                label = if (state.longExposureMode == br.com.camera.app.model.LongExposureMode.OFF) "Longa exp." else state.longExposureMode.label,
                                active = state.longExposureMode != br.com.camera.app.model.LongExposureMode.OFF,
                                onClick = viewModel::cycleLongExposure
                            )
                        }
                        MiniToolButton(
                            iconRotation = uiIconRotation,
                            icon = Icons.Rounded.Lightbulb,
                            label = when {
                                state.mode == CameraMode.FIP -> "Dicas FIP"
                                isNormalMode -> "Dicas"
                                else -> "Dicas Pro"
                            },
                            active = false,
                            onClick = viewModel::openTipsLibrary
                        )
                    }
                    MiniToolButton(
                        iconRotation = uiIconRotation,
                        icon = Icons.Rounded.PhotoLibrary,
                        label = "Galeria",
                        active = false,
                        onClick = viewModel::openGallery
                    )
                    MiniToolButton(
                            iconRotation = uiIconRotation,
                        icon = Icons.Rounded.VisibilityOff,
                        label = "Limpo",
                        active = false,
                        onClick = viewModel::toggleCleanMode
                    )
                }

                Spacer(Modifier.height(8.dp))

                // Mode Switcher Row
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val compactModes = maxWidth < 390.dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    CameraMode.entries.forEach { mode ->
                        val selected = state.mode == mode
                        val press = remember(mode) { MutableInteractionSource() }
                        val modeColor by animateColorAsState(
                            targetValue = if (selected) CameraColors.Amber else CameraColors.TextSecondary,
                            label = "modeColor"
                        )
                        val underlineWidth by animateDpAsState(
                            targetValue = if (selected) 18.dp else 0.dp,
                            animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
                            label = "modeBar"
                        )
                        val modeScale by animateFloatAsState(
                            targetValue = if (selected) 1.04f else 1f,
                            animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
                            label = "modeScale"
                        )
                        val modeRotationY by animateFloatAsState(
                            targetValue = if (selected && motion3DEnabled) -6f else 0f,
                            animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
                            label = "modeRotationY"
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .press3d(press)
                                .graphicsLayer {
                                    scaleX = modeScale
                                    scaleY = modeScale
                                    rotationY = modeRotationY
                                }
                                .glow(CameraColors.Amber, spread = 5.dp, alpha = if (selected) 0.22f else 0f)
                                .clip(RoundedCornerShape(8.dp))
                                .selectable(
                                    selected = selected,
                                    interactionSource = press,
                                    indication = LocalIndication.current,
                                    role = Role.Tab
                                ) { viewModel.setMode(mode) }
                                .padding(horizontal = if (compactModes) 6.dp else 9.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = mode.label,
                                color = modeColor,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = 0.6.sp
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .size(
                                        width = underlineWidth.coerceAtLeast(0.dp),
                                        height = 3.dp
                                    )
                                    .glow(CameraColors.Amber, spread = 5.dp, alpha = if (selected) 0.35f else 0f)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(CameraColors.Amber)
                            )
                        }
                    }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Main Shutter Row: Gallery/Studio | SHUTTER | Flip Lens
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (state.settings.oneHandMode) 112.dp else 32.dp,
                            end = if (state.settings.oneHandMode) 10.dp else 32.dp
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Snapshot during video recording, otherwise last photo -> Studio.
                    val recordingSnapshot = isVideoMode && state.isRecording
                    val thumbPress = remember { MutableInteractionSource() }
                    val flipPress = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .pressScale(thumbPress)
                            .clip(RoundedCornerShape(14.dp))
                            .background(CameraColors.SurfaceElevated)
                            .border(1.dp, CameraColors.GlassBorder, RoundedCornerShape(14.dp))
                            .clickable(
                                interactionSource = thumbPress,
                                indication = LocalIndication.current
                            ) {
                                if (recordingSnapshot) viewModel.captureVideoSnapshot()
                                else if (state.lastThumbUri != null) viewModel.openStudioForLastPhoto()
                                else viewModel.openGallery()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = state.lastThumbBitmap
                        if (recordingSnapshot) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = "Foto rápida durante vídeo",
                                tint = CameraColors.Amber,
                                modifier = Modifier.size(26.dp)
                            )
                        } else if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Estúdio",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (state.lastThumbIsVideo) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(3.dp)
                                        .size(17.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "Galeria",
                                tint = CameraColors.TextSecondary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Tactile Shutter Button (photo shutter or video record/stop)
                    val shutterScale by animateFloatAsState(
                        targetValue = when {
                            state.isCapturing -> 0.88f
                            state.isRecording -> 0.94f
                            else -> 1f
                        },
                        label = "shutterScale"
                    )
                    val recInnerSize by animateDpAsState(
                        targetValue = if (isVideoMode && state.isRecording) 30.dp else 64.dp,
                        label = "recInnerSize"
                    )
                    val shutterPress = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .scale(shutterScale)
                            .glow(
                                if (isVideoMode) videoAccent else CameraColors.Amber,
                                spread = 14.dp,
                                alpha = 0.3f
                            )
                            .press3d(shutterPress)
                            .clip(CircleShape)
                            .border(
                                3.5.dp,
                                if (isVideoMode && state.isRecording) videoAccent else Color.White,
                                CircleShape
                            )
                            .clickable(
                                interactionSource = shutterPress,
                                indication = LocalIndication.current
                            ) { viewModel.onShutterClicked() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isVideoMode) {
                            Box(
                                modifier = Modifier
                                    .size(recInnerSize)
                                    .clip(RoundedCornerShape(if (state.isRecording) 9.dp else 32.dp))
                                    .background(
                                        if (state.isRecordingPaused) videoAccent.copy(alpha = 0.55f)
                                        else videoAccent
                                    )
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (state.countdownRemaining > 0) CameraColors.Danger
                                        else Color.White
                                    )
                            )
                        }
                    }

                    // Lens Flip button (becomes Pause/Resume while recording video)
                    if (isVideoMode && state.isRecording) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .pressScale(flipPress)
                                .clip(CircleShape)
                                .background(CameraColors.SurfaceElevated)
                                .border(0.8.dp, CameraColors.GlassBorder, CircleShape)
                                .clickable(
                                    interactionSource = flipPress,
                                    indication = LocalIndication.current
                                ) { viewModel.toggleVideoPause() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (state.isRecordingPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = if (state.isRecordingPaused) "Retomar gravação" else "Pausar gravação",
                                tint = if (state.isRecordingPaused) CameraColors.Amber else CameraColors.TextPrimary,
                                modifier = Modifier.size(27.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .pressScale(flipPress)
                                .clip(CircleShape)
                                .background(CameraColors.SurfaceElevated)
                                .border(0.8.dp, CameraColors.GlassBorder, CircleShape)
                                .clickable(
                                    interactionSource = flipPress,
                                    indication = LocalIndication.current
                                ) { viewModel.switchLens() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = "Virar câmera",
                                tint = CameraColors.TextPrimary,
                                modifier = Modifier.size(25.dp).graphicsLayer { rotationZ = uiIconRotation }
                            )
                        }
                    }
                }
            }
        }

        // === TOP QUICK BAR: compact translucent pills over a soft scrim ===
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.52f),
                        0.72f to Color.Black.copy(alpha = 0.18f),
                        1f to Color.Transparent
                    )
                )
                .statusBarsPadding()
                .blockTouchesBehind()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TopPillButton(onClick = viewModel::cycleFlash) {
                val icon = when (state.flash) {
                    FlashOption.OFF -> Icons.Rounded.FlashOff
                    FlashOption.AUTO -> Icons.Rounded.FlashAuto
                    FlashOption.ON -> Icons.Rounded.FlashOn
                }
                Icon(
                    imageVector = icon,
                    contentDescription = "Flash",
                    tint = if (state.flash == FlashOption.OFF) CameraColors.TextSecondary else CameraColors.Amber,
                    modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = uiIconRotation }
                )
            }

            TopPillButton(
                onClick = viewModel::cycleTimer,
                modifier = if (state.timer.seconds > 0) {
                    Modifier.height(38.dp).width(62.dp)
                } else {
                    Modifier.size(38.dp)
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = "Timer",
                        tint = if (state.timer.seconds > 0) CameraColors.Amber else CameraColors.TextSecondary,
                        modifier = Modifier.size(19.dp).graphicsLayer { rotationZ = uiIconRotation }
                    )
                    if (state.timer.seconds > 0) {
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = state.timer.label,
                            color = CameraColors.Amber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            // App brand pill (minimal, refined!)
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(50))
                    .background(CameraColors.GlassPill)
                    .border(0.6.dp, CameraColors.GlassBorder, RoundedCornerShape(50))
                    .clickable { viewModel.setSettingsSheetVisible(true) }
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (state.settings.smartPostProcess && !isNormalMode) CameraColors.Emerald else CameraColors.TextMuted)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "camera",
                        color = CameraColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp,
                        maxLines = 1
                    )
                }
            }

            TopPillButton(onClick = viewModel::cycleGridOverlay) {
                Icon(
                    imageVector = Icons.Rounded.GridOn,
                    contentDescription = "Grade",
                    tint = if (state.settings.gridOverlay != GridOverlayType.NONE) CameraColors.Amber else CameraColors.TextPrimary,
                    modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = uiIconRotation }
                )
            }

            TopPillButton(onClick = { viewModel.setSettingsSheetVisible(true) }) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Configurações",
                    tint = CameraColors.TextPrimary,
                    modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = uiIconRotation }
                )
            }
        }

        }

        if (state.cleanMode) {
            var cleanHintVisible by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                delay(2200L)
                cleanHintVisible = false
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { viewModel.toggleCleanMode() })
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                if (cleanHintVisible) {
                    Text(
                        text = "Modo limpo · toque para sair",
                        color = Color.White.copy(alpha = 0.86f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(bottom = 26.dp)
                            .clip(RoundedCornerShape(50))
                            .background(CameraColors.GlassPill)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Timer countdown big indicator
        if (state.countdownRemaining > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = state.countdownRemaining,
                    transitionSpec = {
                        (scaleIn(initialScale = 1.6f) + fadeIn()) togetherWith fadeOut()
                    },
                    label = "countdown"
                ) { n ->
                    Text(
                        text = n.toString(),
                        color = Color.White,
                        fontSize = 84.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Shutter flash pulse
        if (animatedFlash > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = animatedFlash))
            )
        }

        // Background optimization pill (does not block shooting another photo)
        AnimatedVisibility(
            visible = state.isProcessing && !state.cleanMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 86.dp, end = 8.dp)
        ) {
            val pending = state.pendingCaptures
            val fipPending = state.pendingFipCaptures
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xD80A0D12))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                CircularProgressIndicator(
                    color = CameraColors.Amber,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = when {
                        fipPending > 0 && pending > 1 -> "Processando FIP · $pending fotos…"
                        fipPending > 0 -> "Processando FIP…"
                        pending > 1 -> "Otimizando $pending fotos…"
                        else -> "Otimizando foto…"
                    },
                    color = CameraColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
    }
}

@Composable
private fun TopPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier.size(38.dp),
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(CameraColors.GlassPill)
            .border(0.6.dp, CameraColors.GlassBorder, RoundedCornerShape(50))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun PortraitFxRow(
    fx: Int,
    onFxChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = null,
            tint = CameraColors.Amber,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = "Desfoque",
            color = CameraColors.TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        Slider(
            value = fx.toFloat(),
            onValueChange = { onFxChange(it.roundToInt().coerceIn(0, 16)) },
            valueRange = 0f..16f,
            steps = 15,
            colors = SliderDefaults.colors(
                thumbColor = CameraColors.Amber,
                activeTrackColor = CameraColors.Amber,
                inactiveTrackColor = Color.White.copy(alpha = 0.20f)
            ),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        )
        Text(
            text = "FX $fx",
            color = CameraColors.Amber,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(40.dp)
        )
    }
}

@Composable
private fun RecordingPill(
    elapsedMs: Long,
    paused: Boolean,
    qualityLabel: String,
    accent: Color,
    audioDb: Float,
    audioActive: Boolean,
    locked: Boolean,
    thermalWarning: String?,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .glow(if (paused) CameraColors.Amber else accent, spread = 8.dp, alpha = 0.18f)
            .clip(RoundedCornerShape(50))
            .background(Color(0xE60B0D12))
            .border(0.8.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(if (paused) CameraColors.Amber else accent)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = if (paused) "PAUSA" else "REC",
            color = if (paused) CameraColors.Amber else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = formatRecordingElapsed(elapsedMs),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = qualityLabel,
            color = CameraColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
        Spacer(Modifier.width(8.dp))
        // Discreet VU meter from CameraX audioStats.audioAmplitude.
        val level = if (audioActive) ((audioDb + 60f) / 60f).coerceIn(0f, 1f) else 0f
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            for (i in 0 until 5) {
                val threshold = i / 5f
                val on = audioActive && level > threshold
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height((5 + i * 2).dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(
                            when {
                                !on -> Color.White.copy(alpha = 0.18f)
                                i >= 4 -> CameraColors.Danger
                                i >= 3 -> CameraColors.Amber
                                else -> CameraColors.Emerald
                            }
                        )
                )
            }
        }
        if (locked) {
            Spacer(Modifier.width(7.dp))
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "AE/AF travado",
                tint = CameraColors.Amber,
                modifier = Modifier.size(12.dp)
            )
        }
        if (thermalWarning != null) {
            Spacer(Modifier.width(7.dp))
            Text(
                text = "TÉRMICO",
                color = CameraColors.Amber,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun formatRecordingElapsed(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
}

/** Keeps taps on the chrome (top bar / bottom deck) from reaching the viewfinder below. */
private fun Modifier.blockTouchesBehind(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent()
        }
    }
}

@Composable
private fun ZoomPillsRow(
    currentZoom: Float,
    minZoom: Float,
    maxZoom: Float,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val stops = remember(minZoom, maxZoom) {
        buildList {
            if (minZoom <= 0.72f) add(0.6f)
            add(1f)
            if (maxZoom >= 2f) add(2f)
            if (maxZoom >= 4f) add(4f)
        }
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(CameraColors.GlassPill)
            .border(0.6.dp, CameraColors.GlassBorder, RoundedCornerShape(50))
            .padding(horizontal = 5.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        stops.forEach { stop ->
            val selected = when {
                stop < 1f -> currentZoom < 0.88f
                else -> abs(currentZoom - stop) < maxOf(0.16f, stop * 0.13f)
            }
            val label = if (stop % 1f == 0f) "${stop.toInt()}×" else String.format(Locale.US, "%.1f×", stop)
            val press = remember(stop) { MutableInteractionSource() }
            val background by animateColorAsState(
                targetValue = if (selected) CameraColors.Amber else Color.Transparent,
                label = "zoomColor"
            )
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .pressScale(press)
                    .glow(CameraColors.Amber, spread = 6.dp, alpha = if (selected) 0.35f else 0f)
                    .clip(CircleShape)
                    .background(background)
                    .clickable(
                        interactionSource = press,
                        indication = LocalIndication.current
                    ) { onSelectZoom(stop) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) Color(0xFF140D00) else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun MiniToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    iconRotation: Float = 0f,
    onClick: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    val background by animateColorAsState(
        targetValue = if (active) CameraColors.AmberSoft else CameraColors.SurfaceDark,
        label = "toolBackground"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) CameraColors.Amber else CameraColors.GlassBorder,
        label = "toolBorder"
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) CameraColors.Amber else CameraColors.TextSecondary,
        label = "toolIcon"
    )
    val textColor by animateColorAsState(
        targetValue = if (active) CameraColors.Amber else CameraColors.TextPrimary,
        label = "toolText"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 44.dp)
            .pressScale(press)
            .glow(CameraColors.Amber, spread = 5.dp, alpha = if (active) 0.25f else 0f)
            .clip(RoundedCornerShape(50))
            .background(background)
            .border(0.7.dp, borderColor, RoundedCornerShape(50))
            .clickable(
                interactionSource = press,
                indication = LocalIndication.current
            ) { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(15.dp).graphicsLayer { rotationZ = iconRotation }
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun ZebraPeakingHost(
    viewModel: CameraViewModel,
    showZebra: Boolean,
    showPeaking: Boolean
) {
    if (!showZebra && !showPeaking) return
    val analysis by viewModel.liveAnalysis.collectAsState()
    ZebraPeakingOverlay(
        analysis = analysis,
        showZebra = showZebra,
        showPeaking = showPeaking
    )
}

@Composable
private fun LiveHistogramHost(
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier
) {
    val analysis by viewModel.liveAnalysis.collectAsState()
    MiniHistogram(bins = analysis.histogram, modifier = modifier)
}

@Composable
private fun CoachHudHost(
    viewModel: CameraViewModel,
    tip: CoachingTip,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onDismiss: () -> Unit,
    onApplyAction: (CoachingTip) -> Unit,
    onOpenFullGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val analysis by viewModel.liveAnalysis.collectAsState()
    CoachHud(
        scene = analysis.scene,
        tip = tip,
        expanded = expanded,
        onToggleExpand = onToggleExpand,
        onDismiss = onDismiss,
        onApplyAction = onApplyAction,
        onOpenFullGuide = onOpenFullGuide,
        modifier = modifier
    )
}

@Composable
private fun rememberAutoSceneHint(viewModel: CameraViewModel): String {
    val analysis by viewModel.liveAnalysis.collectAsState()
    return if (analysis.scene != SceneType.BALANCED) analysis.scene.label else ""
}
