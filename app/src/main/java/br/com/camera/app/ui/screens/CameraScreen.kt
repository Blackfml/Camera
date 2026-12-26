package br.com.camera.app.ui.screens

import android.os.SystemClock
import br.com.camera.app.ui.*

import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.viewinterop.AndroidView
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.FlashOption
import br.com.camera.app.model.GridOverlayType
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.SceneType
import br.com.camera.app.model.VideoStabilizationMode
import br.com.camera.app.ui.CameraUiState
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.components.ZebraPeakingOverlay
import br.com.camera.app.ui.components.AgslPreviewOverlay
import br.com.camera.app.processing.SunLightPredictor
import br.com.camera.app.ui.components.CoachHud
import br.com.camera.app.ui.components.CompositionGridOverlay
import br.com.camera.app.ui.components.FocusEvSlider
import br.com.camera.app.ui.components.FocusReticle
import br.com.camera.app.ui.components.FrontFlashRing
import br.com.camera.app.ui.components.HorizonLevelOverlay
import br.com.camera.app.ui.components.LivePresetTint
import br.com.camera.app.ui.components.LiveRecipeTint
import br.com.camera.app.ui.components.MiniHistogram
import br.com.camera.app.ui.components.PresetCarouselBar
import br.com.camera.app.ui.components.ProControlsBar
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
    val liveAnalysis by viewModel.liveAnalysis.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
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
    val videoAccent = CameraColors.Danger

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraColors.Obsidian)
    ) {
        // === FULL-SCREEN LIVE VIEWFINDER (edge-to-edge, behind the controls) ===
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.mode, state.minZoom, state.maxZoom) {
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
                                val isDouble = now - lastTapAt <= 300L &&
                                    (down.position - lastTapPos).getDistance() < doubleTapSlop
                                if (duration >= 550L) {
                                    focusPoint = down.position.x to down.position.y
                                    focusVisible = true
                                    viewModel.tapToFocus(down.position.x, down.position.y, lock = true)
                                    lastTapAt = 0L
                                } else if (isDouble) {
                                    viewModel.switchLens()
                                    lastTapAt = 0L
                                } else {
                                    focusPoint = down.position.x to down.position.y
                                    focusVisible = true
                                    viewModel.tapToFocus(down.position.x, down.position.y, lock = false)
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
            val frontSoftwareWide = state.lensFacing == androidx.camera.core.CameraSelector.LENS_FACING_FRONT &&
                state.currentZoom < 0.88f
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        previewViewRef = this
                        viewModel.initAndBind(lifecycleOwner, this)
                    }
                },
                update = { pv ->
                    // Front 0.6x "wide selfie": show the full 4:3 sensor width (letterboxed)
                    pv.scaleType = if (frontSoftwareWide) {
                        PreviewView.ScaleType.FIT_CENTER
                    } else {
                        PreviewView.ScaleType.FILL_CENTER
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Composition Guides (Thirds / Golden / Symmetry / Portrait / Flat-lay)
            CompositionGridOverlay(gridType = state.settings.gridOverlay)

            if (!isVideoMode) {
                val sun = sunPrediction
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 64.dp, end = 12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (sun.isGoldenNow) CameraColors.AmberSoft else CameraColors.GlassPill)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(sun.label, color = if (sun.isGoldenNow) CameraColors.Amber else CameraColors.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            AgslPreviewOverlay(recipe = state.autoAiPreviewRecipe, enabled = state.settings.agslPreview && !isVideoMode)
            ZebraPeakingOverlay(
                analysis = liveAnalysis,
                showZebra = state.settings.showZebraStripes,
                showPeaking = state.settings.showFocusPeaking
            )

            // Live color profile preview (preset or Auto IA recipe computed from the scene)
            if (state.settings.smartPostProcess && !isVideoMode) {
                if (state.selectedPreset == PhotoPreset.AUTO_AI) {
                    LiveRecipeTint(recipe = state.autoAiPreviewRecipe)
                } else {
                    LivePresetTint(preset = state.selectedPreset)
                }
            }

            // Front camera ring light (soft AMOLED screen flash for night selfies)
            val frontFlashOn = state.lensFacing == androidx.camera.core.CameraSelector.LENS_FACING_FRONT &&
                (state.flash == FlashOption.ON || state.flash == FlashOption.AUTO)
            if (frontFlashOn) {
                FrontFlashRing(brightness = if (animatedFlash > 0.01f) 1f else 0.55f)
            }

            // Electronic Horizon Level
            if (state.settings.showLevel) {
                HorizonLevelOverlay(
                    level = state.level,
                    isFlatLayMode = state.settings.gridOverlay == GridOverlayType.FLAT_LAY
                )
            }

            // Focus Reticle + vertical EV slider (tap to focus, then drag up/down to adjust exposure)
            val fp = focusPoint
            if (fp != null && (focusVisible || state.manual.focusLocked)) {
                val evVal = state.manual.evIndex * state.manual.evStep
                val evLabel = if (evVal != 0f) String.format("%+.1f EV", evVal) else null
                FocusReticle(
                    x = fp.first,
                    y = fp.second,
                    locked = state.manual.focusLocked,
                    evText = evLabel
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
                    MiniHistogram(
                        bins = liveAnalysis.histogram,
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
                    CoachHud(
                        scene = liveAnalysis.scene,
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
                            .padding(bottom = 12.dp)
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
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CameraColors.GlassPill)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                } else {
                    val autoRecipe = state.autoAiPreviewRecipe
                    val autoHints = buildList {
                        if (liveAnalysis.scene != SceneType.BALANCED) add(liveAnalysis.scene.label)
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
                                    Text(
                                        text = if (autoHints.isEmpty()) "Auto IA"
                                        else "Auto IA · ${autoHints.take(2).joinToString(" · ")}",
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
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CameraColors.GlassPill)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (state.selectedPreset != PhotoPreset.AUTO_AI) {
                                if (state.manual.evIndex != 0) Spacer(Modifier.height(4.dp))
                                Text(
                                    text = state.selectedPreset.label,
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

            // === EXPANDABLE PRESET OR PRO CONTROLS STRIP ===
            AnimatedVisibility(visible = state.showPresetStrip) {
                PresetCarouselBar(
                    selectedPreset = state.selectedPreset,
                    onSelect = viewModel::selectPreset
                )
            }
            AnimatedVisibility(visible = state.showProSliders) {
                ProControlsBar(
                    manual = state.manual,
                    isoRange = state.isoRange,
                    shutterRangeNs = state.shutterRangeNs,
                    supportsManualSensor = state.supportsManualSensor,
                    onEvChange = viewModel::setEvIndex,
                    onIsoChange = viewModel::setManualIso,
                    onShutterChange = viewModel::setManualShutter,
                    onWbChange = viewModel::setWbMode,
                    onReset = viewModel::resetManualSettings
                )
            }

            // === BOTTOM DECK: MODES + SHUTTER + ACTIONS (overlaid on preview with gradient scrim) ===
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.14f to Color.Black.copy(alpha = 0.78f),
                            1f to Color.Black.copy(alpha = 0.95f)
                        )
                    )
                    .blockTouchesBehind()
                    .navigationBarsPadding()
                    .padding(top = 6.dp, bottom = 10.dp)
            ) {
                // Portrait mode: adjustable background blur (FX 0..16)
                if (state.mode == CameraMode.PORTRAIT && !isVideoMode) {
                    PortraitFxRow(
                        fx = state.settings.portraitFx,
                        onFxChange = viewModel::setPortraitFx
                    )
                    Spacer(Modifier.height(2.dp))
                }

                // Mode Switcher Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CameraMode.entries.forEach { mode ->
                        val selected = state.mode == mode
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { viewModel.setMode(mode) }
                                .padding(horizontal = 9.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = mode.label,
                                color = if (selected) CameraColors.Amber else CameraColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = 0.6.sp
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .size(width = if (selected) 16.dp else 0.dp, height = 2.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(CameraColors.Amber)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Secondary utility bar (Presets, Pro sliders, Tips Library — or Video quality)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isVideoMode) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MiniToolButton(
                                icon = Icons.Rounded.Videocam,
                                label = state.videoQuality.shortLabel,
                                active = false,
                                onClick = viewModel::cycleVideoQuality
                            )
                            MiniToolButton(
                                icon = Icons.Rounded.Speed,
                                label = "${state.videoFps} fps",
                                active = state.videoFps >= 60,
                                onClick = viewModel::cycleVideoFps
                            )
                            MiniToolButton(
                                icon = Icons.Rounded.Timelapse,
                                label = if (state.timelapseInterval == br.com.camera.app.model.TimelapseInterval.OFF) "Timelapse" else "TL ${state.timelapseInterval.label}",
                                active = state.timelapseInterval != br.com.camera.app.model.TimelapseInterval.OFF,
                                onClick = viewModel::cycleTimelapseInterval
                            )
                            MiniToolButton(
                                icon = Icons.Rounded.CenterFocusStrong,
                                label = state.videoStabilization.label,
                                active = state.videoStabilization != VideoStabilizationMode.OFF,
                                onClick = viewModel::cycleVideoStabilization
                            )
                            MiniToolButton(
                                icon = if (state.isVideoMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                label = if (state.isVideoMuted) "Mudo" else "Áudio",
                                active = !state.isVideoMuted,
                                onClick = viewModel::toggleVideoMute
                            )
                            if (state.flash == FlashOption.ON) {
                                MiniToolButton(
                                    icon = Icons.Rounded.FlashOn,
                                    label = "Tocha ${when (state.torchStrengthLevel) { 1 -> "Baixa"; 2 -> "Média"; else -> "Alta" }}",
                                    active = true,
                                    onClick = viewModel::cycleTorchStrength
                                )
                            }
                            MiniToolButton(
                                icon = if (state.aeAfLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                label = "AE/AF",
                                active = state.aeAfLocked,
                                onClick = viewModel::toggleAeAfLock
                            )
                            MiniToolButton(
                                icon = Icons.Rounded.Lightbulb,
                                label = "Dicas",
                                active = false,
                                onClick = viewModel::openTipsLibrary
                            )
                        }
                    } else {
                        MiniToolButton(
                            icon = Icons.Rounded.AutoAwesome,
                            label = state.selectedPreset.label,
                            active = state.showPresetStrip,
                            onClick = viewModel::togglePresetStrip
                        )
                        MiniToolButton(
                            icon = Icons.Rounded.Tune,
                            label = "Ajustes",
                            active = state.showProSliders,
                            onClick = viewModel::toggleProSliders
                        )
                        MiniToolButton(
                            icon = Icons.Rounded.PhotoLibrary,
                            label = "Galeria",
                            active = false,
                            onClick = viewModel::openGallery
                        )
                        MiniToolButton(
                            icon = Icons.Rounded.Nightlight,
                            label = if (state.longExposureMode == br.com.camera.app.model.LongExposureMode.OFF) "Longa exp." else state.longExposureMode.label,
                            active = state.longExposureMode != br.com.camera.app.model.LongExposureMode.OFF,
                            onClick = viewModel::cycleLongExposure
                        )
                        MiniToolButton(
                            icon = Icons.Rounded.Lightbulb,
                            label = "Dicas Pro",
                            active = false,
                            onClick = viewModel::openTipsLibrary
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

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
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(CameraColors.SurfaceElevated)
                            .border(1.dp, CameraColors.GlassBorder, RoundedCornerShape(14.dp))
                            .clickable {
                                if (recordingSnapshot) viewModel.captureVideoSnapshot()
                                else viewModel.openStudioForLastPhoto()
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
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .scale(shutterScale)
                            .clip(CircleShape)
                            .border(
                                3.5.dp,
                                if (isVideoMode && state.isRecording) videoAccent else Color.White,
                                CircleShape
                            )
                            .clickable { viewModel.onShutterClicked() },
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
                                .clip(CircleShape)
                                .background(CameraColors.SurfaceElevated)
                                .border(0.8.dp, CameraColors.GlassBorder, CircleShape)
                                .clickable { viewModel.toggleVideoPause() },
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
                                .clip(CircleShape)
                                .background(CameraColors.SurfaceElevated)
                                .border(0.8.dp, CameraColors.GlassBorder, CircleShape)
                                .clickable { viewModel.switchLens() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = "Virar câmera",
                                tint = CameraColors.TextPrimary,
                                modifier = Modifier.size(25.dp)
                            )
                        }
                    }
                }
            }
        }

        // === TOP QUICK BAR (overlaid on preview with gradient scrim) ===
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.66f),
                        0.72f to Color.Black.copy(alpha = 0.26f),
                        1f to Color.Transparent
                    )
                )
                .statusBarsPadding()
                .blockTouchesBehind()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = viewModel::cycleFlash) {
                val icon = when (state.flash) {
                    FlashOption.OFF -> Icons.Rounded.FlashOff
                    FlashOption.AUTO -> Icons.Rounded.FlashAuto
                    FlashOption.ON -> Icons.Rounded.FlashOn
                }
                Icon(
                    imageVector = icon,
                    contentDescription = "Flash",
                    tint = if (state.flash == FlashOption.OFF) CameraColors.TextSecondary else CameraColors.Amber
                )
            }

            IconButton(onClick = viewModel::cycleTimer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = "Timer",
                        tint = if (state.timer.seconds > 0) CameraColors.Amber else CameraColors.TextSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                    if (state.timer.seconds > 0) {
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = state.timer.label,
                            color = CameraColors.Amber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // App brand pill (minimal, refined!)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CameraColors.SurfaceDark)
                    .border(0.6.dp, CameraColors.GlassBorder, RoundedCornerShape(50))
                    .clickable { viewModel.setSettingsSheetVisible(true) }
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (state.settings.smartPostProcess) CameraColors.Emerald else CameraColors.TextMuted)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "camera",
                        color = CameraColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp
                    )
                }
            }

            IconButton(onClick = viewModel::cycleGridOverlay) {
                Icon(
                    imageVector = Icons.Rounded.GridOn,
                    contentDescription = "Grade",
                    tint = if (state.settings.gridOverlay != GridOverlayType.NONE) CameraColors.Amber else CameraColors.TextSecondary
                )
            }

            IconButton(onClick = { viewModel.setSettingsSheetVisible(true) }) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Configurações",
                    tint = CameraColors.TextSecondary
                )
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
                Text(
                    text = state.countdownRemaining.toString(),
                    color = Color.White,
                    fontSize = 84.sp,
                    fontWeight = FontWeight.Bold
                )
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
            visible = state.isProcessing,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 86.dp, end = 8.dp)
        ) {
            val pending = state.pendingCaptures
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
                    text = if (pending > 1) "Otimizando $pending fotos…" else "Otimizando foto…",
                    color = CameraColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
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
    val transition = rememberInfiniteTransition(label = "recBlink")
    val dotAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recDotAlpha"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xE60B0D12))
            .border(0.8.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .alpha(if (paused) 1f else dotAlpha)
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
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = String.format(Locale.US, "%.1f×", currentZoom),
            color = CameraColors.Amber,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        stops.forEach { stop ->
            val selected = if (stop == 0.6f) currentZoom < 0.85f
                else kotlin.math.abs(currentZoom - stop) < 0.15f
            val label = when {
                stop < 1f -> "0.6"
                else -> stop.toInt().toString()
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (selected) CameraColors.Amber else Color.Transparent)
                    .clickable { onSelectZoom(stop) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) Color(0xFF140D00) else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum")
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
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(50))
            .background(if (active) CameraColors.AmberSoft else CameraColors.SurfaceDark)
            .border(
                0.7.dp,
                if (active) CameraColors.Amber else CameraColors.GlassBorder,
                RoundedCornerShape(50)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) CameraColors.Amber else CameraColors.TextSecondary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = if (active) CameraColors.Amber else CameraColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
