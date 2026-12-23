package br.com.camera.app.ui.screens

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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.ui.CameraUiState
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.theme.CameraColors
import kotlin.math.roundToInt

private enum class StudioTab(val label: String) {
    PRESETS("Estilos"),
    LIGHT("Luz"),
    COLOR("Cor"),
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

    var splitFraction by remember { mutableFloatStateOf(0.55f) }
    var compareEnabled by remember { mutableStateOf(true) }
    var activeTab by remember { mutableStateOf(StudioTab.PRESETS) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraColors.Obsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = viewModel::openCameraScreen) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Voltar", tint = CameraColors.TextPrimary)
                }
                Text(
                    text = "Estúdio",
                    color = CameraColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        galleryPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Abrir foto", tint = CameraColors.TextSecondary)
                }
                IconButton(onClick = { compareEnabled = !compareEnabled }) {
                    Icon(
                        Icons.Rounded.CompareArrows,
                        contentDescription = "Antes e depois",
                        tint = if (compareEnabled) CameraColors.Amber else CameraColors.TextSecondary
                    )
                }
                IconButton(onClick = viewModel::resetStudioRecipe) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Resetar", tint = CameraColors.TextSecondary)
                }
                IconButton(onClick = viewModel::shareStudioPhoto) {
                    Icon(Icons.Rounded.Share, contentDescription = "Compartilhar", tint = CameraColors.TextPrimary)
                }
            }
        }

        // Photo Before/After Interactive Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(18.dp))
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
                            if (compareEnabled) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    splitFraction = (change.position.x / size.width.toFloat()).coerceIn(0.05f, 0.95f)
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
                        modifier = Modifier.fillMaxSize()
                    )

                    // Original clipped to left side when split enabled
                    if (compareEnabled) {
                        Image(
                            bitmap = orig.asImageBitmap(),
                            contentDescription = "Antes",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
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
                                Icons.Rounded.CompareArrows,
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

        // Evaluation Mentor Card + 1-Tap Auto Melhorar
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
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CameraColors.SurfaceDark)
                    .border(0.6.dp, CameraColors.GlassBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(scoreColor.copy(alpha = 0.16f))
                                .border(1.5.dp, scoreColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${evaluation.score}",
                                color = scoreColor,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = evaluation.verdict,
                                color = CameraColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = evaluation.improvements.firstOrNull() ?: evaluation.strengths.firstOrNull().orEmpty(),
                                color = CameraColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 2
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    Button(
                        onClick = viewModel::applyStudioAutoEnhance,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CameraColors.Amber,
                            contentColor = Color(0xFF1A1200)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Melhorar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (evaluation.strengths.isNotEmpty() || evaluation.improvements.size > 1) {
                    Spacer(Modifier.height(6.dp))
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

        // Editing Controls Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioTab.entries.forEach { tab ->
                val selected = activeTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) CameraColors.SurfaceElevated else Color.Transparent)
                        .border(
                            0.7.dp,
                            if (selected) CameraColors.Amber else Color.Transparent,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { activeTab = tab }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) CameraColors.Amber else CameraColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        val recipe = state.studioRecipe
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(144.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            when (activeTab) {
                StudioTab.PRESETS -> {
                    Column(verticalArrangement = Arrangement.Center, modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PhotoPreset.entries.forEach { preset ->
                                val selected = state.studioPreset == preset
                                Column(
                                    modifier = Modifier
                                        .width(104.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) CameraColors.Amber else CameraColors.SurfaceElevated)
                                        .border(0.7.dp, if (selected) CameraColors.Amber else CameraColors.GlassBorder, RoundedCornerShape(12.dp))
                                        .clickable { viewModel.applyStudioPreset(preset) }
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = preset.label,
                                        color = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = preset.subtitle,
                                        color = if (selected) Color(0xFF2F2104) else CameraColors.TextSecondary,
                                        fontSize = 9.sp,
                                        maxLines = 2,
                                        lineHeight = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }

                StudioTab.LIGHT -> {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        StudioSlider("Exposição", recipe.exposureEv, -1f..1f) {
                            viewModel.updateStudioRecipe(recipe.copy(exposureEv = it))
                        }
                        StudioSlider("Contraste", recipe.contrast, -0.45f..0.45f) {
                            viewModel.updateStudioRecipe(recipe.copy(contrast = it))
                        }
                        StudioSlider("Realces (Céu)", recipe.highlights, -0.5f..0.5f) {
                            viewModel.updateStudioRecipe(recipe.copy(highlights = it))
                        }
                        StudioSlider("Sombras", recipe.shadows, -0.5f..0.5f) {
                            viewModel.updateStudioRecipe(recipe.copy(shadows = it))
                        }
                    }
                }

                StudioTab.COLOR -> {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
                    }
                }

                StudioTab.DETAIL -> {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        StudioSlider("Nitidez", recipe.sharpness, 0f..0.7f) {
                            viewModel.updateStudioRecipe(recipe.copy(sharpness = it))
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

        // Bottom Save Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CameraColors.SurfaceDark)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = state.studioSavedFeedback ?: "Arraste a linha na foto para comparar",
                color = if (state.studioSavedFeedback != null) CameraColors.Emerald else CameraColors.TextSecondary,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = viewModel::saveStudioPhoto,
                enabled = !state.isStudioWorking,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CameraColors.Emerald,
                    contentColor = Color(0xFF031F0E)
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Salvar Cópia", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StudioSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    val denom = if (value < 0f && range.start < 0f) kotlin.math.abs(range.start) else range.endInclusive.coerceAtLeast(0.01f)
    val pct = ((value / denom) * 100f).roundToInt().coerceIn(-100, 100)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
    ) {
        Text(
            text = label,
            color = CameraColors.TextSecondary,
            fontSize = 11.sp,
            modifier = Modifier.width(86.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = CameraColors.Amber,
                activeTrackColor = CameraColors.Amber,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = String.format("%+d", pct),
            color = CameraColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(36.dp)
        )
    }
}
