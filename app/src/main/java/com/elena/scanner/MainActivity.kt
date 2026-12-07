package com.elena.scanner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings as SettingsIcon
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Teal = Color(0xFF4FD1C5)
private val Orange = Color(0xFFF6AD55)
private val Red = Color(0xFFFC8181)
private val Bg = Color(0xFF0F1B2D)
private val Surf = Color(0xFF17283F)
private val Dim = Color(0xFF9FB3C8)

class MainActivity : ComponentActivity() {
    private var vmRef: ScanVM? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Teal, onPrimary = Color(0xFF05201D),
                    background = Bg, surface = Surf, onSurface = Color(0xFFE6EEF7),
                    onBackground = Color(0xFFE6EEF7), secondary = Orange
                )
            ) {
                val vm: ScanVM = viewModel()
                vmRef = vm
                LaunchedEffect(Unit) {
                    vm.refreshMode()
                    vm.scanApps()
                    vm.checkUpdate()
                }
                AppRoot(vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vmRef?.let { it.permTick = it.permTick + 1; it.refreshMode() }
    }
}

private enum class Tab(val title: String, val icon: ImageVector) {
    Overview("Overview", Icons.Default.Home),
    Startup("Startup", Icons.Default.SettingsIcon),
    Heat("Heat", Icons.Default.Warning),
    Junk("Junk", Icons.Default.Delete),
    Share("Share", Icons.Default.Share)
}

@Composable
private fun AppRoot(vm: ScanVM) {
    var tab by remember { mutableIntStateOf(0) }
    val toastCtx = LocalContext.current
    LaunchedEffect(vm.message) {
        if (vm.message.isNotEmpty()) {
            Toast.makeText(toastCtx, vm.message, Toast.LENGTH_LONG).show()
            vm.message = ""
        }
    }
    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Surf) {
                Tab.values().forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = t.title) },
                        label = { Text(t.title, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(Bg).statusBarsPadding()) {
            when (Tab.values()[tab]) {
                Tab.Overview -> OverviewScreen(vm)
                Tab.Startup -> StartupScreen(vm)
                Tab.Heat -> HeatScreen(vm)
                Tab.Junk -> JunkScreen(vm)
                Tab.Share -> ShareScreen(vm)
            }
        }
    }
}

// ---------- shared bits ----------

@Composable
private fun Title(text: String, sub: String? = null) {
    Column(Modifier.padding(bottom = 4.dp)) {
        Text(text, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
        if (sub != null) Text(sub, fontSize = 13.sp, color = Dim)
    }
}

@Composable
private fun Section(text: String) {
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Teal, modifier = Modifier.padding(top = 10.dp))
}

@Composable
private fun Box2(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Surf),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) { Column(Modifier.padding(12.dp)) { content() } }
}

@Composable
private fun Pill(text: String, color: Color) {
    Text(
        text, color = Color(0xFF0F1B2D), fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.background(color, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

private fun sevColor(s: Severity) = when (s) {
    Severity.HIGH -> Red
    Severity.WARN -> Orange
    Severity.INFO -> Teal
}

@Composable
private fun FindingCard(f: Finding) {
    Box2 {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(f.severity.name, sevColor(f.severity))
            Spacer(Modifier.padding(4.dp))
            Text(f.title, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Text(f.detail, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun openAppSettings(ctx: Context, pkg: String) {
    try {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Throwable) {
    }
}

@Composable
private fun AppCard(a: AppRow, onToggle: ((Boolean) -> Unit)? = null, busy: Boolean = false) {
    val ctx = LocalContext.current
    Box2 {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(a.label, fontWeight = FontWeight.SemiBold, color = Color.White)
                Text(a.pkg, fontSize = 11.sp, color = Dim)
            }
            Pill("score ${a.score}", if (a.score >= 50) Red else if (a.score >= 25) Orange else Teal)
        }
        if (onToggle != null && a.bootClasses.isNotEmpty() && !a.isSystem) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Text(
                    if (a.bootBlocked) "Start at boot: BLOCKED" else "Start at boot: allowed",
                    color = if (a.bootBlocked) Teal else Orange, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = !a.bootBlocked, enabled = !busy, onCheckedChange = { onToggle(it) })
            }
        }
        a.reasons.forEach { Text("• $it", fontSize = 12.sp, color = Color(0xFFD0DCE8), modifier = Modifier.padding(top = 2.dp)) }
        if (a.totalBytes > 0) Text(
            "Size ${fmtBytes(a.totalBytes)} (cache ${fmtBytes(a.cacheBytes)})",
            fontSize = 11.sp, color = Dim, modifier = Modifier.padding(top = 2.dp)
        )
        OutlinedButton(onClick = { openAppSettings(ctx, a.pkg) }, modifier = Modifier.padding(top = 6.dp)) {
            Text("Open app settings (stop / disable / clear cache)", fontSize = 12.sp)
        }
    }
}

// ---------- Overview ----------

@Composable
private fun OverviewScreen(vm: ScanVM) {
    val ctx = LocalContext.current
    val tick = vm.permTick
    val usage = remember(tick) { Scanner.hasUsageAccess(ctx) }
    val storage = remember(tick) { Scanner.hasStorageAccess(ctx) }
    val d = vm.device
    val findings = remember(vm.device, vm.apps, vm.junk) { Report.findings(vm.device, vm.apps, vm.junk) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item { Title("ElenaScanner", "Finds why your phone boots slowly, runs hot and fills up") }

        item {
            Box2 {
                Button(
                    onClick = { vm.boost() },
                    enabled = !vm.boostRunning && !vm.scanningApps,
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) { Text(if (vm.boostRunning) "Boosting..." else "BOOST — free RAM & cache", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                if (vm.boostRunning) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                if (vm.boostResult.isNotEmpty()) Text(vm.boostResult, color = Color(0xFFD0DCE8), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }

        item {
            Box2 {
                val modeText = when (vm.shellMode) {
                    Shell.Mode.SHIZUKU -> "ON (Shizuku)"
                    Shell.Mode.ROOT -> "ON (root)"
                    Shell.Mode.NONE -> "OFF"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Control access", fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text("Needed to block apps from starting at boot and to clear other apps' cache", fontSize = 11.sp, color = Dim)
                    }
                    Pill(modeText, if (vm.shellMode == Shell.Mode.NONE) Orange else Teal)
                }
                if (vm.shellMode == Shell.Mode.NONE) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Button(onClick = { vm.requestShizuku() }) { Text("Use Shizuku", fontSize = 12.sp) }
                    OutlinedButton(onClick = { vm.tryRoot() }) { Text("Try root", fontSize = 12.sp) }
                }
            }
        }

        item {
            Box2 {
                Text("Step 1 — permissions", fontWeight = FontWeight.SemiBold, color = Color.White)
                Text(
                    "Android hides this data unless you allow it. Nothing leaves your phone unless you press Share.",
                    fontSize = 12.sp, color = Dim
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Usage access", color = Color.White)
                        Text("Background activity, boot activity, app sizes", fontSize = 11.sp, color = Dim)
                    }
                    if (usage) Pill("ON", Teal) else Button(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text("Allow") }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("All files access", color = Color.White)
                        Text("Junk, large and duplicate file scan", fontSize = 11.sp, color = Dim)
                    }
                    if (storage) Pill("ON", Teal) else Button(onClick = {
                        if (Build.VERSION.SDK_INT >= 30) {
                            try {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } catch (_: Throwable) {
                                ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        } else {
                            (ctx as? ComponentActivity)?.requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), 1)
                        }
                    }) { Text("Allow") }
                }
            }
        }

        item {
            Button(onClick = { vm.scanAll() }, enabled = !vm.scanningApps && !vm.scanningJunk, modifier = Modifier.fillMaxWidth()) {
                Text(if (vm.scanningApps || vm.scanningJunk) "Scanning..." else "Step 2 — Scan everything")
            }
            if (vm.scanningApps || vm.scanningJunk) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
            if (vm.error.isNotEmpty()) Text(vm.error, color = Red, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }

        if (d != null) item {
            Box2 {
                Text(d.model, fontWeight = FontWeight.SemiBold, color = Color.White)
                Text("${d.androidVersion} • up ${fmtDuration(d.uptimeMs)}", fontSize = 12.sp, color = Dim)
                Spacer(Modifier.height(6.dp))
                Text("RAM free ${fmtBytes(d.ramAvail)} / ${fmtBytes(d.ramTotal)}", color = Color.White, fontSize = 13.sp)
                Text("Storage free ${fmtBytes(d.storageFree)} / ${fmtBytes(d.storageTotal)}", color = Color.White, fontSize = 13.sp)
                Text("Battery ${d.batteryPct}% • ${d.batteryTempC} °C", color = Color.White, fontSize = 13.sp)
                Text("Apps: ${d.userApps} user, ${d.systemApps} system", color = Color.White, fontSize = 13.sp)
            }
        }

        item { Section("Findings") }
        items(findings) { FindingCard(it) }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

// ---------- Startup ----------

@Composable
private fun StartupScreen(vm: ScanVM) {
    var showSystem by remember { mutableStateOf(false) }
    var onlyBoot by remember { mutableStateOf(true) }
    val list = vm.apps.filter { (showSystem || !it.isSystem) && (!onlyBoot || it.bootReceiver || it.startedAfterBoot) }
        .filter { it.score > 0 || it.bootBlocked }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Title("Slow startup", "Apps that launch at boot and compete for CPU, RAM and storage")
        }
        item {
            val d = vm.device
            if (d != null) Box2 {
                val df = SimpleDateFormat("EEE d MMM, HH:mm", Locale.US)
                Text("Last boot: ${df.format(Date(d.bootTimeMs))}", color = Color.White)
                Text("${vm.apps.count { it.bootReceiver && !it.bootBlocked && !it.isSystem }} user apps start at boot, ${vm.apps.count { it.bootBlocked }} blocked by you.", color = Dim, fontSize = 13.sp)
                if (!Scanner.hasUsageAccess(LocalContext.current))
                    Text("Allow Usage access (Overview tab) to also see which apps were really active right after boot.", color = Orange, fontSize = 12.sp)
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Only boot-related", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = onlyBoot, onCheckedChange = { onlyBoot = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Show system apps", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = showSystem, onCheckedChange = { showSystem = it })
            }
        }
        if (vm.scanningApps) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        items(list.take(80), key = { it.pkg }) { a ->
            AppCard(a, onToggle = { allowed -> vm.setStartupAllowed(a, allowed) }, busy = vm.busyPkg != null)
        }
        if (list.isEmpty() && !vm.scanningApps) item { Text("Nothing to show yet. Run a scan from the Overview tab.", color = Dim) }
    }
}

// ---------- Heat ----------

@Composable
private fun HeatScreen(vm: ScanVM) {
    val d = vm.device
    val suspects = vm.apps.filter { !it.isSystem && (it.fgServiceMs24h > 0 || it.fgServiceRunningNow || it.unrestricted || it.accessibility || it.notifListener) }
        .sortedByDescending { it.score }
    val screenTop = vm.apps.filter { it.fgUsedMs24h > 0 }.sortedByDescending { it.fgUsedMs24h }.take(5)

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item { Title("Heat & background apps", "Why the phone is warm even after you closed everything") }
        if (d != null) item {
            Box2 {
                val c = if (d.batteryTempC >= 43) Red else if (d.batteryTempC >= 38) Orange else Teal
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${d.batteryTempC} °C", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = c, modifier = Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Battery ${d.batteryPct}%${if (d.charging) " ⚡" else ""}", color = Color.White, fontSize = 13.sp)
                        Text("Thermal: ${Report.thermalName(d.thermalStatus)}", color = Dim, fontSize = 13.sp)
                    }
                }
                if (d.thermalZones.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    d.thermalZones.take(14).forEach {
                        Text("${it.first}: ${"%.1f".format(it.second)} °C", fontSize = 12.sp, color = Dim, fontFamily = FontFamily.Monospace)
                    }
                } else Text("Per-sensor temperatures are not readable on this phone.", fontSize = 12.sp, color = Dim)
            }
        }
        item {
            OutlinedButton(onClick = { vm.scanApps() }, enabled = !vm.scanningApps) { Text("Refresh now") }
        }
        item { Section("Apps that keep working in the background") }
        if (suspects.isEmpty()) item {
            Text(
                if (Scanner.hasUsageAccess(LocalContext.current)) "No heavy background app found." else "Allow Usage access on the Overview tab to detect background services.",
                color = Dim
            )
        }
        items(suspects.take(40), key = { it.pkg }) { AppCard(it) }
        if (screenTop.isNotEmpty()) {
            item { Section("Most used on screen (last 24h)") }
            items(screenTop, key = { "s" + it.pkg }) {
                Box2 { Text("${it.label} — ${fmtDuration(it.fgUsedMs24h)}", color = Color.White) }
            }
        }
        item {
            Box2 {
                Text("What to do", fontWeight = FontWeight.SemiBold, color = Color.White)
                Text(
                    "• Open an app's settings → Battery → set to Restricted.\n" +
                        "• Disable accessibility/notification access you don't need.\n" +
                        "• Force stop apps with a running foreground service, or uninstall them.\n" +
                        "• Heat while charging + using the phone is normal; heat while idle is not.",
                    color = Dim, fontSize = 13.sp
                )
            }
        }
    }
}

// ---------- Junk ----------

@Composable
private fun FileLine(f: FileItem) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(f.path.removePrefix("/storage/emulated/0/"), color = Color(0xFFD0DCE8), fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text(fmtBytes(f.size), color = Orange, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun JunkSection(title: String, items: List<FileItem>, extra: String = "") {
    if (items.isEmpty()) return
    Box2 {
        Text(title, fontWeight = FontWeight.SemiBold, color = Color.White)
        if (extra.isNotEmpty()) Text(extra, color = Dim, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        items.take(15).forEach { FileLine(it) }
        if (items.size > 15) Text("+ ${items.size - 15} more in the report", color = Dim, fontSize = 11.sp)
    }
}

@Composable
private fun JunkScreen(vm: ScanVM) {
    val ctx = LocalContext.current
    val j = vm.junk
    val storage = Scanner.hasStorageAccess(ctx)
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item { Title("Junk & big files", "Temp files, caches, leftover installers, duplicates, huge files") }
        item {
            if (!storage) Text("Allow 'All files access' on the Overview tab first.", color = Orange)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.scanJunk() }, enabled = !vm.scanningJunk && storage) {
                    Text(if (vm.scanningJunk) "Scanning..." else "Scan files")
                }
                if (vm.scanningJunk) OutlinedButton(onClick = { vm.stopJunk() }) { Text("Stop") }
            }
            if (vm.scanningJunk) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                Text(vm.junkProgress, fontSize = 11.sp, color = Dim, maxLines = 2)
            }
            if (vm.error.isNotEmpty()) Text(vm.error, color = Red, fontSize = 12.sp)
        }
        if (j != null) {
            item {
                Box2 {
                    Text("Scanned ${j.scannedFiles} files (${fmtBytes(j.scannedBytes)}) in ${j.durationMs / 1000}s", color = Color.White, fontSize = 13.sp)
                    Text("Temp/log/backup files: ${fmtBytes(j.junkFilesBytes)}", color = Dim, fontSize = 13.sp)
                    Text("Cache/thumbnail folders: ${fmtBytes(j.junkDirs.sumOf { it.size })}", color = Dim, fontSize = 13.sp)
                    Text("Likely duplicate waste: ${fmtBytes(j.dupWaste)}", color = Dim, fontSize = 13.sp)
                    Text("Leftover APKs: ${fmtBytes(j.apkLeft.sumOf { it.size })}", color = Dim, fontSize = 13.sp)
                    Text("Empty folders: ${j.emptyDirs}", color = Dim, fontSize = 13.sp)
                    if (j.timedOut) Text("Time limit reached — result is partial.", color = Orange, fontSize = 12.sp)
                }
            }
            item { JunkSection("Biggest folders", j.topFolders) }
            item { JunkSection("Cache / thumbnail / temp folders", j.junkDirs) }
            item { JunkSection("Largest files (50 MB+)", j.large) }
            item { JunkSection("Temp / log / backup files", j.junkFiles) }
            item { JunkSection("Leftover APK installers", j.apkLeft) }
            item {
                if (j.dupGroups.isNotEmpty()) Box2 {
                    Text("Likely duplicates", fontWeight = FontWeight.SemiBold, color = Color.White)
                    Spacer(Modifier.height(4.dp))
                    j.dupGroups.take(8).forEach { g ->
                        Text("${fmtBytes(g[0].size)} × ${g.size}", color = Orange, fontSize = 12.sp)
                        g.take(3).forEach { Text(it.path.removePrefix("/storage/emulated/0/"), color = Color(0xFFD0DCE8), fontSize = 10.sp) }
                    }
                }
            }
        }
        val cacheApps = vm.apps.filter { it.cacheBytes > 20L * 1024 * 1024 }.sortedByDescending { it.cacheBytes }.take(15)
        if (cacheApps.isNotEmpty()) {
            item { Section("Biggest app caches") }
            items(cacheApps, key = { "c" + it.pkg }) {
                Box2 {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${it.label} — cache ${fmtBytes(it.cacheBytes)}", color = Color.White, modifier = Modifier.weight(1f), fontSize = 13.sp)
                        OutlinedButton(onClick = { openAppSettings(ctx, it.pkg) }) { Text("Open", fontSize = 12.sp) }
                    }
                }
            }
        }
        item {
            Text("ElenaScanner only reads files. It never deletes anything — you decide what to remove.", color = Dim, fontSize = 12.sp)
        }
    }
}

// ---------- Share & update ----------

private fun buildReport(vm: ScanVM, ctx: Context): String =
    Report.build(vm.device, vm.apps, vm.junk, Scanner.hasUsageAccess(ctx), Scanner.hasStorageAccess(ctx))

private fun shareText(ctx: Context, text: String) {
    val t = if (text.length > 150_000) text.take(150_000) + "\n...[cut, use Share as file for the full report]" else text
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t)
    ctx.startActivity(Intent.createChooser(i, "Share report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun shareFile(ctx: Context, text: String) {
    val dir = File(ctx.cacheDir, "reports").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val name = "ElenaScanner-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".txt"
    val f = File(dir, name)
    f.writeText(text)
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
    val i = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, "Share report file").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun ShareScreen(vm: ScanVM) {
    val ctx = LocalContext.current
    val report = remember(vm.device, vm.apps, vm.junk, vm.permTick) { buildReport(vm, ctx) }
    val up = vm.update

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item { Title("Share with Elena", "Send the full report so Elena can analyse it") }
        item {
            Button(onClick = { shareFile(ctx, report) }, modifier = Modifier.fillMaxWidth()) { Text("Share report as file") }
            OutlinedButton(onClick = { shareText(ctx, report) }, modifier = Modifier.fillMaxWidth()) { Text("Share report as text") }
            OutlinedButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ElenaScanner report", report))
                Toast.makeText(ctx, "Report copied", Toast.LENGTH_SHORT).show()
            }, modifier = Modifier.fillMaxWidth()) { Text("Copy report") }
            Text(
                "Tip: run the scans first (Overview), then share. Open the Elena chat and paste/attach the report.",
                color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
            )
        }
        item {
            Box2 {
                Text("Preview", fontWeight = FontWeight.SemiBold, color = Color.White)
                Text(report.take(2500), fontSize = 10.sp, color = Dim, fontFamily = FontFamily.Monospace)
                if (report.length > 2500) Text("... (${report.length} characters in total)", fontSize = 10.sp, color = Dim)
            }
        }

        item { Section("Update ElenaScanner") }
        item {
            Box2 {
                Text("Installed: ${BuildConfig.VERSION_NAME}", color = Color.White)
                if (up != null) Text("Latest: ${up.tag}", color = if (up.isNewer) Orange else Teal)
                if (vm.updateMsg.isNotEmpty()) Text(vm.updateMsg, color = Dim, fontSize = 13.sp)
                if (vm.updateBusy && vm.updateProgress > 0)
                    LinearProgressIndicator(progress = { vm.updateProgress / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = { vm.checkUpdate() }, enabled = !vm.updateBusy) { Text("Check for update") }
                    if (up != null && up.isNewer) Button(onClick = { vm.downloadAndInstall() }, enabled = !vm.updateBusy) { Text("Update now") }
                }
                if (up != null && up.isNewer && up.notes.isNotBlank())
                    Text(up.notes.take(400), color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(6.dp))
                Text("Direct APK link (works in any file manager or browser):", color = Dim, fontSize = 11.sp)
                Text(Updater.DIRECT_LINK, color = Teal, fontSize = 11.sp)
                OutlinedButton(onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("APK link", Updater.DIRECT_LINK))
                    Toast.makeText(ctx, "Link copied", Toast.LENGTH_SHORT).show()
                }) { Text("Copy link", fontSize = 12.sp) }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}
