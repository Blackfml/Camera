package br.com.camera.app.ui.screens

import br.com.camera.app.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import br.com.camera.app.data.ProTipsLibrary
import br.com.camera.app.model.ProTipItem
import br.com.camera.app.model.TipCategory
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.theme.CameraColors

@Composable
fun TipsLibraryScreen(
    viewModel: CameraViewModel
) {
    var selectedCategory by remember { mutableStateOf(TipCategory.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    val filteredTips = remember(selectedCategory, searchQuery) {
        ProTipsLibrary.allTips.filter { tip ->
            val catOk = selectedCategory == TipCategory.ALL || tip.category == selectedCategory
            val q = searchQuery.trim().lowercase()
            val textOk = q.isEmpty() ||
                tip.title.lowercase().contains(q) ||
                tip.summary.lowercase().contains(q) ||
                tip.howTo.lowercase().contains(q)
            catOk && textOk
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraColors.Obsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = viewModel::openCameraScreen) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar", tint = CameraColors.TextPrimary)
            }
            Column {
                Text(
                    text = "Guia de Dicas Pro",
                    color = CameraColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Otimizado para Redmi Note 13 Pro 4G • Helio G99",
                    color = CameraColors.Amber,
                    fontSize = 11.sp
                )
            }
        }

        // Search box
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Buscar dica (ex: retrato, noite, comida...)", color = CameraColors.TextMuted, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = CameraColors.TextMuted) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = CameraColors.SurfaceDark,
                unfocusedContainerColor = CameraColors.SurfaceDark,
                focusedBorderColor = CameraColors.Amber,
                unfocusedBorderColor = CameraColors.GlassBorder,
                focusedTextColor = CameraColors.TextPrimary,
                unfocusedTextColor = CameraColors.TextPrimary
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
        )

        // Category pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TipCategory.entries.forEach { cat ->
                val selected = selectedCategory == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) CameraColors.Amber else CameraColors.SurfaceElevated)
                        .border(
                            0.7.dp,
                            if (selected) CameraColors.Amber else CameraColors.GlassBorder,
                            RoundedCornerShape(50)
                        )
                        .clickable { selectedCategory = cat }
                        .padding(horizontal = 13.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = cat.label,
                        color = if (selected) Color(0xFF140D00) else CameraColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        // Tips list
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filteredTips, key = { it.id }) { tip ->
                TipCard(tip = tip, onTryInCamera = { viewModel.applyProTipToCamera(tip) })
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun TipCard(
    tip: ProTipItem,
    onTryInCamera: () -> Unit
) {
    val isRedmi = tip.category == TipCategory.REDMI
    val illustration = when (tip.category) {
        TipCategory.PORTRAIT -> "👤"
        TipCategory.FOOD -> "🍽️"
        TipCategory.REDMI -> "⚡"
        TipCategory.COMPOSITION -> "📐"
        TipCategory.LIGHT -> "💡"
        TipCategory.EDITING -> "🎨"
        else -> "📸"
    }
    val hasAction = tip.tryMode != null || tip.tryGrid != null || tip.tryPreset != null || tip.tryZoom != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CameraColors.SurfaceDark)
            .border(
                0.7.dp,
                if (isRedmi) CameraColors.Amber.copy(alpha = 0.45f) else CameraColors.GlassBorder,
                RoundedCornerShape(16.dp)
            )
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (isRedmi) CameraColors.AmberSoft else CameraColors.CyanSoft)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            if (isRedmi) {
                Icon(Icons.Rounded.PhoneAndroid, null, tint = CameraColors.Amber, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = tip.category.label.uppercase(),
                color = if (isRedmi) CameraColors.Amber else CameraColors.Cyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "$illustration ${tip.title}",
            color = CameraColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = tip.summary,
            color = CameraColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CameraColors.SurfaceElevated)
                .padding(10.dp)
        ) {
            Text(
                text = "Como fazer: ${tip.howTo}",
                color = CameraColors.TextPrimary.copy(alpha = 0.92f),
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }

        if (tip.redmiNote != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "⚡ Nota do seu celular: ${tip.redmiNote}",
                color = CameraColors.Amber,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }

        if (hasAction) {
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onTryInCamera,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CameraColors.Amber,
                    contentColor = Color(0xFF1A1200)
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Text("Testar na Câmera", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
