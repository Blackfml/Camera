package br.com.camera.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import br.com.camera.app.ui.theme.CameraColors
import br.com.camera.app.updater.UpdatePhase
import br.com.camera.app.updater.UpdateUiState
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun UpdateDialog(
    state: UpdateUiState,
    currentVersionName: String,
    currentVersionCode: Int,
    onUpdate: () -> Unit,
    onDismiss: () -> Unit,
    onOpenPermission: () -> Unit,
    onRetry: () -> Unit
) {
    if (!state.visible) return
    Dialog(
        onDismissRequest = { if (state.dismissible) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = state.dismissible,
            dismissOnClickOutside = state.dismissible,
            usePlatformDefaultWidth = false
        )
    ) {
        val info = state.info
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(CameraColors.SurfaceDark)
                .border(1.dp, CameraColors.Amber.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = CameraColors.Amber,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = titleFor(state),
                    color = CameraColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(14.dp))

            when (state.phase) {
                UpdatePhase.CHECKING -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = CameraColors.Amber,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "Buscando a versão mais recente no GitHub…",
                            color = CameraColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }

                UpdatePhase.UP_TO_DATE -> {
                    Text(
                        text = "Você já está na versão mais recente (v$currentVersionName · código $currentVersionCode).",
                        color = CameraColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    DialogPrimaryButton("Fechar", onDismiss, Modifier.fillMaxWidth())
                }

                UpdatePhase.AVAILABLE -> {
                    Text(
                        text = "Versão ${info?.versionName ?: ""} disponível — você está na v$currentVersionName (código $currentVersionCode).",
                        color = CameraColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    val notes = info?.notes?.trim().orEmpty()
                    if (notes.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Novidades",
                            color = CameraColors.Amber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 170.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CameraColors.SurfaceElevated)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = notes,
                                color = CameraColors.TextPrimary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                    val message = state.message
                    if (!message.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(text = message, color = CameraColors.Amber, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DialogPrimaryButton("Atualizar", onUpdate, Modifier.weight(1f))
                        TextButton(onClick = onDismiss) {
                            Text("Depois", color = CameraColors.TextSecondary, fontSize = 13.sp)
                        }
                    }
                    if (!info?.size.isNullOrZero()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Download de ${formatMb(info?.size ?: 0L)} · verificado por SHA-256",
                            color = CameraColors.TextMuted,
                            fontSize = 10.sp
                        )
                    }
                }

                UpdatePhase.DOWNLOADING -> {
                    val progress = state.progress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = CameraColors.Amber,
                            trackColor = CameraColors.SurfaceElevated
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = CameraColors.Amber,
                            trackColor = CameraColors.SurfaceElevated
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    val total = state.totalBytes
                    val label = buildString {
                        if (progress != null) append("Baixando… ${(progress * 100f).roundToInt()}%")
                        else append("Baixando…")
                        append(" · ")
                        append(formatMb(state.downloadedBytes))
                        if (total != null && total > 0L) append(" de ${formatMb(total)}")
                    }
                    Text(text = label, color = CameraColors.TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Não feche o app durante o download.",
                        color = CameraColors.TextMuted,
                        fontSize = 11.sp
                    )
                }

                UpdatePhase.VERIFYING -> {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = CameraColors.Amber,
                        trackColor = CameraColors.SurfaceElevated
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Verificando integridade e assinatura do APK…",
                        color = CameraColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }

                UpdatePhase.NEEDS_PERMISSION -> {
                    Text(
                        text = state.message ?: "Permita \"Instalar apps desconhecidos\" para o Camera e volte para concluir a atualização.",
                        color = CameraColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DialogPrimaryButton("Abrir permissões", onOpenPermission, Modifier.weight(1f))
                        TextButton(onClick = onDismiss) {
                            Text("Fechar", color = CameraColors.TextSecondary, fontSize = 13.sp)
                        }
                    }
                }

                UpdatePhase.INSTALLING -> {
                    Text(
                        text = state.message ?: "Confirme a instalação na tela do sistema.",
                        color = CameraColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DialogPrimaryButton("Abrir instalador", onOpenPermission, Modifier.weight(1f))
                        TextButton(onClick = onDismiss) {
                            Text("Fechar", color = CameraColors.TextSecondary, fontSize = 13.sp)
                        }
                    }
                }

                UpdatePhase.ERROR -> {
                    Text(
                        text = state.message ?: "Falha inesperada ao atualizar.",
                        color = CameraColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DialogPrimaryButton("Tentar novamente", onRetry, Modifier.weight(1f))
                        TextButton(onClick = onDismiss) {
                            Text("Fechar", color = CameraColors.TextSecondary, fontSize = 13.sp)
                        }
                    }
                }

                UpdatePhase.IDLE -> Box(Modifier)
            }
        }
    }
}

private fun titleFor(state: UpdateUiState): String = when (state.phase) {
    UpdatePhase.CHECKING -> "Procurando atualização"
    UpdatePhase.AVAILABLE -> "Atualização disponível"
    UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING -> "Baixando atualização"
    UpdatePhase.NEEDS_PERMISSION -> "Permissão necessária"
    UpdatePhase.INSTALLING -> "Instalar atualização"
    UpdatePhase.UP_TO_DATE -> "App atualizado"
    UpdatePhase.ERROR -> "Não foi possível atualizar"
    UpdatePhase.IDLE -> "Atualizações"
}

private fun Long?.isNullOrZero(): Boolean = this == null || this <= 0L

private fun formatMb(bytes: Long): String =
    String.format(Locale.ROOT, "%.1f MB", bytes / (1024f * 1024f))

@Composable
private fun DialogPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val press = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = CameraColors.Amber,
            contentColor = Color(0xFF140D00)
        ),
        shape = RoundedCornerShape(12.dp),
        interactionSource = press,
        modifier = modifier
            .glow(CameraColors.Amber, spread = 10.dp, alpha = 0.25f)
            .pressScale(press)
    ) {
        Text(text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}
