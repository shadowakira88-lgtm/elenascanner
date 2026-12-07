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

    var shellMode by mutableStateOf(Shell.Mode.NONE)
    var message by mutableStateOf("")
    var busyPkg by mutableStateOf<String?>(null)
    var boostRunning by mutableStateOf(false)
    var boostResult by mutableStateOf("")

    @Volatile
    private var cancelJunk = false

    fun refreshMode() {
        viewModelScope.launch(Dispatchers.IO) {
            val m = Shell.mode()
            withContext(Dispatchers.Main) { shellMode = m }
        }
    }

    fun requestShizuku() {
        if (!Shell.shizukuRunning()) {
            message = "Shizuku is not running. Install Shizuku, start it (wireless debugging or root), then try again."
            return
        }
        Shell.requestShizuku()
    }

    fun tryRoot() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = Shell.tryRoot()
            withContext(Dispatchers.Main) {
                shellMode = Shell.mode()
                message = if (ok) "Root access OK." else "Root not available."
            }
        }
    }

    /** allowed=false blocks the app's boot receivers so it no longer auto-starts. */
    fun setStartupAllowed(row: AppRow, allowed: Boolean) {
        if (Shell.mode() == Shell.Mode.NONE) {
            message = "Turn on Control access (Overview tab: Shizuku or root) to switch startup on/off."
            return
        }
        if (busyPkg != null) return
        busyPkg = row.pkg
        viewModelScope.launch(Dispatchers.IO) {
            var msg = ""
            var blocked = row.bootBlocked
            try {
                val verb = if (allowed) "enable" else "disable"
                val cmd = row.bootClasses.joinToString("; ") { "pm $verb ${Shell.q(row.pkg + "/" + it)}" } +
                    (if (!allowed) "; am force-stop ${Shell.q(row.pkg)}" else "")
                Shell.run(cmd)
                blocked = Scanner.isBootBlocked(getApplication<Application>().packageManager, row.pkg, row.bootClasses)
                msg = if (!allowed && blocked) "${row.label}: will no longer start at boot."
                else if (allowed && !blocked) "${row.label}: allowed to start at boot."
                else "Android refused to change ${row.label} (protected app?)."
            } catch (t: Throwable) {
                msg = "Failed: ${t.message}"
            }
            withContext(Dispatchers.Main) {
                apps = apps.map { if (it.pkg == row.pkg) it.copy(bootBlocked = blocked) else it }
                message = msg
                busyPkg = null
            }
        }
    }

    fun boost() {
        if (boostRunning) return
        boostRunning = true
        boostResult = ""
        val list = apps
        viewModelScope.launch(Dispatchers.Default) {
            var r: String
            try {
                r = Boost.run(getApplication<Application>(), list)
            } catch (t: Throwable) {
                r = "Boost failed: ${t.message}"
            }
            withContext(Dispatchers.Main) {
                boostResult = r
                boostRunning = false
            }
            scanApps()
        }
    }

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
