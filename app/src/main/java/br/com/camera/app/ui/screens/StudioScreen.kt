package br.com.camera.app.ui.screens

import br.com.camera.app.ui.*

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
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
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import br.com.camera.app.model.StudioVariation
import br.com.camera.app.ui.CameraUiState
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.theme.CameraColors
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class StudioTab(val label: String) {
    PRESETS("Estilos"),
    LIGHT("Luz"),
    COLOR("Cor"),
    HSL("HSL"),
    DETAIL("Detalhe")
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
    val haptics = LocalHapticFeedback.current

    BackHandler(enabled = fullscreenPreview) { fullscreenPreview = false }

    LaunchedEffect(Unit) { viewModel.refreshFavoriteRecipes() }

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

        // Scrollable tool strip keeps every action reachable on narrow screens.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioToolChip("Foto", Icons.Rounded.PhotoLibrary) {
                galleryPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
            StudioToolChip("Endireitar", Icons.Rounded.Straighten) { viewModel.autoLevelStudioPhoto() }
            StudioToolChip("Girar", Icons.Rounded.Rotate90DegreesCcw) { viewModel.rotateStudioOriginalClockwise() }
            StudioToolChip("Colagem", Icons.Rounded.Collections) { viewModel.shareStudioCollage() }
            StudioToolChip("Antes/depois", Icons.AutoMirrored.Rounded.CompareArrows, selected = compareEnabled) {
                compareEnabled = !compareEnabled
            }
            StudioToolChip("Info", Icons.Rounded.Info, selected = showInfo) { showInfo = !showInfo }
            StudioToolChip("Resetar", Icons.Rounded.Refresh) { viewModel.resetStudioRecipe() }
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
                        .pointerInput(compareEnabled) {
                            detectTransformGestures { centroid, pan, zoomChange, _ ->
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

                    // Edited (full layer underneath)
                    Image(
                        bitmap = edited.asImageBitmap(),
                        contentDescription = "Depois",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = previewZoom; scaleY = previewZoom
                            translationX = previewPan.x; translationY = previewPan.y
                        }
                    )

                    // Original clipped to left side when split enabled
                    if (compareEnabled) {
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
                val scoreColor = when {
                    evaluation.score >= 88 -> CameraColors.Emerald
                    evaluation.score >= 72 -> CameraColors.Amber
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
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(scoreColor.copy(alpha = 0.16f))
                                .border(1.3.dp, scoreColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${evaluation.score}",
                                color = scoreColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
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
                        Button(
                            onClick = viewModel::applyStudioAutoEnhance,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (autoAiActive) CameraColors.Emerald else CameraColors.Amber,
                                contentColor = if (autoAiActive) Color(0xFF031F0E) else Color(0xFF1A1200)
                            ),
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(30.dp)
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

            if (showInfo) {
                StudioInfoPanel(state = state, onClose = { showInfo = false })
            }

            // Histórico e área de transferência de receitas
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioActionChip("Desfazer", Icons.AutoMirrored.Rounded.Undo, enabled = state.studioCanUndo, onClick = viewModel::undoStudioRecipe)
                StudioActionChip("Refazer", Icons.AutoMirrored.Rounded.Redo, enabled = state.studioCanRedo, onClick = viewModel::redoStudioRecipe)
                StudioActionChip("Copiar", Icons.Rounded.ContentCopy, enabled = true, onClick = viewModel::copyStudioRecipe)
                StudioActionChip("Colar", Icons.Rounded.ContentPaste, enabled = state.studioClipboardAvailable, onClick = viewModel::pasteStudioRecipe)
                StudioActionChip("LUT", Icons.Rounded.FilterBAndW, enabled = true, onClick = { lutPicker.launch(arrayOf("*/*")) })
                Spacer(Modifier.weight(1f))
                state.studioLutName?.let { name ->
                    Text("$name ✕", color = CameraColors.Cyan, fontSize = 9.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { viewModel.clearStudioLut() }.padding(2.dp))
                }
                if (previewZoom > 1.01f) {
                    Text("${"%.1f".format(previewZoom)}×", color = CameraColors.Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { previewZoom = 1f; previewPan = Offset.Zero }.padding(4.dp))
                }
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
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) CameraColors.SurfaceElevated else Color.Transparent)
                            .border(
                                0.7.dp,
                                if (selected) CameraColors.Amber else Color.Transparent,
                                RoundedCornerShape(9.dp)
                            )
                            .clickable { activeTab = tab }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            color = if (selected) CameraColors.Amber else CameraColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            // Controls Area (scrollable per tab)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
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
                            Text("Geometria e Exportação", color = CameraColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                            StudioSlider("Perspectiva (keystone)", state.studioKeystone, -0.4f..0.4f) {
                                viewModel.setStudioKeystone(it)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                StudioChoiceChip("Original", state.studioCropRatio == null) { viewModel.setStudioCropRatio(null) }
                                StudioChoiceChip("1:1", state.studioCropRatio == 1f) { viewModel.setStudioCropRatio(1f) }
                                StudioChoiceChip("4:5", state.studioCropRatio == 0.8f) { viewModel.setStudioCropRatio(0.8f) }
                                StudioChoiceChip("16:9", state.studioCropRatio == 16f / 9f) { viewModel.setStudioCropRatio(16f / 9f) }
                                StudioChoiceChip("9:16", state.studioCropRatio == 9f / 16f) { viewModel.setStudioCropRatio(9f / 16f) }
                                StudioChoiceChip("Espelhar", state.studioMirror) { viewModel.toggleStudioMirror() }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 5.dp).horizontalScroll(rememberScrollState())) {
                                StudioChoiceChip("Exportar 1:1", false) { viewModel.exportStudioSocial(1f) }
                                StudioChoiceChip("Exportar 4:5", false) { viewModel.exportStudioSocial(0.8f) }
                                StudioChoiceChip("Exportar 9:16", false) { viewModel.exportStudioSocial(9f / 16f) }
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
                    text = state.studioSavedFeedback ?: "Salvo automaticamente em Pictures/camera",
                    color = if (state.studioSavedFeedback != null) CameraColors.Emerald else CameraColors.TextSecondary,
                    fontSize = 10.sp,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = viewModel::saveStudioPhoto,
                    enabled = !state.isStudioWorking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CameraColors.Emerald,
                        contentColor = Color(0xFF031F0E)
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp)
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
private fun StudioToolChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) CameraColors.AmberSoft else CameraColors.SurfaceElevated)
            .border(0.7.dp, if (selected) CameraColors.Amber else CameraColors.GlassBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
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
    val favorites = viewModel.favoriteRecipes.collectAsState().value
    val quickCommands = listOf(
        "Salvar céu", "Pele mais natural", "Mais cara de cinema",
        "Comida apetitosa", "Corrigir foto amarelada", "Céu mais azul", "Verde mais vivo"
    )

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

        Spacer(Modifier.height(8.dp))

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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "COMANDOS RÁPIDOS",
                color = CameraColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .clickable { viewModel.saveCurrentRecipeAsFavorite() }
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Icon(
                    Icons.Rounded.StarBorder,
                    contentDescription = "Salvar receita",
                    tint = CameraColors.Cyan,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "Salvar como receita",
                    color = CameraColors.Cyan,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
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

        // Saved favorite recipes
        if (favorites.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "FAVORITAS",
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
                favorites.forEach { (name, recipe) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(CameraColors.AmberSoft)
                            .border(0.7.dp, CameraColors.Amber, RoundedCornerShape(8.dp))
                            .clickable { viewModel.applyFavoriteRecipe(name, recipe) }
                            .padding(start = 9.dp, end = 2.dp, top = 3.dp, bottom = 3.dp)
                    ) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = CameraColors.Amber, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(name, color = CameraColors.Amber, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        IconButton(
                            onClick = { viewModel.deleteFavoriteRecipe(name) },
                            modifier = Modifier.size(20.dp)
                        ) {
                            Text("✕", color = CameraColors.TextSecondary, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AutoVariationCard(
    variation: StudioVariation,
    thumb: ImageBitmap?,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(88.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) CameraColors.Amber else CameraColors.SurfaceElevated)
            .border(
                0.8.dp,
                if (selected) CameraColors.Amber else CameraColors.GlassBorder,
                RoundedCornerShape(11.dp)
            )
            .clickable { onClick() }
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
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) CameraColors.Amber else CameraColors.SurfaceElevated)
            .border(0.6.dp, if (selected) CameraColors.Amber else CameraColors.GlassBorder, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .height(36.dp)
            .padding(horizontal = 10.dp)
    ) { Box(contentAlignment = Alignment.Center) {
        Text(
            text = label,
            color = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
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
                val exif = state.studioExif.ifEmpty { listOf("EXIF" to "Importe ou capture uma foto") }
                exif.take(4).forEach { (k, v) ->
                    Text("$k: $v", color = CameraColors.TextSecondary, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun StudioActionChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(CameraColors.SurfaceElevated)
            .clickable(enabled = enabled, onClick = onClick)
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
