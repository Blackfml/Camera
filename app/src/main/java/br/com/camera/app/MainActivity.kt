package br.com.camera.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import br.com.camera.app.ui.AppScreen
import br.com.camera.app.ui.CameraViewModel
import br.com.camera.app.ui.screens.CameraScreen
import br.com.camera.app.ui.screens.GalleryScreen
import br.com.camera.app.ui.screens.SettingsSheet
import br.com.camera.app.ui.screens.StudioScreen
import br.com.camera.app.ui.screens.TipsLibraryScreen
import br.com.camera.app.ui.theme.CameraColors
import br.com.camera.app.ui.theme.CameraTheme

class MainActivity : ComponentActivity() {

    private val viewModel: CameraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            CameraTheme {
                val state by viewModel.state.collectAsState()

                val requiredPermissions = remember {
                    buildList {
                        add(Manifest.permission.CAMERA)
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.READ_MEDIA_IMAGES)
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

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    hasCameraPermission = results[Manifest.permission.CAMERA] == true ||
                        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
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
                        Button(
                            onClick = { permissionLauncher.launch(requiredPermissions) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CameraColors.Amber,
                                contentColor = Color(0xFF140D00)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Permitir Câmera", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    when (state.screen) {
                        AppScreen.CAMERA -> CameraScreen(state = state, viewModel = viewModel)
                        AppScreen.GALLERY -> GalleryScreen(viewModel = viewModel)
                        AppScreen.STUDIO -> StudioScreen(state = state, viewModel = viewModel)
                        AppScreen.TIPS_LIBRARY -> TipsLibraryScreen(viewModel = viewModel)
                    }

                    if (state.showSettingsSheet) {
                        SettingsSheet(
                            settings = state.settings,
                            diagnostics = state.diagnostics,
                            onUpdate = viewModel::updateSettings,
                            onDismiss = { viewModel.setSettingsSheetVisible(false) },
                            viewModel = viewModel
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.startSensors()
        if (intent?.action == "br.com.camera.app.OPEN_GALLERY") {
            viewModel.openGallery()
            intent = intent.apply { action = null }
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.onHostPause()
        viewModel.stopSensors()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // Volume (+/−) as shutter button
        return if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val st = viewModel.state.value
            if (st.screen == AppScreen.CAMERA && st.isCameraReady) {
                viewModel.onShutterClicked()
                true
            } else {
                super.onKeyDown(keyCode, event)
            }
        } else {
            super.onKeyDown(keyCode, event)
        }
    }
}
