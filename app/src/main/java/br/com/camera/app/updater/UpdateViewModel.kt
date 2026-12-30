package br.com.camera.app.updater

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.camera.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class UpdatePhase { IDLE, CHECKING, AVAILABLE, DOWNLOADING, VERIFYING, NEEDS_PERMISSION, INSTALLING, UP_TO_DATE, ERROR }

enum class UpdateErrorKind { CHECK, DOWNLOAD, INSTALL }

data class UpdateUiState(
    val visible: Boolean = false,
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val info: UpdateInfo? = null,
    val progress: Float? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long? = null,
    val message: String? = null,
    val errorKind: UpdateErrorKind? = null
) {
    val dismissible: Boolean
        get() = phase == UpdatePhase.AVAILABLE ||
            phase == UpdatePhase.UP_TO_DATE ||
            phase == UpdatePhase.ERROR ||
            phase == UpdatePhase.NEEDS_PERMISSION ||
            phase == UpdatePhase.INSTALLING
}

class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val prefs = application.getSharedPreferences("camera_prefs", Context.MODE_PRIVATE)
    private val checker = UpdateChecker(application)
    private val downloader = UpdateDownloader(application)
    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()
    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var pendingApk: File? = null

    fun checkAutomatically() {
        if (checkJob?.isActive == true || downloadJob?.isActive == true) return
        if (_state.value.visible) return
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        if (now - last in 0 until CHECK_INTERVAL_MS) return
        startCheck(manual = false)
    }

    fun checkManually() {
        if (downloadJob?.isActive == true) return
        checkJob?.cancel()
        startCheck(manual = true)
    }

    private fun startCheck(manual: Boolean) {
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            _state.update {
                if (manual) {
                    it.copy(
                        visible = true,
                        phase = UpdatePhase.CHECKING,
                        info = null,
                        progress = null,
                        message = null,
                        errorKind = null
                    )
                } else {
                    it.copy(phase = UpdatePhase.CHECKING, message = null, errorKind = null)
                }
            }
            val result = checker.check(BuildConfig.VERSION_CODE)
            prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            when (result) {
                is UpdateCheckResult.Available -> {
                    val dismissed = prefs.getInt(KEY_DISMISSED, 0)
                    if (!manual && dismissed == result.info.versionCode) {
                        _state.update { it.copy(visible = false, phase = UpdatePhase.IDLE, info = null) }
                    } else {
                        _state.update {
                            it.copy(
                                visible = true,
                                phase = UpdatePhase.AVAILABLE,
                                info = result.info,
                                progress = null,
                                message = null,
                                errorKind = null
                            )
                        }
                    }
                }
                UpdateCheckResult.UpToDate -> {
                    if (manual) {
                        _state.update {
                            it.copy(visible = true, phase = UpdatePhase.UP_TO_DATE, info = null, message = null, errorKind = null)
                        }
                    } else {
                        _state.update { it.copy(visible = false, phase = UpdatePhase.IDLE, info = null) }
                    }
                }
                is UpdateCheckResult.Failure -> {
                    if (manual) {
                        _state.update {
                            it.copy(
                                visible = true,
                                phase = UpdatePhase.ERROR,
                                info = null,
                                message = result.message,
                                errorKind = UpdateErrorKind.CHECK
                            )
                        }
                    } else {
                        _state.update { it.copy(visible = false, phase = UpdatePhase.IDLE, info = null) }
                    }
                }
            }
        }
    }

    fun startUpdate() {
        val info = _state.value.info ?: return
        if (downloadJob?.isActive == true) return
        pendingApk = null
        _state.update {
            it.copy(
                visible = true,
                phase = UpdatePhase.DOWNLOADING,
                progress = null,
                downloadedBytes = 0L,
                totalBytes = info.size,
                message = null,
                errorKind = null
            )
        }
        downloadJob = viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { downloader.isCachedValid(info) }
            val file: File = if (cached) {
                withContext(Dispatchers.IO) { downloader.apkFile() }
            } else {
                val result = withContext(Dispatchers.IO) {
                    downloader.download(info) { downloaded, total ->
                        val progress = total?.takeIf { it > 0L }?.let { (downloaded.toFloat() / it).coerceIn(0f, 1f) }
                        _state.update { current ->
                            if (current.phase == UpdatePhase.DOWNLOADING) {
                                current.copy(downloadedBytes = downloaded, totalBytes = total, progress = progress)
                            } else current
                        }
                    }
                }
                when (result) {
                    is UpdateDownloader.DownloadResult.Success -> result.file
                    is UpdateDownloader.DownloadResult.Failure -> {
                        _state.update {
                            it.copy(phase = UpdatePhase.ERROR, message = result.message, errorKind = UpdateErrorKind.DOWNLOAD)
                        }
                        return@launch
                    }
                }
            }
            _state.update { it.copy(phase = UpdatePhase.VERIFYING, progress = null) }
            val verifyError = withContext(Dispatchers.IO) {
                runCatching { downloader.validateArchive(file, info) }.getOrElse { "APK inválido" }
            }
            if (verifyError != null) {
                withContext(Dispatchers.IO) { runCatching { file.delete() } }
                _state.update {
                    it.copy(phase = UpdatePhase.ERROR, message = verifyError, errorKind = UpdateErrorKind.DOWNLOAD)
                }
                return@launch
            }
            pendingApk = file
            installApk(file)
        }
    }

    private fun installApk(file: File) {
        if (!canInstallPackages()) {
            _state.update {
                it.copy(
                    visible = true,
                    phase = UpdatePhase.NEEDS_PERMISSION,
                    message = "Permita \"Instalar apps desconhecidos\" para o Camera e volte para concluir a atualização.",
                    errorKind = null
                )
            }
            openUnknownSourcesSettings()
            return
        }
        if (!file.isFile) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.ERROR,
                    message = "Arquivo de atualização não encontrado",
                    errorKind = UpdateErrorKind.INSTALL
                )
            }
            return
        }
        val uri = runCatching {
            FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        }.getOrNull()
        if (uri == null) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.ERROR,
                    message = "Não foi possível preparar o instalador",
                    errorKind = UpdateErrorKind.INSTALL
                )
            }
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { app.startActivity(intent) }.isSuccess
        if (launched) {
            _state.update {
                it.copy(
                    visible = true,
                    phase = UpdatePhase.INSTALLING,
                    message = "Confirme a instalação na tela do sistema.",
                    errorKind = null
                )
            }
        } else {
            _state.update {
                it.copy(
                    phase = UpdatePhase.ERROR,
                    message = "Não foi possível abrir o instalador",
                    errorKind = UpdateErrorKind.INSTALL
                )
            }
        }
    }

    fun requestInstallPermission() {
        val cur = _state.value
        val info = cur.info ?: return
        if (canInstallPackages()) {
            val file = pendingApk?.takeIf { it.isFile } ?: downloader.apkFile()
            installApk(file)
        } else {
            openUnknownSourcesSettings()
        }
    }

    fun retry() {
        when (_state.value.errorKind) {
            UpdateErrorKind.CHECK -> checkManually()
            UpdateErrorKind.DOWNLOAD, UpdateErrorKind.INSTALL, null -> startUpdate()
        }
    }

    fun dismiss() {
        val cur = _state.value
        if (!cur.dismissible) return
        if (cur.phase == UpdatePhase.AVAILABLE) {
            cur.info?.let { prefs.edit().putInt(KEY_DISMISSED, it.versionCode).apply() }
        }
        _state.update {
            it.copy(
                visible = false,
                phase = UpdatePhase.IDLE,
                info = null,
                message = null,
                errorKind = null,
                progress = null
            )
        }
    }

    fun onHostResume() {
        val cur = _state.value
        val info = cur.info
        val installed = installedVersionCode()
        if (installed > BuildConfig.VERSION_CODE || (info != null && installed >= info.versionCode)) {
            cleanupPending()
            _state.value = UpdateUiState()
            return
        }
        if (cur.phase == UpdatePhase.NEEDS_PERMISSION && info != null) {
            if (canInstallPackages()) {
                val file = pendingApk?.takeIf { it.isFile } ?: downloader.apkFile()
                if (file.isFile) {
                    installApk(file)
                } else {
                    _state.update { it.copy(phase = UpdatePhase.AVAILABLE, message = null) }
                }
            }
        } else if (cur.phase == UpdatePhase.INSTALLING && info != null) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.AVAILABLE,
                    message = "Instalação cancelada. Toque em Atualizar para tentar novamente."
                )
            }
        }
        checkAutomatically()
    }

    private fun cleanupPending() {
        pendingApk?.let { runCatching { it.delete() } }
        pendingApk = null
        runCatching { downloader.apkFile().delete() }
    }

    private fun canInstallPackages(): Boolean = app.packageManager.canRequestPackageInstalls()

    private fun openUnknownSourcesSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${app.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        runCatching { app.startActivity(intent) }.onFailure {
            _state.update { state ->
                state.copy(message = "Abra Configurações do Android > Apps > Camera > Instalar apps desconhecidos.")
            }
        }
    }

    private fun installedVersionCode(): Int {
        val pm = app.packageManager
        return runCatching {
            val info = pm.getPackageInfo(app.packageName, 0)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                info.versionCode
            }
        }.getOrDefault(BuildConfig.VERSION_CODE)
    }

    private companion object {
        const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val KEY_LAST_CHECK = "update_last_check_ms"
        const val KEY_DISMISSED = "update_dismissed_version"
    }
}
