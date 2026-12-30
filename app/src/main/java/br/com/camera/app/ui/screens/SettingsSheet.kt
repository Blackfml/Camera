package br.com.camera.app.ui.screens

import br.com.camera.app.ui.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.camera.app.BuildConfig
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.CameraSettings
import br.com.camera.app.model.CaptureAspectRatio
import br.com.camera.app.model.DeviceDiagnostics
import br.com.camera.app.model.GridOverlayType
import br.com.camera.app.ui.theme.CameraColors
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.components.glow
import br.com.camera.app.ui.components.pressScale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: CameraSettings,
    diagnostics: DeviceDiagnostics,
    onUpdate: (CameraSettings, Boolean) -> Unit,
    onDismiss: () -> Unit,
    viewModel: CameraViewModel? = null,
    onCheckUpdate: (() -> Unit)? = null,
    updateChecking: Boolean = false
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val camState = viewModel?.state?.collectAsState()?.value
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val exportFav = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && viewModel != null) scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val json = viewModel.exportFavoritesBackup()
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: error("Não foi possível abrir o arquivo")
                    out.use { it.write(json.toByteArray()) }
                }
            }
            result.onSuccess { viewModel.showToast("Backup exportado") }
                .onFailure { viewModel.showToast("Falha ao exportar backup: ${it.message ?: "arquivo inválido"}".take(180)) }
        }
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onUpdate(settings.copy(saveLocationExif = granted), false)
        if (!granted) android.widget.Toast.makeText(context, "Permissão de localização negada", android.widget.Toast.LENGTH_SHORT).show()
    }
    val importFav = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && viewModel != null) scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Não foi possível abrir o arquivo")
                    viewModel.importFavoritesBackup(text)
                }
            }
            result.onSuccess { count ->
                viewModel.showToast(if (count > 0) "Backup importado: $count preset(s)" else "Nenhum preset novo importado")
            }.onFailure {
                viewModel.showToast("Falha ao importar backup: ${it.message ?: "arquivo inválido"}".take(180))
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CameraColors.SurfaceDark,
        contentColor = CameraColors.TextPrimary
    ) {
        val appear = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visibleState = appear,
            enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.97f),
            exit = fadeOut(tween(120))
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Configurações da câmera",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = CameraColors.TextPrimary
            )
            Spacer(Modifier.height(14.dp))

            var section by remember { mutableStateOf(0) }
            val sections = listOf("Câmera", "Vídeo", "Captura", "Sistema")
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sections.forEachIndexed { idx, label ->
                    val sel = section == idx
                    val press = remember(idx) { MutableInteractionSource() }
                    val background by animateColorAsState(
                        targetValue = if (sel) CameraColors.Amber else CameraColors.SurfaceElevated,
                        label = "settingsSectionBackground"
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (sel) Color(0xFF140D00) else CameraColors.TextSecondary,
                        label = "settingsSectionText"
                    )
                    Box(
                        modifier = Modifier
                            .pressScale(press)
                            .glow(CameraColors.Amber, spread = 4.dp, alpha = if (sel) 0.25f else 0f)
                            .clip(RoundedCornerShape(50))
                            .background(background)
                            .clickable(
                                interactionSource = press,
                                indication = LocalIndication.current
                            ) { section = idx }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(label, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            if (section == 0) {
            // Aspect ratio selector
            Text("Proporção (use 4:3 para qualidade máxima)", color = CameraColors.TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CaptureAspectRatio.entries.forEach { ar ->
                    val selected = settings.aspectRatio == ar
                    val press = remember(ar) { MutableInteractionSource() }
                    val background by animateColorAsState(
                        targetValue = if (selected) CameraColors.Amber else CameraColors.SurfaceElevated,
                        label = "aspectBackground"
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
                        label = "aspectText"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .pressScale(press)
                            .glow(CameraColors.Amber, spread = 4.dp, alpha = if (selected) 0.25f else 0f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(background)
                            .clickable(
                                interactionSource = press,
                                indication = LocalIndication.current
                            ) { onUpdate(settings.copy(aspectRatio = ar), true) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (ar == CaptureAspectRatio.RATIO_4_3) "4:3 ★" else ar.label,
                            color = textColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // JPEG quality selector
            Text("Qualidade JPEG", color = CameraColors.TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(92, 98, 100).forEach { q ->
                    val selected = settings.jpegQuality == q
                    val press = remember(q) { MutableInteractionSource() }
                    val background by animateColorAsState(
                        targetValue = if (selected) CameraColors.Amber else CameraColors.SurfaceElevated,
                        label = "jpegBackground"
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
                        label = "jpegText"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .pressScale(press)
                            .glow(CameraColors.Amber, spread = 4.dp, alpha = if (selected) 0.25f else 0f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(background)
                            .clickable(
                                interactionSource = press,
                                indication = LocalIndication.current
                            ) { onUpdate(settings.copy(jpegQuality = q), true) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$q%",
                            color = textColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Color profile selector
            Text("Perfil de cor", color = CameraColors.TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                br.com.camera.app.processing.ColorProfile.entries.forEach { prof ->
                    val selected = settings.colorProfile == prof
                    val press = remember(prof) { MutableInteractionSource() }
                    val background by animateColorAsState(
                        targetValue = if (selected) CameraColors.Amber else CameraColors.SurfaceElevated,
                        label = "profileBackground"
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
                        label = "profileText"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .pressScale(press)
                            .glow(CameraColors.Amber, spread = 4.dp, alpha = if (selected) 0.25f else 0f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(background)
                            .clickable(
                                interactionSource = press,
                                indication = LocalIndication.current
                            ) { onUpdate(settings.copy(colorProfile = prof), false) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(prof.label, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Grid selector
            Text("Guia de Enquadramento", color = CameraColors.TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GridOverlayType.entries.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { grid ->
                            val selected = settings.gridOverlay == grid
                            val press = remember(grid) { MutableInteractionSource() }
                            val background by animateColorAsState(
                                targetValue = if (selected) CameraColors.AmberSoft else CameraColors.SurfaceElevated,
                                label = "gridBackground"
                            )
                            val borderColor by animateColorAsState(
                                targetValue = if (selected) CameraColors.Amber else CameraColors.GlassBorder,
                                label = "gridBorder"
                            )
                            val textColor by animateColorAsState(
                                targetValue = if (selected) CameraColors.Amber else CameraColors.TextPrimary,
                                label = "gridText"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .pressScale(press)
                                    .glow(CameraColors.Amber, spread = 3.dp, alpha = if (selected) 0.22f else 0f)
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
                                    ) { onUpdate(settings.copy(gridOverlay = grid), false) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = grid.label,
                                    color = textColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = CameraColors.GlassBorder)
            Spacer(Modifier.height(8.dp))

            SettingToggle(
                title = "Assistente de Dicas ao Vivo",
                subtitle = "Mostra orientações de luz, horizonte e pose no visor",
                checked = settings.coachingEnabled
            ) { onUpdate(settings.copy(coachingEnabled = it), false) }

            SettingToggle(
                title = "Exposição Automática Inteligente",
                subtitle = "Evita céu estourado e melhora contra-luz automaticamente",
                checked = settings.smartAutoEv
            ) { onUpdate(settings.copy(smartAutoEv = it), false) }

            SettingToggle(
                title = "Motor Inteligente G99 (pós-foto)",
                subtitle = "Aplica curva tonal, vibrância natural e nitidez na captura",
                checked = settings.smartPostProcess
            ) { onUpdate(settings.copy(smartPostProcess = it), false) }

            SettingToggle(
                title = "Salvar Original + Otimizada",
                subtitle = "Guarda também a foto sem nenhum processamento",
                checked = settings.saveOriginalToo
            ) { onUpdate(settings.copy(saveOriginalToo = it), false) }

            SettingToggle(
                title = "Abrir Estúdio após fotografar",
                subtitle = "Mostra nota da foto e Antes/Depois logo após o clique",
                checked = settings.autoOpenStudio
            ) { onUpdate(settings.copy(autoOpenStudio = it), false) }

            SettingToggle(
                title = "Nível Eletrônico (Horizonte)",
                subtitle = "Fica verde quando o celular está reto",
                checked = settings.showLevel
            ) { onUpdate(settings.copy(showLevel = it), false) }

            SettingToggle(
                title = "Espelhar câmera frontal",
                subtitle = "Salva a selfie espelhada (como no espelho), padrão das redes sociais",
                checked = settings.mirrorFront
            ) { onUpdate(settings.copy(mirrorFront = it), false) }

            SettingToggle(
                title = "Assinatura Leica/Xiaomi",
                subtitle = "Rodapé discreto na foto com lente, f/1.65, ISO e velocidade",
                checked = settings.signatureStamp
            ) { onUpdate(settings.copy(signatureStamp = it), false) }

            SettingToggle(
                title = "Dicas por voz (PT-BR)",
                subtitle = "Fala baixinho enquanto você se posiciona (selfie, tripé, poses)",
                checked = settings.voiceCoaching
            ) { onUpdate(settings.copy(voiceCoaching = it), false) }

            SettingToggle(
                title = "Endireitar horizonte na captura",
                subtitle = "Auto-Level: se você clicar inclinado, o app endireita na hora",
                checked = settings.autoLevelCapture
            ) { onUpdate(settings.copy(autoLevelCapture = it), false) }

            SettingToggle(
                title = "Disparo Automático Inteligente",
                subtitle = "Quando rosto enquadrado, mão firme e nível verde por 1s, dispara sozinho",
                checked = settings.smartAutoCapture
            ) { onUpdate(settings.copy(smartAutoCapture = it), false) }

            SettingToggle(
                title = "Rastreamento de rostos",
                subtitle = "Mostra círculos suaves nos rostos detectados ao vivo",
                checked = settings.faceTrackingEnabled
            ) { onUpdate(settings.copy(faceTrackingEnabled = it), false) }

            SettingToggle(
                title = "Auto-foco no rosto",
                subtitle = "AF/AE acompanha o rosto principal (respeita foco manual/travado)",
                checked = settings.faceAutoFocus
            ) { onUpdate(settings.copy(faceAutoFocus = it), false) }

            SettingToggle(
                title = "Histograma ao Vivo",
                subtitle = "Gráfico de exposição no canto do visor",
                checked = settings.showHistogram
            ) { onUpdate(settings.copy(showHistogram = it), camState?.mode == CameraMode.VIDEO) }

            SettingToggle(
                title = "Vibração Tátil",
                subtitle = "Feedback suave ao trocar modos e clicar",
                checked = settings.hapticFeedback
            ) { onUpdate(settings.copy(hapticFeedback = it), false) }

            }

            if (section == 1) {
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = CameraColors.GlassBorder)
            Spacer(Modifier.height(10.dp))

            Text(
                text = "Vídeo",
                color = CameraColors.Amber,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            if (camState != null) {
                Spacer(Modifier.height(8.dp))
                Text("Taxa de quadros", color = CameraColors.TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    val fpsList = camState.supportedVideoFps.ifEmpty { listOf(30) }
                    fpsList.forEach { fps ->
                        val selected = camState.videoFps == fps
                        val press = remember(fps) { MutableInteractionSource() }
                        val background by animateColorAsState(
                            targetValue = if (selected) CameraColors.AmberSoft else CameraColors.SurfaceElevated,
                            label = "fpsBackground"
                        )
                        val borderColor by animateColorAsState(
                            targetValue = if (selected) CameraColors.Amber else CameraColors.GlassBorder,
                            label = "fpsBorder"
                        )
                        val textColor by animateColorAsState(
                            targetValue = if (selected) CameraColors.Amber else CameraColors.TextPrimary,
                            label = "fpsText"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .pressScale(press)
                                .glow(CameraColors.Amber, spread = 4.dp, alpha = if (selected) 0.25f else 0f)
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
                                ) { viewModel.setVideoFps(fps) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${fps} fps",
                                color = textColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            SettingToggle(
                title = "Sem áudio (Mudo)",
                subtitle = "Grava vídeos silenciosos; microfone continua desligado",
                checked = settings.videoMuted
            ) { onUpdate(settings.copy(videoMuted = it), false) }

            if (diagnostics.supportsHevc) {
                SettingToggle(
                    title = "Codec H.265 (HEVC)",
                    subtitle = "Arquivos menores com boa qualidade quando o encoder suporta",
                    checked = settings.videoHevc
                ) { onUpdate(settings.copy(videoHevc = it), true) }
            } else {
                Text(
                    text = "H.265/HEVC indisponível neste aparelho — usando H.264.",
                    color = CameraColors.TextSecondary,
                    fontSize = 11.sp
                )
            }

            }

            if (section == 2) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = CameraColors.GlassBorder)
            Spacer(Modifier.height(10.dp))
            Text("Captura e usabilidade", color = CameraColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            SettingToggle("HDR+ multi-frame (3 fotos)", "Opcional: só cenas estáticas; aumenta o tempo de captura", settings.hdrPlusEnabled) { onUpdate(settings.copy(hdrPlusEnabled = it), true) }
            SettingToggle("Modo Noite multi-frame", "Fusão de 3 fotos no modo NOITE para cenas escuras", settings.nightMultiFrameEnabled) { onUpdate(settings.copy(nightMultiFrameEnabled = it), true) }
            SettingToggle("Preview AGSL", "Realce em GPU no visor (Android 13+)", settings.agslPreview) { onUpdate(settings.copy(agslPreview = it), false) }
            if (diagnostics.supportsRawDng) {
                SettingToggle("RAW / DNG", "Salva também o negativo RAW quando disponível", settings.rawDngEnabled) { onUpdate(settings.copy(rawDngEnabled = it), true) }
            }
            SettingToggle("Zebra de superexposição", "Listras nas áreas estouradas", settings.showZebraStripes) { onUpdate(settings.copy(showZebraStripes = it), camState?.mode == CameraMode.VIDEO) }
            SettingToggle("Foco peaking", "Destaca bordas em foco no visor", settings.showFocusPeaking) { onUpdate(settings.copy(showFocusPeaking = it), camState?.mode == CameraMode.VIDEO) }
            SettingToggle("Modo uma mão", "Aproxima os controles principais do polegar", settings.oneHandMode) { onUpdate(settings.copy(oneHandMode = it), false) }
            SettingToggle("Captura mãos livres", "Dispara por palmas", settings.handFreeCapture) { onUpdate(settings.copy(handFreeCapture = it), false) }
            SettingToggle("Comandos de voz", "Diga \"foto\", \"trocar câmera\" ou \"vídeo\" (usa microfone)", settings.voiceCommands) { onUpdate(settings.copy(voiceCommands = it), false) }
            SettingToggle("Localização no EXIF (GPS)", "Marca onde a foto foi tirada", settings.saveLocationExif) { enabled ->
                if (enabled && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    locationPermission.launch(android.Manifest.permission.ACCESS_FINE_LOCATION)
                } else {
                    onUpdate(settings.copy(saveLocationExif = enabled), false)
                }
            }

            }

            if (section == 3) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = CameraColors.GlassBorder)
            Spacer(Modifier.height(10.dp))
            Text("Atualizações", color = CameraColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Versão instalada: v${BuildConfig.VERSION_NAME} (código ${BuildConfig.VERSION_CODE})",
                color = CameraColors.TextSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            val updatePress = remember { MutableInteractionSource() }
            Button(
                onClick = {
                    onDismiss()
                    onCheckUpdate?.invoke()
                },
                enabled = !updateChecking && onCheckUpdate != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CameraColors.Amber,
                    contentColor = Color(0xFF140D00),
                    disabledContainerColor = CameraColors.SurfaceElevated,
                    disabledContentColor = CameraColors.TextSecondary
                ),
                shape = RoundedCornerShape(10.dp),
                interactionSource = updatePress,
                modifier = Modifier
                    .fillMaxWidth()
                    .glow(CameraColors.Amber, spread = 10.dp, alpha = 0.22f)
                    .pressScale(updatePress)
            ) {
                if (updateChecking) {
                    CircularProgressIndicator(
                        color = Color(0xFF140D00),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = if (updateChecking) "Procurando atualização…" else "Procurar atualização",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = CameraColors.GlassBorder)
            Spacer(Modifier.height(10.dp))
            Text("Backup de presets (receitas e LUTs)", color = CameraColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                val exportPress = remember { MutableInteractionSource() }
                Button(
                    onClick = { exportFav.launch("camera_presets_backup.json") },
                    colors = ButtonDefaults.buttonColors(containerColor = CameraColors.SurfaceElevated),
                    shape = RoundedCornerShape(10.dp),
                    interactionSource = exportPress,
                    modifier = Modifier
                        .weight(1f)
                        .glow(CameraColors.Amber, spread = 8.dp, alpha = 0.18f)
                        .pressScale(exportPress)
                ) {
                    Text("Exportar JSON", color = CameraColors.TextPrimary, fontSize = 12.sp)
                }
                val importPress = remember { MutableInteractionSource() }
                Button(
                    onClick = { importFav.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = CameraColors.Amber),
                    shape = RoundedCornerShape(10.dp),
                    interactionSource = importPress,
                    modifier = Modifier
                        .weight(1f)
                        .glow(CameraColors.Amber, spread = 10.dp, alpha = 0.25f)
                        .pressScale(importPress)
                ) {
                    Text("Importar JSON", color = Color(0xFF1A1200), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = CameraColors.GlassBorder)
            Spacer(Modifier.height(14.dp))

            // Real Device Camera2 Diagnostics Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CameraColors.SurfaceElevated)
                    .border(0.7.dp, CameraColors.Amber.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = "Diagnóstico do Hardware",
                    color = CameraColors.Amber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                DiagRow("Aparelho", "${diagnostics.manufacturer} ${diagnostics.model} (Android ${diagnostics.androidVersion})")
                DiagRow("Camera2 API", diagnostics.hardwareLevel)
                DiagRow("Resolução Máx. real", diagnostics.maxJpegResolution)
                DiagRow("Ultra-wide 0.6×", diagnostics.wideDiagnostic)
                DiagRow("OIS (Estabilização)", if (diagnostics.supportsOis) "Suportado" else "Não reportado")
                DiagRow("Controle Manual ISO/Vel", if (diagnostics.supportsManualSensor) "Suportado" else "Parcial (EV/WB)")
                DiagRow("RAW / DNG", if (diagnostics.supportsRawDng) "Suportado" else "Bloqueado pelo fabricante")
                DiagRow(
                    "Extensões Xiaomi",
                    buildString {
                        if (diagnostics.supportsHdrExtension) append("HDR ")
                        if (diagnostics.supportsNightExtension) append("Noite ")
                        if (diagnostics.supportsBokehExtension) append("Retrato ")
                        if (isEmpty()) append("Motor próprio G99 ativo")
                    }.trim()
                )
                if (diagnostics.resolutionDiagnostics.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Resoluções por lente (Camera2):", color = CameraColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    diagnostics.resolutionDiagnostics.forEach { line ->
                        Text("• $line", color = CameraColors.TextSecondary, fontSize = 9.sp, lineHeight = 12.sp)
                    }
                    if (diagnostics.auxiliaryDiagnostics.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(diagnostics.auxiliaryDiagnostics, color = CameraColors.TextMuted, fontSize = 9.sp, lineHeight = 12.sp)
                    }
                }
                if (diagnostics.availableLenses.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Lentes detectadas:", color = CameraColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    diagnostics.availableLenses.take(5).forEach { lens ->
                        val ap = if (lens.aperture > 0f) String.format("f/%.2f", lens.aperture) else ""
                        val ois = if (lens.supportsOis) "• OIS" else ""
                        Text(
                            text = "• ID ${lens.id}: ${lens.label} (${lens.maxJpegSize.width}×${lens.maxJpegSize.height}) $ap $ois",
                            color = CameraColors.TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                val copyPress = remember { MutableInteractionSource() }
                Button(
                    onClick = {
                        val txt = buildString {
                            appendLine("camera Diagnóstico")
                            appendLine("Aparelho: ${diagnostics.manufacturer} ${diagnostics.model} (Android ${diagnostics.androidVersion})")
                            appendLine("Camera2 API: ${diagnostics.hardwareLevel}")
                            appendLine("Resolução Máx. real: ${diagnostics.maxJpegResolution}")
                            appendLine("Ultra-wide 0.6x: ${diagnostics.wideDiagnostic}")
                            appendLine("Diagnóstico de resoluções: ${diagnostics.resolutionDiagnostics.joinToString(" || ")}")
                            appendLine("Auxiliares: ${diagnostics.auxiliaryDiagnostics}")
                            appendLine("OIS: ${diagnostics.supportsOis}")
                            appendLine("Manual ISO/Vel: ${diagnostics.supportsManualSensor}")
                            appendLine("RAW/DNG: ${diagnostics.supportsRawDng}")
                            appendLine("Extensões: HDR=${diagnostics.supportsHdrExtension} Noite=${diagnostics.supportsNightExtension} Retrato=${diagnostics.supportsBokehExtension}")
                            diagnostics.availableLenses.take(5).forEach { l ->
                                appendLine("Lente ${l.id}: ${l.label} ${l.maxJpegSize.width}x${l.maxJpegSize.height} f/${l.aperture} OIS=${l.supportsOis}")
                            }
                        }
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(txt))
                        android.widget.Toast.makeText(context, "Diagnóstico copiado", android.widget.Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CameraColors.SurfaceElevated, contentColor = CameraColors.Amber),
                    shape = RoundedCornerShape(10.dp),
                    interactionSource = copyPress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .glow(CameraColors.Amber, spread = 8.dp, alpha = 0.16f)
                        .pressScale(copyPress)
                ) { Text("Copiar Diagnóstico", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            }
            }
        }
        }
    }
}

@Composable
private fun SettingToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = CameraColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = CameraColors.TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF140D00),
                checkedTrackColor = CameraColors.Amber
            )
        )
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = CameraColors.TextSecondary, fontSize = 11.sp)
        Text(value, color = CameraColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
