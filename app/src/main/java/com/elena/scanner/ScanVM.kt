package com.elena.scanner

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ScanVM(app: Application) : AndroidViewModel(app) {
    var device by mutableStateOf<DeviceInfo?>(null)
    var apps by mutableStateOf<List<AppRow>>(emptyList())
    var junk by mutableStateOf<JunkResult?>(null)
    var scanningApps by mutableStateOf(false)
    var scanningJunk by mutableStateOf(false)
    var junkProgress by mutableStateOf("")
    var error by mutableStateOf("")
    var permTick by mutableIntStateOf(0)

    var update by mutableStateOf<UpdateInfo?>(null)
    var updateMsg by mutableStateOf("")
    var updateBusy by mutableStateOf(false)
    var updateProgress by mutableIntStateOf(0)

    @Volatile
    private var cancelJunk = false

    fun scanApps() {
        if (scanningApps) return
        scanningApps = true
        error = ""
        viewModelScope.launch(Dispatchers.Default) {
            var res: Pair<List<AppRow>, DeviceInfo>? = null
            var err = ""
            try {
                res = Scanner.scanApps(getApplication<Application>())
            } catch (t: Throwable) {
                err = "App scan failed: ${t.message}"
            }
            withContext(Dispatchers.Main) {
                res?.let { apps = it.first; device = it.second }
                if (err.isNotEmpty()) error = err
                scanningApps = false
            }
        }
    }

    fun scanJunk() {
        if (scanningJunk) return
        if (!Scanner.hasStorageAccess(getApplication<Application>())) {
            error = "Grant 'All files access' first (Overview tab)."
            return
        }
        scanningJunk = true
        cancelJunk = false
        junkProgress = "Starting..."
        viewModelScope.launch(Dispatchers.Default) {
            var res: JunkResult? = null
            var err = ""
            try {
                res = Scanner.scanJunk(
                    onProgress = { n, path ->
                        junkProgress = "$n files... $path"
                    },
                    isCancelled = { cancelJunk }
                )
            } catch (t: Throwable) {
                err = "File scan failed: ${t.message}"
            }
            withContext(Dispatchers.Main) {
                res?.let { junk = it }
                if (err.isNotEmpty()) error = err
                scanningJunk = false
            }
        }
    }

    fun stopJunk() {
        cancelJunk = true
    }

    fun scanAll() {
        scanApps()
        if (Scanner.hasStorageAccess(getApplication<Application>())) scanJunk()
    }

    fun checkUpdate() {
        if (updateBusy) return
        updateBusy = true
        updateMsg = "Checking GitHub..."
        viewModelScope.launch(Dispatchers.IO) {
            var info: UpdateInfo? = null
            var msg = ""
            try {
                info = Updater.check()
                msg = if (info.isNewer) "New version available: ${info.tag}" else "You have the latest version (${BuildConfig.VERSION_NAME})."
            } catch (t: Throwable) {
                msg = "Could not check: ${t.message}"
            }
            withContext(Dispatchers.Main) {
                update = info
                updateMsg = msg
                updateBusy = false
            }
        }
    }

    fun downloadAndInstall() {
        val info = update ?: return
        if (updateBusy) return
        updateBusy = true
        updateProgress = 0
        updateMsg = "Downloading..."
        viewModelScope.launch(Dispatchers.IO) {
            var msg = ""
            try {
                val f = Updater.download(getApplication<Application>(), info.apkUrl) { p ->
                    updateProgress = p
                }
                val ok = withContext(Dispatchers.Main) { Updater.install(getApplication<Application>(), f) }
                msg = if (ok) "Opening installer..." else "Allow 'Install unknown apps' for ElenaScanner, then tap Install again."
            } catch (t: Throwable) {
                msg = "Update failed: ${t.message}"
            }
            withContext(Dispatchers.Main) {
                updateMsg = msg
                updateBusy = false
            }
        }
    }
}
