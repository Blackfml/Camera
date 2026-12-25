package br.com.camera.app.ui.screens

import br.com.camera.app.ui.*

import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.theme.CameraColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class GalleryItem(val id: Long, val uri: Uri, val isVideo: Boolean, val desc: String, val favorite: Boolean)

private enum class GalleryFilter(val label: String) { ALL("Todos"), PHOTOS("Fotos"), VIDEOS("Vídeos"), FAVORITES("Favoritos") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(viewModel: CameraViewModel) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf(GalleryFilter.ALL) }
    var items by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var pendingDelete by remember { mutableStateOf<GalleryItem?>(null) }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) reload++
    }

    LaunchedEffect(reload, filter) {
        loading = true
        items = withContext(Dispatchers.IO) {
            val list = mutableListOf<GalleryItem>()
            val projection = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.Images.Media.DESCRIPTION)
            val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?,?)"
            val args = arrayOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(), MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString())
            runCatching {
                context.contentResolver.query(MediaStore.Files.getContentUri("external"), projection, selection, args, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC")?.use { c ->
                    while (c.moveToNext() && list.size < 300) {
                        val id = c.getLong(0)
                        val type = c.getInt(1)
                        val desc = c.getString(2).orEmpty()
                        val isVideo = type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                        val uri = if (isVideo) ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                        else ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        val fav = desc.contains("fav:1")
                        if (filter == GalleryFilter.PHOTOS && isVideo) continue
                        if (filter == GalleryFilter.VIDEOS && !isVideo) continue
                        if (filter == GalleryFilter.FAVORITES && !fav) continue
                        list += GalleryItem(id, uri, isVideo, desc, fav)
                    }
                }
            }
            list
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(CameraColors.Obsidian).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = viewModel::openCameraScreen) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", tint = CameraColors.TextPrimary)
            }
            Text("Galeria", color = CameraColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { reload++ }) { Icon(Icons.Rounded.Refresh, "Atualizar", tint = CameraColors.TextSecondary) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GalleryFilter.values().forEach { f ->
                val selected = f == filter
                Box(Modifier.clip(RoundedCornerShape(50)).background(if (selected) CameraColors.Amber else CameraColors.SurfaceElevated)
                    .clickable { filter = f }.padding(horizontal = 14.dp, vertical = 7.dp)) {
                    Text(f.label, color = if (selected) Color.Black else CameraColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (loading) {
            LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize().padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(12) {
                    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(CameraColors.SurfaceElevated.copy(alpha = 0.6f)))
                }
            }
        } else if (items.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("📷", fontSize = 48.sp)
                Spacer(Modifier.height(12.dp))
                Text("Nada por aqui ainda", color = CameraColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Suas fotos e vídeos aparecerão aqui. Capture algo novo ou troque o filtro acima.", color = CameraColors.TextSecondary, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Button(onClick = viewModel::openCameraScreen, colors = ButtonDefaults.buttonColors(containerColor = CameraColors.Amber, contentColor = Color(0xFF140D00)), shape = RoundedCornerShape(12.dp)) {
                    Text("Abrir Câmera", fontWeight = FontWeight.Bold)
                }
            }
        } else {
            LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize().padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(items, key = { it.uri.toString() }) { item ->
                    GalleryCell(item, onOpen = {
                        if (item.isVideo) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(item.uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                        } else viewModel.openStudioForUri(item.uri)
                    }, onDelete = {
                        val op = MediaStore.createDeleteRequest(context.contentResolver, listOf(item.uri))
                        val intent = op.intentSender
                        runCatching { deleteLauncher.launch(IntentSenderRequest.Builder(intent).build()) }
                    })
                }
            }
        }
    }
}

@Composable
private fun GalleryCell(item: GalleryItem, onOpen: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val bmp by produceState<android.graphics.Bitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (android.os.Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(item.uri, android.util.Size(320, 320), null)
                else MediaStore.Images.Media.getBitmap(context.contentResolver, item.uri).let { b -> android.graphics.Bitmap.createScaledBitmap(b, 320, 320, true) }
            }.getOrNull()
        }
    }
    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(CameraColors.SurfaceDark).border(0.5.dp, CameraColors.GlassBorder, RoundedCornerShape(10.dp))) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = .55f)).clickable(onClick = onDelete), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Delete, "Excluir", tint = Color.White, modifier = Modifier.size(14.dp))
        }
        if (item.isVideo) Box(Modifier.align(Alignment.BottomStart).padding(4.dp).size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = .55f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
        if (item.favorite) Text("★", color = CameraColors.Amber, fontSize = 14.sp, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp))
        Box(Modifier.matchParentSize().clickable(onClick = onOpen))
    }
}
