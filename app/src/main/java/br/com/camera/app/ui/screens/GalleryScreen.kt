package br.com.camera.app.ui.screens

import br.com.camera.app.ui.*

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.components.glow
import br.com.camera.app.ui.components.pressScale
import br.com.camera.app.ui.theme.CameraColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class GalleryItem(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val desc: String,
    val favorite: Boolean,
    val key: String,
    val presetLabel: String? = null,
    val score: Int? = null,
    val resolution: String = ""
)

private enum class GalleryFilter(val label: String) {
    ALL("Todos"),
    PHOTOS("Fotos"),
    VIDEOS("Vídeos"),
    FAVORITES("Favoritos"),
    BEST("Nota 80+")
}

private object GalleryFavoritesStore {
    private const val PREFS = "gallery_favorites"
    private const val KEY = "keys"

    fun load(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet())?.toSet().orEmpty()

    fun toggle(context: Context, key: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val keys = prefs.getStringSet(KEY, emptySet())?.toMutableSet() ?: mutableSetOf()
        val added = if (!keys.remove(key)) {
            keys.add(key)
            true
        } else false
        prefs.edit().putStringSet(KEY, keys).apply()
        return added
    }

    fun addAll(context: Context, keys: Collection<String>) {
        if (keys.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getStringSet(KEY, emptySet())?.toMutableSet() ?: mutableSetOf()
        val merged = stored + keys
        prefs.edit().putStringSet(KEY, merged).apply()
    }

    fun isLegacyMigrated(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("legacy_fav_migrated", false)

    fun markLegacyMigrated(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("legacy_fav_migrated", true)
            .apply()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(viewModel: CameraViewModel) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf(GalleryFilter.ALL) }
    var allItems by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var pendingDelete by remember { mutableStateOf<GalleryItem?>(null) }
    var deleteTarget by remember { mutableStateOf<GalleryItem?>(null) }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val target = deleteTarget
        deleteTarget = null
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            if (target != null) {
                allItems = allItems.filterNot { it.key == target.key }
            }
            reload++
        }
    }

    fun performDelete(item: GalleryItem) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                deleteTarget = item
                val op = MediaStore.createDeleteRequest(context.contentResolver, listOf(item.uri))
                deleteLauncher.launch(IntentSenderRequest.Builder(op.intentSender).build())
            }.onFailure {
                deleteTarget = null
                Toast.makeText(context, "Não foi possível excluir este item", Toast.LENGTH_SHORT).show()
            }
        } else {
            val deleted = runCatching { context.contentResolver.delete(item.uri, null, null) > 0 }.getOrDefault(false)
            if (deleted) {
                allItems = allItems.filterNot { it.key == item.key }
                Toast.makeText(context, "Item excluído", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Não foi possível excluir este item", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(reload) {
        loading = true
        val loaded = withContext(Dispatchers.IO) {
            val list = mutableListOf<GalleryItem>()
            val favoriteKeys = GalleryFavoritesStore.load(context).toMutableSet()
            val migrateLegacy = !GalleryFavoritesStore.isLegacyMigrated(context)
            val legacyFavorites = mutableSetOf<String>()
            val hasDescColumn = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            val projection = buildList {
                add(MediaStore.Files.FileColumns._ID)
                add(MediaStore.Files.FileColumns.MEDIA_TYPE)
                if (hasDescColumn) add(MediaStore.Images.Media.DESCRIPTION)
                add(MediaStore.MediaColumns.WIDTH)
                add(MediaStore.MediaColumns.HEIGHT)
            }.toTypedArray()
            val descIndex = if (hasDescColumn) 2 else -1
            val widthIndex = if (hasDescColumn) 3 else 2
            val heightIndex = if (hasDescColumn) 4 else 3
            val args = mutableListOf(
                MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
            )
            val selection = StringBuilder("${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?,?)")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                selection.append(" AND (${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?)")
                args += "Pictures/camera%"
                args += "Movies/camera%"
            } else {
                selection.append(" AND (${MediaStore.MediaColumns.DATA} LIKE ? OR ${MediaStore.MediaColumns.DATA} LIKE ?)")
                args += "%/Pictures/camera/%"
                args += "%/Movies/camera/%"
            }
            runCatching {
                context.contentResolver.query(
                    MediaStore.Files.getContentUri("external"),
                    projection,
                    selection.toString(),
                    args.toTypedArray(),
                    "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
                )?.use { c ->
                    while (c.moveToNext() && list.size < 300) {
                        val id = c.getLong(0)
                        val type = c.getInt(1)
                        val desc = if (descIndex >= 0) c.getString(descIndex).orEmpty() else ""
                        val isVideo = type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                        val uri = if (isVideo) ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                        else ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        val key = "${if (isVideo) "video" else "image"}:$id"
                        val legacyFavorite = migrateLegacy && desc.contains("fav:1")
                        if (legacyFavorite) legacyFavorites += key
                        val fav = key in favoriteKeys || legacyFavorite
                        val parts = desc.split("|").map { it.trim() }
                        val presetLabel = parts.getOrNull(1)?.takeIf { it.isNotBlank() && it != "camera" }
                        val score = Regex("score:(\\d+)").find(desc)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        val w = c.getInt(widthIndex)
                        val h = c.getInt(heightIndex)
                        val resolution = if (w > 0 && h > 0) br.com.camera.app.processing.MediaStoreHelper.resolutionLabel(w, h) else ""
                        list += GalleryItem(id, uri, isVideo, desc, fav, key, presetLabel, score, resolution)
                    }
                }
            }
            if (migrateLegacy) {
                if (legacyFavorites.isNotEmpty()) GalleryFavoritesStore.addAll(context, legacyFavorites)
                GalleryFavoritesStore.markLegacyMigrated(context)
            }
            list
        }
        allItems = loaded
        pendingDelete = pendingDelete?.takeIf { pending -> loaded.any { it.key == pending.key } }
        loading = false
    }

    val items = remember(allItems, filter) {
        when (filter) {
            GalleryFilter.ALL -> allItems
            GalleryFilter.PHOTOS -> allItems.filter { !it.isVideo }
            GalleryFilter.VIDEOS -> allItems.filter { it.isVideo }
            GalleryFilter.FAVORITES -> allItems.filter { it.favorite }
            GalleryFilter.BEST -> allItems.filter { (it.score ?: 0) >= 80 }
        }
    }

    Column(Modifier.fillMaxSize().background(CameraColors.Obsidian).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = viewModel::openCameraScreen) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", tint = CameraColors.TextPrimary)
            }
            Text("Galeria", color = CameraColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { reload++ }) { Icon(Icons.Rounded.Refresh, "Atualizar", tint = CameraColors.TextSecondary) }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GalleryFilter.values().forEach { f ->
                val selected = f == filter
                val press = remember(f) { MutableInteractionSource() }
                val background by animateColorAsState(
                    targetValue = if (selected) CameraColors.Amber else CameraColors.SurfaceElevated,
                    label = "filterBackground"
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) Color.Black else CameraColors.TextSecondary,
                    label = "filterText"
                )
                Box(
                    Modifier
                        .pressScale(press)
                        .glow(CameraColors.Amber, spread = 5.dp, alpha = if (selected) 0.3f else 0f)
                        .clip(RoundedCornerShape(50))
                        .background(background)
                        .clickable(
                            interactionSource = press,
                            indication = LocalIndication.current
                        ) { filter = f }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(f.label, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = CameraColors.TextMuted, modifier = Modifier.size(54.dp))
                Spacer(Modifier.height(12.dp))
                Text("Nada por aqui ainda", color = CameraColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Suas fotos e vídeos aparecerão aqui. Capture algo novo ou troque o filtro acima.", color = CameraColors.TextSecondary, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                val emptyPress = remember { MutableInteractionSource() }
                Button(
                    onClick = viewModel::openCameraScreen,
                    colors = ButtonDefaults.buttonColors(containerColor = CameraColors.Amber, contentColor = Color(0xFF140D00)),
                    shape = RoundedCornerShape(12.dp),
                    interactionSource = emptyPress,
                    modifier = Modifier
                        .glow(CameraColors.Amber, spread = 12.dp, alpha = 0.25f)
                        .pressScale(emptyPress)
                ) {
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
                        pendingDelete = item
                    }, onToggleFavorite = {
                        val nowFavorite = GalleryFavoritesStore.toggle(context, item.key)
                        allItems = allItems.map {
                            if (it.key == item.key) it.copy(favorite = nowFavorite) else it
                        }
                    })
                }
            }
        }
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Excluir item?", color = CameraColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "A mídia será removida do aparelho. Essa ação não pode ser desfeita.",
                    color = CameraColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    performDelete(item)
                }) { Text("Excluir", color = CameraColors.Danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancelar", color = CameraColors.TextSecondary) }
            },
            containerColor = CameraColors.SurfaceDark
        )
    }
}

@Composable
private fun GalleryCell(
    item: GalleryItem,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val context = LocalContext.current
    val bmp by produceState<android.graphics.Bitmap?>(null, item.uri, item.isVideo) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.loadThumbnail(item.uri, android.util.Size(320, 320), null)
                } else if (item.isVideo) {
                    br.com.camera.app.processing.MediaStoreHelper.loadVideoThumbnail(context, item.uri, 320)
                } else {
                    br.com.camera.app.processing.MediaStoreHelper.loadSampledBitmap(context, item.uri, maxDim = 320)
                }
            }.getOrNull() ?: runCatching {
                if (item.isVideo) {
                    br.com.camera.app.processing.MediaStoreHelper.loadVideoThumbnail(context, item.uri, 320)
                } else {
                    br.com.camera.app.processing.MediaStoreHelper.loadSampledBitmap(context, item.uri, maxDim = 320)
                }
            }.getOrNull()
        }
        value = loaded
        awaitDispose {
            if (loaded != null && !loaded.isRecycled) loaded.recycle()
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(CameraColors.SurfaceDark)
            .border(0.5.dp, CameraColors.GlassBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onOpen)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Box(
                Modifier.align(Alignment.TopStart).padding(5.dp).size(38.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = .55f)).clickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (item.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    if (item.favorite) "Remover dos favoritos" else "Favoritar",
                    tint = if (item.favorite) CameraColors.Amber else Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(5.dp).size(38.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = .55f)).clickable(onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Delete, "Excluir", tint = Color.White, modifier = Modifier.size(18.dp))
            }
            if (item.isVideo) {
                Box(
                    Modifier.align(Alignment.BottomStart).padding(5.dp).size(26.dp).clip(CircleShape).background(Color.Black.copy(alpha = .55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
            val badge = buildList {
                item.presetLabel?.let { add(it) }
                item.score?.let { add("$it") }
            }.joinToString(" · ")
            if (badge.isNotBlank()) {
                Text(
                    badge,
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp)
                        .clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = .58f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        Text(
            text = item.resolution.ifBlank { "Resolução indisponível" },
            color = CameraColors.TextSecondary,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)
        )
    }
}
