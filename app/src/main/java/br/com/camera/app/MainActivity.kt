package br.com.camera.app

import br.com.camera.app.ui.*

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import br.com.camera.app.ui.AppScreen
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.screens.CameraScreen
import br.com.camera.app.ui.screens.GalleryScreen
import br.com.camera.app.ui.screens.SettingsSheet
import br.com.camera.app.ui.screens.StudioScreen
import br.com.camera.app.ui.screens.TipsLibraryScreen
import br.com.camera.app.ui.components.UpdateDialog
import br.com.camera.app.ui.components.glow
import br.com.camera.app.ui.components.pressScale
import br.com.camera.app.updater.UpdatePhase
import br.com.camera.app.updater.UpdateViewModel
import br.com.camera.app.ui.theme.CameraColors
import br.com.camera.app.ui.theme.CameraTheme

class MainActivity : ComponentActivity() {

    companion object {
        const val ACTION_OPEN_CAMERA = "br.com.camera.app.OPEN_CAMERA"
        const val ACTION_OPEN_VIDEO = "br.com.camera.app.OPEN_VIDEO"
        const val ACTION_OPEN_GALLERY = "br.com.camera.app.OPEN_GALLERY"
        const val ACTION_OPEN_STUDIO = "br.com.camera.app.OPEN_STUDIO"
        const val ACTION_OPEN_TIPS = "br.com.camera.app.OPEN_TIPS"
        const val DEEP_LINK_SCHEME = "cameraapp"
    }

    private val viewModel: CameraViewModel by viewModels()
    private val updateViewModel: UpdateViewModel by viewModels()
    private var onboardingVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            CameraTheme {
                val state by viewModel.state.collectAsState()
                val updateState by updateViewModel.state.collectAsState()
                val prefs = remember { getSharedPreferences("camera_prefs", MODE_PRIVATE) }
                var showOnboarding by remember { mutableStateOf(!prefs.getBoolean("onboarding_done", false)) }
                SideEffect { onboardingVisible = showOnboarding }

                val requiredPermissions = remember {
                    buildList {
                        add(Manifest.permission.CAMERA)
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.READ_MEDIA_IMAGES)
                            add(Manifest.permission.READ_MEDIA_VIDEO)
                        } else if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                            add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else {
                            add(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                    }.toTypedArray()
                }

                var hasCameraPermission by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                    )
                }

                var permissionBlocked by remember { mutableStateOf(false) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    val cameraResult = results[Manifest.permission.CAMERA]
                    val granted = cameraResult == true ||
                        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    if (cameraResult == false) {
                        permissionBlocked = !this@MainActivity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
                    } else if (granted) {
                        permissionBlocked = false
                    }
                    hasCameraPermission = granted
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            val granted = ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            hasCameraPermission = granted
                            if (granted) permissionBlocked = false
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                BackHandler(enabled = !showOnboarding && (state.screen != AppScreen.CAMERA || state.showSettingsSheet)) {
                    if (state.showSettingsSheet) viewModel.setSettingsSheetVisible(false)
                    else viewModel.openCameraScreen()
                }

                LaunchedEffect(Unit) {
                    if (!hasCameraPermission) {
                        permissionLauncher.launch(requiredPermissions)
                    }
                }

                LaunchedEffect(state.toastMessage) {
                    val msg = state.toastMessage
                    if (msg != null) {
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                        viewModel.consumeToast()
                    }
                }

                LaunchedEffect(hasCameraPermission, showOnboarding) {
                    if (hasCameraPermission && !showOnboarding) updateViewModel.checkAutomatically()
                }

                if (!hasCameraPermission) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(CameraColors.Obsidian)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = null,
                            tint = CameraColors.Amber,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "camera",
                            color = CameraColors.TextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Precisamos da permissão da câmera para analisar luz, cores e te dar dicas profissionais em tempo real.",
                            color = CameraColors.TextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                        Spacer(Modifier.height(24.dp))
                        val permissionPress = remember { MutableInteractionSource() }
                        Button(
                            onClick = {
                                if (permissionBlocked) startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", packageName, null)
                                    )
                                ) else permissionLauncher.launch(requiredPermissions)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CameraColors.Amber,
                                contentColor = Color(0xFF140D00)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            interactionSource = permissionPress,
                            modifier = Modifier
                                .glow(CameraColors.Amber, spread = 14.dp, alpha = 0.25f)
                                .pressScale(permissionPress)
                        ) {
                            Text(if (permissionBlocked) "Abrir configurações" else "Permitir Câmera", fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (showOnboarding) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(CameraColors.Obsidian)
                    ) {
                        OnboardingOverlay(
                            onFinish = {
                                prefs.edit().putBoolean("onboarding_done", true).apply()
                                showOnboarding = false
                            },
                            onExit = { this@MainActivity.finish() }
                        )
                    }
                } else {
                    AnimatedContent(
                        targetState = state.screen,
                        transitionSpec = {
                            val enteringCamera = targetState == AppScreen.CAMERA
                            val leavingCamera = initialState == AppScreen.CAMERA
                            val transform = when {
                                enteringCamera -> EnterTransition.None togetherWith fadeOut(tween(160))
                                leavingCamera -> (fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.96f)) togetherWith ExitTransition.None
                                else -> (fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.96f)) togetherWith fadeOut(tween(160))
                            }
                            transform.targetContentZIndex = if (enteringCamera) 1f else 0f
                            transform
                        },
                        label = "screen"
                    ) { screen ->
                        when (screen) {
                            AppScreen.CAMERA -> CameraScreen(state = state, viewModel = viewModel)
                            AppScreen.GALLERY -> GalleryScreen(viewModel = viewModel)
                            AppScreen.STUDIO -> StudioScreen(state = state, viewModel = viewModel)
                            AppScreen.TIPS_LIBRARY -> TipsLibraryScreen(viewModel = viewModel)
                        }
                    }

                    if (state.showSettingsSheet) {
                        SettingsSheet(
                            settings = state.settings,
                            diagnostics = state.diagnostics,
                            onUpdate = viewModel::updateSettings,
                            onDismiss = { viewModel.setSettingsSheetVisible(false) },
                            viewModel = viewModel,
                            onCheckUpdate = updateViewModel::checkManually,
                            updateChecking = updateState.phase == UpdatePhase.CHECKING
                        )
                    }

                    UpdateDialog(
                        state = updateState,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        onUpdate = updateViewModel::startUpdate,
                        onDismiss = updateViewModel::dismiss,
                        onOpenPermission = updateViewModel::requestInstallPermission,
                        onRetry = updateViewModel::retry
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onHostResume()
        updateViewModel.onHostResume()
        handleLaunchIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    override fun onPause() {
        super.onPause()
        viewModel.onHostPause()
        viewModel.stopSensors()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val st = viewModel.state.value
        if (keyCode == KeyEvent.KEYCODE_CAMERA) {
            if (event.repeatCount == 0) {
                if (st.screen != AppScreen.CAMERA) viewModel.openCameraScreen()
                if (viewModel.state.value.isCameraReady) viewModel.onShutterClicked()
            }
            return true
        }
        return if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (volumeShutterAllowed(
                    screen = st.screen,
                    isCameraReady = st.isCameraReady,
                    showSettingsSheet = st.showSettingsSheet,
                    isRecording = st.isRecording,
                    isTimelapseActive = st.isTimelapseActive,
                    isTimelapseEncoding = st.isTimelapseEncoding,
                    isCapturing = st.isCapturing,
                    countdownRemaining = st.countdownRemaining,
                    onboardingVisible = onboardingVisible,
                    isHevcEncoding = st.isHevcEncoding
                )
            ) {
                if (event.repeatCount == 0) viewModel.onShutterClicked()
                true
            } else {
                super.onKeyDown(keyCode, event)
            }
        } else {
            super.onKeyDown(keyCode, event)
        }
    }

    private fun handleLaunchIntent(launch: Intent?) {
        if (launch == null) return
        val route = when (launch.action) {
            ACTION_OPEN_CAMERA -> "camera"
            ACTION_OPEN_VIDEO -> "video"
            ACTION_OPEN_GALLERY -> "gallery"
            ACTION_OPEN_STUDIO -> "studio"
            ACTION_OPEN_TIPS -> "tips"
            Intent.ACTION_VIEW -> launch.data?.takeIf {
                it.scheme == DEEP_LINK_SCHEME && it.host == "open"
            }?.pathSegments?.firstOrNull()
            else -> null
        } ?: return
        when (route) {
            "camera" -> viewModel.openCameraScreen()
            "video" -> viewModel.openVideoShortcut()
            "gallery" -> viewModel.openGallery()
            "studio" -> viewModel.openStudioForLastPhoto()
            "tips" -> viewModel.openTipsLibrary()
        }
        intent = Intent(intent).apply {
            action = null
            data = null
        }
    }
}


@Composable
private fun OnboardingOverlay(onFinish: () -> Unit, onExit: () -> Unit) {
    var page by remember { mutableStateOf(0) }
    var dragAccum by remember { mutableStateOf(0f) }
    val pages = listOf(
        Triple("Fotografe como profissional", "Dicas em tempo real de luz, composição, ângulo e nitidez. O app analisa a cena e sugere ajustes sem atrapalhar.", "Começar"),
        Triple("Estúdio com IA local", "Edite com receitas, HSL, curvas, LUTs .cube, histórico desfazer/refazer e exportação para redes sociais — tudo no aparelho.", "Ver recursos"),
        Triple("Mais controle, menos esforço", "HDR+/Noite multi-quadro, RAW/DNG, longa exposição, timelapse, HEVC, galeria integrada e captura mãos livres por palma ou voz.", "Usar o app")
    )
    BackHandler {
        if (page > 0) page-- else onExit()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEE000000))
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CameraColors.SurfaceDark, RoundedCornerShape(22.dp))
                .border(1.dp, CameraColors.Amber.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = CameraColors.Amber, modifier = Modifier.size(42.dp))
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(pages.size) {
                        val threshold = 56.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { dragAccum = 0f },
                            onDragEnd = {
                                if (dragAccum <= -threshold && page < pages.lastIndex) page++
                                else if (dragAccum >= threshold && page > 0) page--
                                dragAccum = 0f
                            },
                            onDragCancel = { dragAccum = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                dragAccum += dragAmount
                            }
                        )
                    }
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(pages[page].first, color = CameraColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Text(pages[page].second, color = CameraColors.TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 21.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                repeat(pages.size) { i ->
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { page = i },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (i == page) 10.dp else 7.dp)
                                .background(if (i == page) CameraColors.Amber else CameraColors.TextMuted, RoundedCornerShape(50))
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            val ctaPress = remember { MutableInteractionSource() }
            Button(
                onClick = {
                    if (page < pages.lastIndex) page++ else onFinish()
                },
                colors = ButtonDefaults.buttonColors(containerColor = CameraColors.Amber, contentColor = Color(0xFF140D00)),
                shape = RoundedCornerShape(12.dp),
                interactionSource = ctaPress,
                modifier = Modifier
                    .fillMaxWidth()
                    .glow(CameraColors.Amber, spread = 14.dp, alpha = 0.25f)
                    .pressScale(ctaPress)
            ) { Text(pages[page].third, fontWeight = FontWeight.Bold) }
            TextButton(onClick = onFinish) { Text("Pular", color = CameraColors.TextSecondary) }
        }
    }
}
