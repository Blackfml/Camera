package br.com.camera.app.ui.screens

import br.com.camera.app.ui.*

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Rotate90DegreesCcw
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.PresetExportFormat
import br.com.camera.app.model.PresetType
import br.com.camera.app.model.SavedPreset
import br.com.camera.app.model.StudioLookPreset
import br.com.camera.app.model.StudioVariation
import br.com.camera.app.ui.CameraUiState
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.components.glow
import br.com.camera.app.ui.components.pressScale
import br.com.camera.app.ui.theme.CameraColors
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class StudioTab(val label: String) {
    PRESETS("Estilos"),
    LIGHT("Luz"),
    COLOR("Cor"),
    HSL("HSL"),
    DETAIL("Detalhe"),
    CROP("Cortar")
}

@Composable
fun StudioScreen(
    state: CameraUiState,
    viewModel: CameraViewModel
) {
    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.openStudioForUri(uri)
    }

    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.loadStudioLut(uri)
    }
    var splitFraction by remember { mutableFloatStateOf(0.55f) }
    var compareEnabled by remember { mutableStateOf(true) }
    var activeTab by remember { mutableStateOf(StudioTab.PRESETS) }
    var fullscreenPreview by remember { mutableStateOf(false) }
    var evalExpanded by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var previewZoom by remember { mutableFloatStateOf(1f) }
    var previewPan by remember { mutableStateOf(Offset.Zero) }
    var showOriginal by remember { mutableStateOf(false) }
    var panelCollapsed by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    BackHandler(enabled = fullscreenPreview) { fullscreenPreview = false }

    LaunchedEffect(Unit) { viewModel.refreshPresetLibrary() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraColors.Obsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Compact Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (fullscreenPreview) fullscreenPreview = false else viewModel.openCameraScreen()
                },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Voltar",
                    tint = CameraColors.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = "Estúdio",
                color = CameraColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            HeaderIcon(
                icon = Icons.Rounded.PhotoLibrary,
                description = "Importar foto",
                tint = CameraColors.TextPrimary
            ) {
                galleryPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
            HeaderIcon(
                icon = if (fullscreenPreview) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                description = if (fullscreenPreview) "Sair da tela cheia" else "Tela cheia",
                tint = if (fullscreenPreview) CameraColors.Amber else CameraColors.TextPrimary
            ) { fullscreenPreview = !fullscreenPreview }
            HeaderIcon(
                icon = Icons.Rounded.Share,
                description = "Compartilhar",
                tint = CameraColors.TextPrimary,
                onClick = viewModel::shareStudioPhoto
            )
        }

        // Photo Before/After Interactive Canvas (large, + fullscreen mode)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(if (fullscreenPreview) Modifier else Modifier.padding(horizontal = 8.dp))
                .clip(if (fullscreenPreview) RoundedCornerShape(0.dp) else RoundedCornerShape(16.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val orig = state.studioOriginalBitmap
            val edited = state.studioEditedBitmap

            if (orig != null && edited != null) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                showOriginal = true
                                try {
                                    waitForUpOrCancellation()
                                } finally {
                                    showOriginal = false
                                }
                            }
                        }
                        .then(
                            if (state.studioWbPicking) Modifier.pointerInput(orig, edited) {
                                detectTapGestures { offset ->
                                    val viewW = size.width.toFloat().coerceAtLeast(1f)
                                    val viewH = size.height.toFloat().coerceAtLeast(1f)
                                    val scale = minOf(viewW / orig.width, viewH / orig.height)
                                    val dispW = orig.width * scale
                                    val dispH = orig.height * scale
                                    val left = (viewW - dispW) / 2f
                                    val top = (viewH - dispH) / 2f
                                    val nx = (offset.x - left) / dispW
                                    val ny = (offset.y - top) / dispH
                                    if (nx in 0f..1f && ny in 0f..1f) {
                                        viewModel.applyStudioWbAt(nx, ny)
                                    }
                                }
                            } else Modifier
                        )
                        .pointerInput(compareEnabled, state.studioWbPicking) {
                            if (!state.studioWbPicking) detectTransformGestures { centroid, pan, zoomChange, _ ->
                                when {
                                    zoomChange != 1f -> {
                                        previewZoom = (previewZoom * zoomChange).coerceIn(1f, 6f)
                                        previewPan = if (previewZoom > 1f) previewPan + pan else Offset.Zero
                                    }
                                    previewZoom > 1.01f -> {
                                        previewPan += pan
                                    }
                                    compareEnabled -> {
                                        val pad = 16.dp.toPx()
                                        val usable = (size.width - 2f * pad).coerceAtLeast(1f)
                                        val raw = ((centroid.x - pad) / usable).coerceIn(0.05f, 0.95f)
                                        val snapped = if (abs(raw - 0.5f) < 0.025f) 0.5f else raw
                                        if (snapped == 0.5f && abs(splitFraction - 0.5f) >= 0.025f) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        splitFraction = snapped
                                    }
                                }
                            }
                        }
                ) {
                    val density = LocalDensity.current
                    val widthPx = with(density) { maxWidth.toPx() }

                    // Hold anywhere on the photo to inspect the untouched original.
                    Image(
                        bitmap = (if (showOriginal) orig else edited).asImageBitmap(),
                        contentDescription = if (showOriginal) "Original" else "Depois",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = previewZoom; scaleY = previewZoom
                            translationX = previewPan.x; translationY = previewPan.y
                        }
                    )

                    // Original clipped to left side when split enabled
                    if (compareEnabled && !showOriginal) {
                        Image(
                            bitmap = orig.asImageBitmap(),
                            contentDescription = "Antes",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = previewZoom; scaleY = previewZoom
                                    translationX = previewPan.x; translationY = previewPan.y
                                }
                                .drawWithContent {
                                    clipRect(right = size.width * splitFraction) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                        )

                        // Vertical handle line
                        Box(
                            modifier = Modifier
                                .offset { IntOffset((widthPx * splitFraction - 1.dp.toPx()).roundToInt(), 0) }
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.85f))
                        )
                        Box(
                            modifier = Modifier
                                .offset { IntOffset((widthPx * splitFraction - 16.dp.toPx()).roundToInt(), 0) }
                                .align(Alignment.CenterStart)
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(CameraColors.Amber)
                                .border(2.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.CompareArrows,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Before / After pills
                        Text(
                            text = "ANTES",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(CameraColors.GlassPill)
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                        Text(
                            text = "DEPOIS",
                            color = CameraColors.Amber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(CameraColors.GlassPill)
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }

                    if (showOriginal) {
                        Text(
                            text = "ORIGINAL",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 10.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(CameraColors.GlassPill)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xB3000000))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudioCornerButton(Icons.Rounded.Info, "Info", active = showInfo) { showInfo = !showInfo }
                    StudioCornerButton(
                        Icons.AutoMirrored.Rounded.CompareArrows,
                        "Antes e depois",
                        active = compareEnabled
                    ) { compareEnabled = !compareEnabled }
                    StudioCornerButton(
                        Icons.AutoMirrored.Rounded.Undo,
                        "Desfazer",
                        enabled = state.studioCanUndo
                    ) { viewModel.undoStudioRecipe() }
                    StudioCornerButton(
                        Icons.AutoMirrored.Rounded.Redo,
                        "Refazer",
                        enabled = state.studioCanRedo
                    ) { viewModel.redoStudioRecipe() }
                    StudioCornerButton(Icons.Rounded.Refresh, "Redefinir") { viewModel.resetStudioRecipe() }
                }
            }

            if (state.isStudioWorking) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.4f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = CameraColors.Amber)
                }
            }
        }

        if (!fullscreenPreview) {
            // Compact Evaluation Bar + 1-Tap Auto IA (expandable details)
            val evaluation = state.studioEvaluation
            if (evaluation != null) {
                val displayedScore = if (state.studioLiveScore > 0) state.studioLiveScore else evaluation.score
                val beforeScore = if (state.studioBeforeScore > 0) state.studioBeforeScore else evaluation.score
                val scoreColor = when {
                    displayedScore >= 88 -> CameraColors.Emerald
                    displayedScore >= 72 -> CameraColors.Amber
                    else -> CameraColors.Cyan
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CameraColors.SurfaceDark)
                        .border(0.6.dp, CameraColors.GlassBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .width(58.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(scoreColor.copy(alpha = 0.16f))
                                .border(1.3.dp, scoreColor, RoundedCornerShape(9.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$beforeScore → $displayedScore",
                                color = scoreColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.width(7.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = evaluation.verdict,
                                color = CameraColors.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = evaluation.improvements.firstOrNull()
                                    ?: evaluation.strengths.firstOrNull().orEmpty(),
                                color = CameraColors.TextSecondary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { evalExpanded = !evalExpanded },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                if (evalExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (evalExpanded) "Recolher avaliação" else "Ver avaliação completa",
                                tint = CameraColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(2.dp))
                        val autoAiActive = state.studioPreset == PhotoPreset.AUTO_AI
                        val autoAiPress = remember { MutableInteractionSource() }
                        Button(
                            onClick = viewModel::applyStudioAutoEnhance,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (autoAiActive) CameraColors.Emerald else CameraColors.Amber,
                                contentColor = if (autoAiActive) Color(0xFF031F0E) else Color(0xFF1A1200)
                            ),
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            interactionSource = autoAiPress,
                            modifier = Modifier
                                .height(30.dp)
                                .glow(
                                    if (autoAiActive) CameraColors.Emerald else CameraColors.Amber,
                                    spread = 10.dp,
                                    alpha = 0.25f
                                )
                                .pressScale(autoAiPress)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Auto IA", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (evalExpanded && (evaluation.strengths.isNotEmpty() || evaluation.improvements.size > 1)) {
                        Spacer(Modifier.height(5.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            evaluation.strengths.forEach { str ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CameraColors.EmeraldSoft)
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = CameraColors.Emerald, modifier = Modifier.size(11.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(str, color = CameraColors.Emerald, fontSize = 10.sp)
                                }
                            }
                            evaluation.improvements.drop(1).forEach { imp ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CameraColors.AmberSoft)
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Icon(Icons.Rounded.TipsAndUpdates, null, tint = CameraColors.Amber, modifier = Modifier.size(11.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(imp, color = CameraColors.Amber, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showInfo,
                enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.97f),
                exit = fadeOut(tween(120))
            ) {
                StudioInfoPanel(state = state, onClose = { showInfo = false })
            }

            // Editing Controls Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StudioTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    val press = remember(tab) { MutableInteractionSource() }
                    val background by animateColorAsState(
                        targetValue = if (selected) CameraColors.SurfaceElevated else Color.Transparent,
                        label = "studioTabBackground"
                    )
                    val borderColor by animateColorAsState(
                        targetValue = if (selected) CameraColors.Amber else Color.Transparent,
                        label = "studioTabBorder"
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (selected) CameraColors.Amber else CameraColors.TextSecondary,
                        label = "studioTabText"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .pressScale(press)
                            .glow(CameraColors.Amber, spread = 4.dp, alpha = if (selected) 0.22f else 0f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(background)
                            .border(
                                0.7.dp,
                                borderColor,
                                RoundedCornerShape(9.dp)
                            )
                            .clickable(
                                interactionSource = press,
                                indication = LocalIndication.current
                            ) { activeTab = tab }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            color = textColor,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { panelCollapsed = !panelCollapsed }
                    .padding(horizontal = 12.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (panelCollapsed) "Mostrar controles" else "Recolher controles",
                    color = CameraColors.TextSecondary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = if (panelCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                    contentDescription = if (panelCollapsed) "Expandir painel" else "Recolher painel",
                    tint = CameraColors.TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }

            if (!panelCollapsed) {
            // Controls Area (scrollable per tab)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                when (activeTab) {
                    StudioTab.PRESETS -> PresetsTabContent(
                        state = state,
                        viewModel = viewModel
                    )

                    StudioTab.LIGHT -> {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            StudioSlider("Exposição", state.studioRecipe.exposureEv, -1f..1f) {
                                viewModel.updateStudioRecipe(state.studioRecipe.copy(exposureEv = it))
                            }
                            StudioSlider("Contraste", state.studioRecipe.contrast, -0.45f..0.45f) {
                                viewModel.updateStudioRecipe(state.studioRecipe.copy(contrast = it))
                            }
                            StudioSlider("Realces (Céu)", state.studioRecipe.highlights, -0.5f..0.5f) {
                                viewModel.updateStudioRecipe(state.studioRecipe.copy(highlights = it))
                            }
                            StudioSlider("Sombras", state.studioRecipe.shadows, -0.5f..0.5f) {
                                viewModel.updateStudioRecipe(state.studioRecipe.copy(shadows = it))
                            }
                        }
                    }

                    StudioTab.COLOR -> {
                        val recipe = state.studioRecipe
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            Text(
                                text = "Balanço de branco (WB)",
                                color = CameraColors.TextSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 3.dp)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StudioChoiceChip(
                                    "Auto",
                                    recipe.temperature == 0f && recipe.tint == 0f
                                ) { viewModel.updateStudioRecipe(recipe.copy(temperature = 0f, tint = 0f)) }
                                StudioChoiceChip(
                                    "Quente",
                                    recipe.temperature == 0.12f && recipe.tint == 0.02f
                                ) { viewModel.updateStudioRecipe(recipe.copy(temperature = 0.12f, tint = 0.02f)) }
                                StudioChoiceChip(
                                    "Frio",
                                    recipe.temperature == -0.12f && recipe.tint == -0.02f
                                ) { viewModel.updateStudioRecipe(recipe.copy(temperature = -0.12f, tint = -0.02f)) }
                                StudioChoiceChip(
                                    "Magenta",
                                    recipe.tint == 0.10f
                                ) { viewModel.updateStudioRecipe(recipe.copy(tint = 0.10f)) }
                                StudioChoiceChip(
                                    "Verde",
                                    recipe.tint == -0.10f
                                ) { viewModel.updateStudioRecipe(recipe.copy(tint = -0.10f)) }
                                StudioChoiceChip(
                                    "Conta-gotas WB",
                                    state.studioWbPicking
                                ) { viewModel.toggleStudioWbPicker() }
                            }
                            if (state.studioWbPicking) {
                                Text(
                                    text = "Toque em uma área branca/cinza da foto para neutralizar o WB",
                                    color = CameraColors.Amber,
                                    fontSize = 9.sp,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            StudioSlider("Vibrância", recipe.vibrance, -0.4f..0.45f) {
                                viewModel.updateStudioRecipe(recipe.copy(vibrance = it))
                            }
                            StudioSlider("Saturação", recipe.saturation, -1f..0.45f) {
                                viewModel.updateStudioRecipe(recipe.copy(saturation = it))
                            }
                            StudioSlider("Temperatura", recipe.temperature, -0.45f..0.45f) {
                                viewModel.updateStudioRecipe(recipe.copy(temperature = it))
                            }
                            StudioSlider("Matiz", recipe.tint, -0.45f..0.45f) {
                                viewModel.updateStudioRecipe(recipe.copy(tint = it))
                            }
                            Text("Split Toning", color = CameraColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                            StudioSlider("Sombra (força)", recipe.splitShadowSat, -0.5f..0.5f) {
                                viewModel.updateStudioRecipe(recipe.copy(splitShadowSat = it))
                            }
                            StudioSlider("Sombra (matiz)", recipe.splitShadowHue, 0f..1f) {
                                viewModel.updateStudioRecipe(recipe.copy(splitShadowHue = it))
                            }
                            StudioSlider("Luz (força)", recipe.splitHighlightSat, -0.5f..0.5f) {
                                viewModel.updateStudioRecipe(recipe.copy(splitHighlightSat = it))
                            }
                            StudioSlider("Luz (matiz)", recipe.splitHighlightHue, 0f..1f) {
                                viewModel.updateStudioRecipe(recipe.copy(splitHighlightHue = it))
                            }
                            Text("Curva de Tons", color = CameraColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                            StudioSlider("Curva sombras", recipe.curveShadows, -0.5f..0.5f) {
                                viewModel.updateStudioRecipe(recipe.copy(curveShadows = it))
                            }
                            StudioSlider("Curva meios", recipe.curveMids, -0.5f..0.5f) {
                                viewModel.updateStudioRecipe(recipe.copy(curveMids = it))
                            }
                            StudioSlider("Curva luzes", recipe.curveHighlights, -0.5f..0.5f) {
                                viewModel.updateStudioRecipe(recipe.copy(curveHighlights = it))
                            }
                        }
                    }

                    StudioTab.HSL -> {
                        val recipe = state.studioRecipe
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            Text(
                                text = "Ajuste seletivo: escolha a cor e mexa só nela (estilo Lightroom)",
                                color = CameraColors.TextSecondary,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StudioChoiceChip("Pele", recipe.hueTarget == -0.86f) {
                                    viewModel.updateStudioRecipe(recipe.copy(hueTarget = -0.86f, hueSat = (recipe.hueSat.coerceIn(-0.5f, 0.5f))))
                                }
                                StudioChoiceChip("Céu azul", recipe.hueTarget == 0.20f) {
                                    viewModel.updateStudioRecipe(recipe.copy(hueTarget = 0.20f))
                                }
                                StudioChoiceChip("Verde", recipe.hueTarget == -0.38f) {
                                    viewModel.updateStudioRecipe(recipe.copy(hueTarget = -0.38f))
                                }
                                StudioChoiceChip("Laranja", recipe.hueTarget == -0.84f) {
                                    viewModel.updateStudioRecipe(recipe.copy(hueTarget = -0.84f))
                                }
                                StudioChoiceChip("Roxo", recipe.hueTarget == 0.52f) {
                                    viewModel.updateStudioRecipe(recipe.copy(hueTarget = 0.52f))
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            StudioSlider("Sat. na cor", recipe.hueSat, -0.5f..0.5f) {
                                viewModel.updateStudioRecipe(recipe.copy(hueSat = it))
                            }
                            StudioSlider("Lum. na cor", recipe.hueLum, -0.5f..0.5f) {
                                viewModel.updateStudioRecipe(recipe.copy(hueLum = it))
                            }
                        }
                    }

                    StudioTab.CROP -> {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            Text(
                                text = "CORTAR / EXTRAS",
                                color = CameraColors.Amber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 3.dp)
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StudioToolChip("Endireitar", Icons.Rounded.Straighten) { viewModel.autoLevelStudioPhoto() }
                                StudioToolChip("Girar", Icons.Rounded.Rotate90DegreesCcw) { viewModel.rotateStudioOriginalClockwise() }
                                StudioToolChip("Colagem", Icons.Rounded.Collections) { viewModel.shareStudioCollage() }
                            }
                            Spacer(Modifier.height(3.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StudioActionChip("Copiar", Icons.Rounded.ContentCopy, enabled = true, onClick = viewModel::copyStudioRecipe)
                                StudioActionChip("Colar", Icons.Rounded.ContentPaste, enabled = state.studioClipboardAvailable, onClick = viewModel::pasteStudioRecipe)
                                StudioActionChip("LUT", Icons.Rounded.FilterBAndW, enabled = true, onClick = { lutPicker.launch(arrayOf("*/*")) })
                                state.studioLutName?.let { name ->
                                    Text(
                                        text = "$name ✕",
                                        color = CameraColors.Cyan,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clickable { viewModel.clearStudioLut() }
                                            .padding(3.dp)
                                    )
                                }
                                if (previewZoom > 1.01f) {
                                    Text(
                                        text = "${"%.1f".format(previewZoom)}×",
                                        color = CameraColors.Amber,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clickable { previewZoom = 1f; previewPan = Offset.Zero }
                                            .padding(4.dp)
                                    )
                                }
                            }
                            StudioSlider("Perspectiva (keystone)", state.studioKeystone, -0.4f..0.4f) {
                                viewModel.setStudioKeystone(it)
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                StudioChoiceChip("Original", state.studioCropRatio == null) { viewModel.setStudioCropRatio(null) }
                                StudioChoiceChip("1:1", state.studioCropRatio == 1f) { viewModel.setStudioCropRatio(1f) }
                                StudioChoiceChip("4:5", state.studioCropRatio == 0.8f) { viewModel.setStudioCropRatio(0.8f) }
                                StudioChoiceChip("16:9", state.studioCropRatio == 16f / 9f) { viewModel.setStudioCropRatio(16f / 9f) }
                                StudioChoiceChip("9:16", state.studioCropRatio == 9f / 16f) { viewModel.setStudioCropRatio(9f / 16f) }
                                StudioChoiceChip("Espelhar", state.studioMirror) { viewModel.toggleStudioMirror() }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 5.dp).horizontalScroll(rememberScrollState())
                            ) {
                                StudioChoiceChip("Exportar 1:1", false) { viewModel.exportStudioSocial(1f) }
                                StudioChoiceChip("Exportar 4:5", false) { viewModel.exportStudioSocial(0.8f) }
                                StudioChoiceChip("Exportar 9:16", false) { viewModel.exportStudioSocial(9f / 16f) }
                            }
                        }
                    }

                    StudioTab.DETAIL -> {
                        val recipe = state.studioRecipe
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            StudioSlider("Nitidez", recipe.sharpness, 0f..0.7f) {
                                viewModel.updateStudioRecipe(recipe.copy(sharpness = it))
                            }
                            StudioSlider(
                                label = "FX Retrato",
                                value = recipe.portraitFx.toFloat(),
                                range = 0f..16f,
                                steps = 15,
                                valueLabel = { "${it.roundToInt()} FX" }
                            ) {
                                viewModel.updateStudioRecipe(recipe.copy(portraitFx = it.roundToInt()))
                            }
                            StudioSlider("Reduzir ruído (ISO)", recipe.noiseReduction, 0f..0.7f) {
                                viewModel.updateStudioRecipe(recipe.copy(noiseReduction = it))
                            }
                            StudioSlider("Claridade", recipe.clarity, -0.5f..0.5f) {
                                viewModel.updateStudioRecipe(recipe.copy(clarity = it))
                            }
                            StudioSlider("Dehaze (névoa)", recipe.dehaze, 0f..0.8f) {
                                viewModel.updateStudioRecipe(recipe.copy(dehaze = it))
                            }
                            StudioSlider("Vinheta", recipe.vignette, 0f..0.55f) {
                                viewModel.updateStudioRecipe(recipe.copy(vignette = it))
                            }
                            StudioSlider("Grão 35mm", recipe.grain, 0f..0.45f) {
                                viewModel.updateStudioRecipe(recipe.copy(grain = it))
                            }
                        }
                    }
                }
            }
            }

            // Bottom Save Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CameraColors.SurfaceDark)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = state.studioSavedFeedback ?: "Edições não são salvas automaticamente",
                    color = if (state.studioSavedFeedback != null) CameraColors.Emerald else CameraColors.TextSecondary,
                    fontSize = 10.sp,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                val savePress = remember { MutableInteractionSource() }
                Button(
                    onClick = viewModel::saveStudioPhoto,
                    enabled = !state.isStudioWorking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CameraColors.Emerald,
                        contentColor = Color(0xFF031F0E)
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    interactionSource = savePress,
                    modifier = Modifier
                        .height(36.dp)
                        .glow(CameraColors.Emerald, spread = 12.dp, alpha = 0.25f)
                        .pressScale(savePress)
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Salvar Cópia", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun HeaderIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun StudioCornerButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(31.dp)
            .clip(CircleShape)
            .background(if (active) CameraColors.Amber.copy(alpha = 0.30f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = when {
                !enabled -> Color.White.copy(alpha = 0.28f)
                active -> CameraColors.Amber
                else -> Color.White.copy(alpha = 0.92f)
            },
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun StudioToolChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .height(40.dp)
            .pressScale(press)
            .glow(CameraColors.Amber, spread = 4.dp, alpha = if (selected) 0.25f else 0f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) CameraColors.AmberSoft else CameraColors.SurfaceElevated)
            .border(0.7.dp, if (selected) CameraColors.Amber else CameraColors.GlassBorder, RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = press,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) CameraColors.Amber else CameraColors.TextSecondary, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = if (selected) CameraColors.Amber else CameraColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PresetsTabContent(
    state: CameraUiState,
    viewModel: CameraViewModel
) {
    val quickCommands = listOf(
        "Salvar céu", "Pele natural", "Tirar amarelão",
        "Mais cinema", "Comida viva", "Tirar névoa"
    )
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importPresetFromUri(uri)
    }
    var pendingExport by remember { mutableStateOf<SavedPreset?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val target = pendingExport
        pendingExport = null
        if (uri != null && target != null) viewModel.exportSavedPresetToUri(target.id, uri)
    }
    var pendingRawExport by remember { mutableStateOf<Pair<SavedPreset, PresetExportFormat>?>(null) }
    val rawExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val pending = pendingRawExport
        pendingRawExport = null
        if (uri != null && pending != null) {
            viewModel.exportSavedPresetToUri(pending.first.id, uri, pending.second)
        }
    }
    var showSaveDialog by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<SavedPreset?>(null) }
    var renameName by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<SavedPreset?>(null) }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Salvar preset atual") },
            text = {
                Column {
                    OutlinedTextField(
                        value = saveName,
                        onValueChange = { saveName = it.take(60) },
                        label = { Text("Nome do preset") },
                        singleLine = true
                    )
                    if (state.studioLutName != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "A LUT ativa “${state.studioLutName}” será anexada ao preset.",
                            color = CameraColors.Cyan,
                            fontSize = 10.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveCurrentRecipeToLibrary(saveName)
                    showSaveDialog = false
                }) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Cancelar") }
            }
        )
    }
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Renomear preset") },
            text = {
                OutlinedTextField(
                    value = renameName,
                    onValueChange = { renameName = it.take(60) },
                    label = { Text("Novo nome") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameSavedPreset(target.id, renameName)
                    renameTarget = null
                }) { Text("Renomear") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancelar") }
            }
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Excluir preset?") },
            text = { Text("“${target.name}” será removido da biblioteca.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSavedPreset(target.id)
                    deleteTarget = null
                }) { Text("Excluir") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancelar") }
            }
        )
    }

    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        // 5 AI-generated versions for this photo
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Auto IA · ${state.studioVariations.size.coerceAtLeast(5)} versões",
                color = CameraColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Text(
                text = "Toque para aplicar",
                color = CameraColors.TextSecondary,
                fontSize = 9.sp
            )
        }
        Spacer(Modifier.height(4.dp))
        if (state.studioVariations.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                state.studioVariations.forEach { variation ->
                    val selected = state.studioPreset == PhotoPreset.AUTO_AI &&
                        state.studioRecipe == variation.recipe
                    AutoVariationCard(
                        variation = variation,
                        thumb = state.studioVariationThumbs[variation.id]?.asImageBitmap(),
                        selected = selected,
                        onClick = { viewModel.applyStudioVariation(variation) }
                    )
                }
            }
        } else {
            Text(
                text = "Analisando a foto para gerar versões…",
                color = CameraColors.TextSecondary,
                fontSize = 10.sp,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        // Auto IA strength: 0% original -> 100% full recipe
        if (state.studioPreset == PhotoPreset.AUTO_AI &&
            (state.studioAutoBaseRecipe != null || state.studioEvaluation != null)
        ) {
            StudioSlider(
                label = "Intensidade IA",
                value = state.studioAutoIntensity,
                range = 0f..1f,
                valueLabel = { "${(it * 100f).roundToInt()}%" },
                onChange = { viewModel.setStudioAutoIntensity(it) }
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "LOOKS CINEMATOGRÁFICOS",
                color = CameraColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Text(
                text = "Receitas do Estúdio",
                color = CameraColors.TextSecondary,
                fontSize = 9.sp
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            StudioLookPreset.entries.forEach { look ->
                StudioLookCard(
                    look = look,
                    thumb = state.studioLookThumbs[look.id]?.asImageBitmap(),
                    selected = state.studioLookId == look.id,
                    onClick = { viewModel.applyStudioLook(look) }
                )
            }
        }
        if (state.studioLookId != null && state.studioLookBaseRecipe != null) {
            StudioSlider(
                label = "Intensidade do look",
                value = state.studioLookIntensity,
                range = 0f..1f,
                valueLabel = { "${(it * 100f).roundToInt()}%" },
                onChange = { viewModel.setStudioLookIntensity(it) }
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MEUS PRESETS",
                color = CameraColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PresetHeaderAction(
                    label = "Importar",
                    icon = Icons.Rounded.FileUpload,
                    onClick = { importLauncher.launch(arrayOf("*/*")) }
                )
                PresetHeaderAction(
                    label = "Salvar atual",
                    icon = Icons.Rounded.Save,
                    highlighted = true,
                    onClick = {
                        saveName = "Preset ${state.presetLibrary.size + 1}"
                        showSaveDialog = true
                    }
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        if (state.presetLibrary.isEmpty()) {
            Text(
                text = "Salve a receita atual ou importe .json, .cube ou .xmp para reutilizar aqui.",
                color = CameraColors.TextSecondary,
                fontSize = 9.5.sp,
                modifier = Modifier.padding(vertical = 6.dp)
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                state.presetLibrary.forEach { preset ->
                    SavedPresetCard(
                        preset = preset,
                        thumb = state.presetThumbs[preset.id]?.asImageBitmap(),
                        selected = state.studioSavedPresetId == preset.id,
                        onApply = { viewModel.applyStudioSavedPreset(preset) },
                        onRename = {
                            renameName = preset.name
                            renameTarget = preset
                        },
                        onExportJson = {
                            pendingExport = preset
                            exportLauncher.launch(presetFileName(preset.name, "json"))
                        },
                        onExportXmp = if (preset.type == PresetType.RECIPE) {
                            {
                                pendingRawExport = preset to PresetExportFormat.XMP
                                rawExportLauncher.launch(presetFileName(preset.name, "xmp"))
                            }
                        } else null,
                        onExportCube = if (!preset.filePath.isNullOrBlank()) {
                            {
                                pendingRawExport = preset to PresetExportFormat.CUBE
                                rawExportLauncher.launch(presetFileName(preset.name, "cube"))
                            }
                        } else null,
                        onDelete = { deleteTarget = preset }
                    )
                }
            }
        }
        if (state.studioLutName != null) {
            Spacer(Modifier.height(4.dp))
            StudioSlider(
                label = "Intensidade da LUT",
                value = state.studioLutIntensity,
                range = 0f..1f,
                valueLabel = { "${(it * 100f).roundToInt()}%" },
                onChange = { viewModel.setStudioLutIntensity(it) }
            )
        }

        Spacer(Modifier.height(10.dp))

        // Classic styles
        Text(
            text = "ESTILOS",
            color = CameraColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            PhotoPreset.entries.forEach { preset ->
                val selected = state.studioPreset == preset
                Column(
                    modifier = Modifier
                        .width(98.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (selected) CameraColors.Amber else CameraColors.SurfaceElevated)
                        .border(
                            0.7.dp,
                            if (selected) CameraColors.Amber else CameraColors.GlassBorder,
                            RoundedCornerShape(11.dp)
                        )
                        .clickable { viewModel.applyStudioPreset(preset) }
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = preset.label,
                        color = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = preset.subtitle,
                        color = if (selected) Color(0xFF2F2104) else CameraColors.TextSecondary,
                        fontSize = 8.sp,
                        maxLines = 2,
                        lineHeight = 10.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Quick commands
        Text(
            text = "COMANDOS RÁPIDOS",
            color = CameraColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickCommands.forEach { cmd ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(CameraColors.SurfaceElevated)
                        .border(0.6.dp, CameraColors.GlassBorder, RoundedCornerShape(8.dp))
                        .clickable { viewModel.applyStudioQuickCommand(cmd) }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = cmd,
                        color = CameraColors.TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

private fun presetFileName(name: String, extension: String): String {
    val safe = name.trim()
        .replace(Regex("[^A-Za-z0-9._-]+"), "_")
        .trim('_')
        .ifBlank { "preset" }
        .take(60)
    return "$safe.$extension"
}

@Composable
private fun PresetHeaderAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .pressScale(press)
            .glow(CameraColors.Amber, spread = 6.dp, alpha = if (highlighted) 0.22f else 0f)
            .clip(RoundedCornerShape(8.dp))
            .background(if (highlighted) CameraColors.Amber else CameraColors.SurfaceElevated)
            .border(
                0.6.dp,
                if (highlighted) CameraColors.Amber else CameraColors.GlassBorder,
                RoundedCornerShape(8.dp)
            )
            .clickable(
                interactionSource = press,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (highlighted) Color(0xFF1A1200) else CameraColors.Amber,
            modifier = Modifier.size(13.dp)
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = label,
            color = if (highlighted) Color(0xFF1A1200) else CameraColors.TextPrimary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun StudioLookCard(
    look: StudioLookPreset,
    thumb: ImageBitmap?,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(102.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) CameraColors.Amber else CameraColors.SurfaceElevated)
            .border(
                0.8.dp,
                if (selected) CameraColors.Amber else CameraColors.GlassBorder,
                RoundedCornerShape(11.dp)
            )
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb,
                    contentDescription = look.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = CameraColors.Amber,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = look.label,
            color = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = look.subtitle,
            color = if (selected) Color(0xFF2F2104) else CameraColors.TextSecondary,
            fontSize = 8.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SavedPresetCard(
    preset: SavedPreset,
    thumb: ImageBitmap?,
    selected: Boolean,
    onApply: () -> Unit,
    onRename: () -> Unit,
    onExportJson: () -> Unit,
    onExportXmp: (() -> Unit)?,
    onExportCube: (() -> Unit)?,
    onDelete: () -> Unit
) {
    var menuOpen by remember(preset.id) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .width(112.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) CameraColors.Amber else CameraColors.SurfaceElevated)
            .border(
                0.8.dp,
                if (selected) CameraColors.Amber else CameraColors.GlassBorder,
                RoundedCornerShape(11.dp)
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(70.dp)
                .clip(RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp))
                .background(Color.Black)
                .clickable(onClick = onApply)
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb,
                    contentDescription = preset.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = if (preset.type == PresetType.CUBE_LUT || preset.hasAttachedLut) Icons.Rounded.FilterBAndW else Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = CameraColors.Amber,
                    modifier = Modifier
                        .size(20.dp)
                        .align(Alignment.Center)
                )
            }
            Text(
                text = when {
                    preset.type == PresetType.CUBE_LUT -> "LUT"
                    preset.hasAttachedLut -> "RECEITA+LUT"
                    else -> "RECEITA"
                },
                color = Color.White,
                fontSize = 7.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 7.dp, top = 4.dp, bottom = 4.dp, end = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onApply)
            ) {
                Text(
                    text = preset.name,
                    color = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (preset.type == PresetType.CUBE_LUT || preset.hasAttachedLut) {
                        ".cube${preset.lutSize?.takeIf { it > 0 }?.let { " · $it" } ?: ""}"
                    } else {
                        "Receita"
                    },
                    color = if (selected) Color(0xFF2F2104) else CameraColors.TextSecondary,
                    fontSize = 8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "Opções do preset",
                        tint = if (selected) Color(0xFF2F2104) else CameraColors.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Renomear", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Exportar JSON", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        onClick = {
                            menuOpen = false
                            onExportJson()
                        }
                    )
                    onExportXmp?.let { export ->
                        DropdownMenuItem(
                            text = { Text("Exportar .xmp", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            onClick = {
                                menuOpen = false
                                export()
                            }
                        )
                    }
                    onExportCube?.let { export ->
                        DropdownMenuItem(
                            text = { Text("Exportar .cube", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            onClick = {
                                menuOpen = false
                                export()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Excluir", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoVariationCard(
    variation: StudioVariation,
    thumb: ImageBitmap?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .width(88.dp)
            .pressScale(press)
            .glow(CameraColors.Amber, spread = 5.dp, alpha = if (selected) 0.28f else 0f)
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) CameraColors.Amber else CameraColors.SurfaceElevated)
            .border(
                0.8.dp,
                if (selected) CameraColors.Amber else CameraColors.GlassBorder,
                RoundedCornerShape(11.dp)
            )
            .clickable(
                interactionSource = press,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb,
                    contentDescription = variation.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = CameraColors.Amber,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = variation.label,
            color = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = variation.subtitle,
            color = if (selected) Color(0xFF2F2104) else CameraColors.TextSecondary,
            fontSize = 8.sp,
            maxLines = 2,
            lineHeight = 10.sp,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StudioChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    val background by animateColorAsState(
        targetValue = if (selected) CameraColors.Amber else CameraColors.SurfaceElevated,
        label = "studioChipBackground"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) CameraColors.Amber else CameraColors.GlassBorder,
        label = "studioChipBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
        label = "studioChipText"
    )
    Box(
        modifier = Modifier
            .pressScale(press)
            .glow(CameraColors.Amber, spread = 4.dp, alpha = if (selected) 0.25f else 0f)
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .border(0.6.dp, borderColor, RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = press,
                indication = LocalIndication.current
            ) { onClick() }
            .height(36.dp)
            .padding(horizontal = 10.dp)
    ) { Box(contentAlignment = Alignment.Center) {
        Text(
            text = label,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    } }
}

@Composable
private fun StudioInfoPanel(state: CameraUiState, onClose: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp)).background(CameraColors.SurfaceDark)
            .border(0.7.dp, CameraColors.GlassBorder, RoundedCornerShape(10.dp)).padding(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Histograma RGB e EXIF", color = CameraColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Fechar", color = CameraColors.TextSecondary, fontSize = 10.sp, modifier = Modifier.clickable(onClick = onClose).padding(4.dp))
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val hist = state.studioHistogram
            Canvas(Modifier.width(118.dp).height(46.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black)) {
                if (hist != null) {
                    val maxV = maxOf(hist.r.maxOrNull() ?: 1, hist.g.maxOrNull() ?: 1, hist.b.maxOrNull() ?: 1).coerceAtLeast(1)
                    fun drawChannel(arr: IntArray, color: Color) {
                        val path = Path()
                        arr.forEachIndexed { i, v ->
                            val x = size.width * i / 31f
                            val y = size.height * (1f - v.toFloat() / maxV)
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, color = color, style = Stroke(1.6f))
                    }
                    drawChannel(hist.r, Color(0xFFFF5252)); drawChannel(hist.g, Color(0xFF4CAF50)); drawChannel(hist.b, Color(0xFF448AFF))
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                val exif = buildList {
                    if (state.studioResolution.isNotBlank()) add("Resolução" to state.studioResolution)
                    if (state.studioExif.isEmpty()) add("EXIF" to "Importe ou capture uma foto")
                    else addAll(state.studioExif)
                }
                exif.take(5).forEach { (k, v) ->
                    Text("$k: $v", color = CameraColors.TextSecondary, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun StudioActionChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .pressScale(press)
            .clip(RoundedCornerShape(50))
            .background(CameraColors.SurfaceElevated)
            .clickable(
                interactionSource = press,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (enabled) CameraColors.Amber else CameraColors.TextMuted, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(3.dp))
        Text(label, color = if (enabled) CameraColors.TextPrimary else CameraColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun StudioSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    valueLabel: ((Float) -> String)? = null,
    onChange: (Float) -> Unit
) {
    val denom = if (value < 0f && range.start < 0f) abs(range.start) else range.endInclusive.coerceAtLeast(0.01f)
    val pct = ((value / denom) * 100f).roundToInt().coerceIn(-100, 100)
    val haptics = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .pointerInput(value, range) {
                var lastDown = 0L
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitPointerEvent(PointerEventPass.Initial)
                            .changes.firstOrNull { it.changedToDown() } ?: continue
                        val now = down.uptimeMillis
                        if (now - lastDown in 1L..320L) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val reset = if (range.start <= 0f && range.endInclusive >= 0f) 0f else range.start
                            onChange(reset)
                            lastDown = 0L
                        } else {
                            lastDown = now
                        }
                    }
                }
            }
    ) {
        Text(
            text = label,
            color = CameraColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(92.dp)
        )
        Slider(
            value = value,
            onValueChange = { raw ->
                val snapZero = range.start < 0f && range.endInclusive > 0f && abs(raw) < 0.012f
                val next = if (snapZero) 0f else raw
                if (next == 0f && value != 0f) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onChange(next)
            },
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = CameraColors.Amber,
                activeTrackColor = CameraColors.Amber,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = valueLabel?.invoke(value) ?: String.format("%+d", pct),
            color = CameraColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(40.dp)
        )
    }
}
