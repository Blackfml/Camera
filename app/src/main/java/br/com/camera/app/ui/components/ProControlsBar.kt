package br.com.camera.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import br.com.camera.app.model.ManualSettings
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.WhiteBalanceMode
import br.com.camera.app.ui.theme.CameraColors
import kotlin.math.roundToInt

private enum class ProTab(val label: String) {
    EV("EV"),
    ISO("ISO"),
    SHUTTER("VEL"),
    WB("WB")
}

@Composable
fun PresetCarouselBar(
    selectedPreset: PhotoPreset,
    onSelect: (PhotoPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xD80A0D12))
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PhotoPreset.entries.forEach { preset ->
                val isSelected = preset == selectedPreset
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) CameraColors.Amber else CameraColors.SurfaceElevated)
                        .border(
                            width = 0.8.dp,
                            color = if (isSelected) CameraColors.Amber else CameraColors.GlassBorder,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelect(preset) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = preset.label,
                        color = if (isSelected) Color(0xFF140D00) else CameraColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = selectedPreset.subtitle,
            color = CameraColors.TextSecondary,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 14.dp)
        )
    }
}

@Composable
fun ProControlsBar(
    manual: ManualSettings,
    isoRange: IntRange,
    shutterRangeNs: LongRange,
    supportsManualSensor: Boolean,
    onEvChange: (Int) -> Unit,
    onIsoChange: (Int?) -> Unit,
    onShutterChange: (Long?) -> Unit,
    onWbChange: (WhiteBalanceMode) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(ProTab.EV) }

    val evValue = manual.evIndex * manual.evStep
    val evDisplay = String.format("%+.1f", evValue)
    val isoDisplay = manual.iso?.toString() ?: "AUTO"
    val shutterDisplay = manual.shutterSpeedNs?.let { formatShutter(it) } ?: "AUTO"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xDC090C11))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ProMetricChip("EV", evDisplay, activeTab == ProTab.EV) { activeTab = ProTab.EV }
                if (supportsManualSensor) {
                    ProMetricChip("ISO", isoDisplay, activeTab == ProTab.ISO) { activeTab = ProTab.ISO }
                    ProMetricChip("VEL", shutterDisplay, activeTab == ProTab.SHUTTER) { activeTab = ProTab.SHUTTER }
                }
                ProMetricChip("WB", manual.wbMode.label, activeTab == ProTab.WB) { activeTab = ProTab.WB }
            }
            TextButton(onClick = onReset) {
                Text("AUTO", color = CameraColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(4.dp))

        when (activeTab) {
            ProTab.EV -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Exposição", color = CameraColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(64.dp))
                    Slider(
                        value = manual.evIndex.toFloat(),
                        onValueChange = { onEvChange(it.roundToInt()) },
                        valueRange = manual.evMinIndex.toFloat()..manual.evMaxIndex.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = CameraColors.Amber,
                            activeTrackColor = CameraColors.Amber,
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text(evDisplay, color = CameraColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(42.dp))
                }
            }

            ProTab.ISO -> {
                val options = remember(isoRange) {
                    listOf(null) + listOf(50, 100, 200, 400, 800, 1600, 3200, 6400)
                        .filter { it in isoRange }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    options.forEach { value ->
                        val selected = manual.iso == value
                        ChoicePill(value?.toString() ?: "AUTO", selected) { onIsoChange(value) }
                    }
                }
            }

            ProTab.SHUTTER -> {
                val options = remember(shutterRangeNs) {
                    listOf(null) + listOf(
                        500_000L, 1_000_000L, 2_000_000L, 4_000_000L,
                        8_000_000L, 16_666_667L, 33_333_333L, 66_666_667L,
                        125_000_000L, 250_000_000L, 500_000_000L
                    ).filter { it in shutterRangeNs }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    options.forEach { ns ->
                        val selected = manual.shutterSpeedNs == ns
                        ChoicePill(ns?.let { formatShutter(it) } ?: "AUTO", selected) { onShutterChange(ns) }
                    }
                }
            }

            ProTab.WB -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WhiteBalanceMode.entries.forEach { wb ->
                        ChoicePill(wb.label, manual.wbMode == wb) { onWbChange(wb) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProMetricChip(
    label: String,
    value: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) CameraColors.AmberSoft else Color.Transparent)
            .border(
                0.7.dp,
                if (selected) CameraColors.Amber else CameraColors.GlassBorder,
                RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(label, color = CameraColors.TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Text(value, color = if (selected) CameraColors.Amber else CameraColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ChoicePill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) CameraColors.Amber else CameraColors.SurfaceElevated)
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            color = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun formatShutter(ns: Long): String {
    val sec = ns / 1_000_000_000.0
    return if (sec >= 0.4) {
        String.format("%.1fs", sec)
    } else {
        "1/${(1.0 / sec).roundToInt()}"
    }
}
