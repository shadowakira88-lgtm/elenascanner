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
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var vmRef: ScanVM? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = C.Accent, onPrimary = C.OnAccent,
                    background = C.Bg, surface = C.Card, onSurface = C.Text,
                    onBackground = C.Text, secondary = C.Warm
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

private enum class Tab(val title: String, @DrawableRes val icon: Int) {
    Overview("Overview", R.drawable.ic_gauge),
    Startup("Startup", R.drawable.ic_power),
    Heat("Heat", R.drawable.ic_thermometer),
    Junk("Junk", R.drawable.ic_hard_drive),
    Share("Share", R.drawable.ic_share)
}

@Composable
internal fun AppRoot(vm: ScanVM) {
    var tab by remember { mutableIntStateOf(0) }
    val toastCtx = LocalContext.current
    LaunchedEffect(vm.message) {
        if (vm.message.isNotEmpty()) {
            Toast.makeText(toastCtx, vm.message, Toast.LENGTH_LONG).show()
            vm.message = ""
        }
    }
    Scaffold(
        containerColor = C.Bg,
        bottomBar = {
            Column(Modifier.background(C.Deep).navigationBarsPadding()) {
                HorizontalDivider(thickness = 1.dp, color = C.Line)
                Row(Modifier.fillMaxWidth()) {
                    Tab.values().forEachIndexed { i, t ->
                        val on = tab == i
                        Column(
                            Modifier.weight(1f)
                                .selectable(selected = on, role = Role.Tab, onClick = { tab = i })
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                painterResource(t.icon), contentDescription = null,
                                tint = if (on) C.Accent else C.Muted, modifier = Modifier.size(24.dp)
                            )
                            Text(t.title, style = S.Tab, color = if (on) C.Text else C.Muted, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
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
private fun ScreenList(content: LazyListScope.() -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        modifier = Modifier.fillMaxSize(),
        content = content
    )
}

@Composable
private fun FindingRow(f: Finding) {
    val dot = when (f.severity) {
        Severity.HIGH -> C.Hot
        Severity.WARN -> C.Warm
        Severity.INFO -> C.Muted
    }
    Row(Modifier.fillMaxWidth().hairline().padding(vertical = 12.dp)) {
        Box(Modifier.padding(top = 6.dp, end = 12.dp).size(8.dp).background(dot, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(f.title, style = S.Head)
            Text(caption(f.detail), style = S.Body)
        }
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

private fun startupSummary(a: AppRow): String {
    if (a.bootBlocked) return "Blocked by you"
    val parts = ArrayList<String>()
    if (a.bootReceiver) parts.add("starts at boot")
    if (a.fgServiceRunningNow) parts.add("running now")
    if (a.startedAfterBoot) parts.add("active in first 10 min")
    return summary(parts, a)
}

private fun heatSummary(a: AppRow): String {
    val parts = ArrayList<String>()
    if (a.fgServiceRunningNow) parts.add("running now")
    if (a.fgServiceMs24h > 0) parts.add("${fmtDuration(a.fgServiceMs24h)} in background, last 24h")
    if (a.unrestricted) parts.add("no battery limit")
    if (a.accessibility) parts.add("accessibility service")
    if (a.notifListener) parts.add("reads notifications")
    return summary(parts, a)
}

private fun summary(parts: List<String>, a: AppRow): String =
    if (parts.isEmpty()) a.reasons.firstOrNull() ?: a.pkg
    else parts.take(2).joinToString(", ").replaceFirstChar { it.uppercase() }

/** One line per app. Tapping it opens the reasons, size and the settings button. */
@Composable
private fun AppLine(a: AppRow, summary: String, onToggle: ((Boolean) -> Unit)? = null, busy: Boolean = false) {
    val ctx = LocalContext.current
    var open by remember(a.pkg) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().hairline()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f)
                    .clickable(onClickLabel = if (open) "Hide details" else "Show details") { open = !open }
                    .padding(top = 12.dp, bottom = 12.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${a.score}", style = S.Figure, textAlign = TextAlign.End, maxLines = 1,
                    color = if (a.score >= 50) C.Hot else if (a.score >= 25) C.Warm else C.Text2,
                    modifier = Modifier.widthIn(min = 36.dp)
                )
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(a.label, style = S.Head, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(summary, style = S.Body, maxLines = if (open) 4 else 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (onToggle != null && a.bootClasses.isNotEmpty() && !a.isSystem)
                BootSwitch(checked = !a.bootBlocked, enabled = !busy, onChange = onToggle)
        }
        if (open) Column(Modifier.fillMaxWidth().padding(start = 52.dp, bottom = 16.dp)) {
            a.reasons.forEach { Text(it, style = S.Body, color = C.Text) }
            if (a.totalBytes > 0)
                Text("${fmtBytes(a.totalBytes)} in total, ${fmtBytes(a.cacheBytes)} of it cache", style = S.Body)
            Text(a.pkg, style = S.Axis, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            QuietButton("Open app settings", { openAppSettings(ctx, a.pkg) }, small = true)
        }
    }
}

@Composable
private fun SmallReading(label: String, free: Long, total: Long, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = S.Body)
        Text(
            buildAnnotatedString {
                append(fmtBytes(free))
                withStyle(SpanStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, color = C.Text2)) { append(" of ${fmtBytes(total)}") }
            },
            style = S.Figure, fontSize = 16.sp, modifier = Modifier.padding(bottom = 8.dp)
        )
        Ruler(free.toFloat() / total.coerceAtLeast(1), height = 8.dp)
    }
}

// ---------- Overview ----------

private fun requestAllFiles(ctx: Context) {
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
}

@Composable
private fun Allowed(text: String = "Allowed") = Text(text, style = S.Body, color = C.Accent)

@Composable
private fun OverviewScreen(vm: ScanVM) {
    val ctx = LocalContext.current
    val tick = vm.permTick
    val usage = remember(tick) { Scanner.hasUsageAccess(ctx) }
    val storage = remember(tick) { Scanner.hasStorageAccess(ctx) }
    val d = vm.device
    val findings = remember(vm.device, vm.apps, vm.junk) { Report.findings(vm.device, vm.apps, vm.junk) }
    val scanning = vm.scanningApps || vm.scanningJunk
    var setup by remember { mutableStateOf(false) }

    ScreenList {
        item { ScreenHeader("Overview", if (d != null) "Up ${fmtDuration(d.uptimeMs)}" else "") }
        item {
            Panel {
                if (d == null) Text(if (vm.scanningApps) "Reading the phone" else "No reading yet", style = S.Body)
                else {
                    TemperatureReading(d.batteryTempC)
                    HorizontalDivider(Modifier.padding(top = 20.dp, bottom = 16.dp), thickness = 1.dp, color = C.Line)
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        SmallReading("RAM free", d.ramAvail, d.ramTotal, Modifier.weight(1f))
                        SmallReading("Storage free", d.storageFree, d.storageTotal, Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(if (scanning) "Scanning" else "Scan phone", { vm.scanAll() }, Modifier.weight(1.6f), enabled = !scanning)
                QuietButton(
                    if (vm.boostRunning) "Working" else "Free RAM", { vm.boost() }, Modifier.weight(1f),
                    enabled = !vm.boostRunning && !vm.scanningApps
                )
            }
            if (scanning || vm.boostRunning) Progress()
            if (vm.shellMode != Shell.Mode.NONE)
                Text("Free RAM also clears app caches while Startup control is on", style = S.Body, modifier = Modifier.padding(top = 8.dp))
            if (vm.boostResult.isNotEmpty())
                Text(vm.boostResult, style = S.Body, color = C.Text, modifier = Modifier.padding(top = 12.dp))
            if (vm.error.isNotEmpty())
                Text(vm.error, style = S.Body, color = C.Hot, modifier = Modifier.padding(top = 8.dp))
        }

        if (d != null) {
            item { SectionHeader("Findings", "${findings.size}") }
            items(findings) { FindingRow(it) }
        }

        item { SectionHeader("Access") }
        item {
            ActionRow("Usage", "Background activity, boot activity and app sizes") {
                if (usage) Allowed() else QuietButton("Allow", {
                    ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, small = true)
            }
            ActionRow("All files", "Junk, large and duplicate files") {
                if (storage) Allowed() else QuietButton("Allow", { requestAllFiles(ctx) }, small = true)
            }
            ActionRow("Startup control", "Blocks apps at boot and clears other apps' cache, needs Shizuku or root") {
                when (vm.shellMode) {
                    Shell.Mode.SHIZUKU -> Allowed("On, Shizuku")
                    Shell.Mode.ROOT -> Allowed("On, root")
                    Shell.Mode.NONE -> QuietButton(if (setup) "Close" else "Set up", { setup = !setup }, small = true)
                }
            }
            if (setup && vm.shellMode == Shell.Mode.NONE)
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuietButton("Use Shizuku", { vm.requestShizuku() }, Modifier.weight(1f))
                    QuietButton("Try root", { vm.tryRoot() }, Modifier.weight(1f))
                }
            Text(
                "Android hides this data until you allow it. Scan results stay on the phone unless you share them.",
                style = S.Body, modifier = Modifier.padding(top = 12.dp)
            )
        }

        if (d != null) {
            item { SectionHeader("Phone") }
            item {
                ValueRow("Model", d.model)
                ValueRow("System", d.androidVersion)
                ValueRow("Battery", "${d.batteryPct}%" + if (d.charging) ", charging" else "")
                ValueRow("User apps", "${d.userApps}")
                ValueRow("System apps", "${d.systemApps}")
            }
        }
    }
}

// ---------- Startup ----------

@Composable
private fun Segments(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp).background(C.Card, RoundedCornerShape(10.dp)).padding(4.dp)) {
        options.forEachIndexed { i, t ->
            val on = i == selected
            Text(
                t, style = S.Body, fontSize = 14.sp, color = if (on) C.Text else C.Text2, textAlign = TextAlign.Center, maxLines = 1,
                modifier = Modifier.weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (on) C.Raised else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) })
                    .padding(vertical = 12.dp)
            )
        }
    }
}

@Composable
private fun StartupScreen(vm: ScanVM) {
    val ctx = LocalContext.current
    var filter by remember { mutableIntStateOf(0) }
    val d = vm.device
    val list = vm.apps.filter {
        when (filter) {
            0 -> !it.isSystem && (it.bootReceiver || it.startedAfterBoot)
            1 -> !it.isSystem
            else -> it.isSystem
        }
    }.filter { it.score > 0 || it.bootBlocked }
    val atBoot = vm.apps.count { it.bootReceiver && !it.bootBlocked && !it.isSystem }
    val blocked = vm.apps.count { it.bootBlocked }

    ScreenList {
        item {
            ScreenHeader("Startup", if (d != null) "Booted " + SimpleDateFormat("EEE HH:mm", Locale.US).format(Date(d.bootTimeMs)) else "")
        }
        if (d != null) item {
            Panel {
                Reading("Apps that start at boot", "$atBoot", state = if (blocked > 0) "$blocked blocked by you" else "")
                Ruler(atBoot.toFloat() / d.userApps.coerceAtLeast(1))
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text("0", style = S.Axis, modifier = Modifier.weight(1f))
                    Text("${d.userApps} apps", style = S.Axis)
                }
            }
        }
        item {
            Segments(listOf("Boot apps", "All apps", "System"), filter) { filter = it }
            if (vm.scanningApps) Progress()
            if (!Scanner.hasUsageAccess(ctx))
                Text("Allow Usage on the Overview tab to see which apps were active right after boot", style = S.Body, color = C.Warm, modifier = Modifier.padding(top = 12.dp))
        }
        item { SectionHeader("Highest score first", "${list.size}") }
        items(list.take(80), key = { it.pkg }) { a ->
            AppLine(a, startupSummary(a), onToggle = { allowed -> vm.setStartupAllowed(a, allowed) }, busy = vm.busyPkg != null)
        }
        item {
            Text(
                if (list.isEmpty() && !vm.scanningApps) "No apps here. Scan the phone from the Overview tab."
                else "Switch off to stop an app starting at boot. Tap an app for reasons, size and settings.",
                style = S.Body, modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}

// ---------- Heat ----------

@Composable
private fun HeatScreen(vm: ScanVM) {
    val ctx = LocalContext.current
    val d = vm.device
    val suspects = vm.apps.filter { !it.isSystem && (it.fgServiceMs24h > 0 || it.fgServiceRunningNow || it.unrestricted || it.accessibility || it.notifListener) }
        .sortedByDescending { it.score }
    val screenTop = vm.apps.filter { it.fgUsedMs24h > 0 }.sortedByDescending { it.fgUsedMs24h }.take(5)

    ScreenList {
        item { ScreenHeader("Heat", if (d != null) "Battery ${d.batteryPct}%" else "") }
        if (d != null) item {
            Panel {
                TemperatureReading(d.batteryTempC)
                HorizontalDivider(Modifier.padding(top = 20.dp, bottom = 16.dp), thickness = 1.dp, color = C.Line)
                Row {
                    Text("Slowed down by heat", style = S.Body, modifier = Modifier.weight(1f))
                    Text(Report.thermalName(d.thermalStatus), style = S.Value, color = if (d.thermalStatus >= 2) C.Hot else C.Text)
                }
                Row(Modifier.padding(top = 8.dp)) {
                    Text("Charging", style = S.Body, modifier = Modifier.weight(1f))
                    Text(if (d.charging) "Yes" else "No", style = S.Value)
                }
            }
        }
        item {
            QuietButton(if (vm.scanningApps) "Reading" else "Read again", { vm.scanApps() }, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = !vm.scanningApps)
            if (vm.scanningApps) Progress()
        }
        if (d != null) {
            item { SectionHeader("Sensors") }
            item {
                if (d.thermalZones.isEmpty())
                    Text("This phone does not let apps read its sensors", style = S.Body, modifier = Modifier.padding(top = 12.dp))
                else d.thermalZones.take(14).forEach { ValueRow(it.first, "%.1f °C".format(it.second)) }
            }
        }
        item { SectionHeader("Working in the background", if (suspects.isEmpty()) "" else "${suspects.size}") }
        if (suspects.isEmpty()) item {
            Text(
                if (Scanner.hasUsageAccess(ctx)) "No heavy background app found" else "Allow Usage on the Overview tab to detect background services",
                style = S.Body, modifier = Modifier.padding(top = 12.dp)
            )
        }
        items(suspects.take(40), key = { it.pkg }) { AppLine(it, heatSummary(it)) }
        if (screenTop.isNotEmpty()) {
            item { SectionHeader("Most used on screen", "Last 24h") }
            items(screenTop, key = { "s" + it.pkg }) { ValueRow(it.label, fmtDuration(it.fgUsedMs24h)) }
        }
        item { SectionHeader("What to do") }
        item {
            ActionRow("Restrict the app", "Open its settings, then Battery, then Restricted")
            ActionRow("Remove special access", "Turn off accessibility and notification access you do not need")
            ActionRow("Stop it", "Force stop or uninstall apps that are always running")
            ActionRow("Know what is normal", "Heat while charging and using the phone is normal, heat while idle is not")
        }
    }
}

// ---------- Junk ----------

@Composable
private fun FileRow(f: FileItem) {
    val path = f.path.removePrefix("/storage/emulated/0/")
    val folder = path.substringBeforeLast('/', "")
    Row(Modifier.fillMaxWidth().hairline().padding(vertical = 12.dp)) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(path.substringAfterLast('/'), style = S.Body, color = C.Text)
            if (folder.isNotEmpty()) Text(folder, style = S.Tab, color = C.Text2)
        }
        Text(fmtBytes(f.size), style = S.Value)
    }
}

@Composable
private fun FileSection(title: String, files: List<FileItem>) {
    if (files.isEmpty()) return
    var all by remember(files) { mutableStateOf(false) }
    val shown = files.take(if (all) 15 else 5)
    SectionHeader(title, "${files.size}")
    shown.forEach { FileRow(it) }
    val more = files.take(15).size - shown.size
    if (more > 0) QuietButton("Show $more more", { all = true }, Modifier.padding(top = 12.dp), small = true)
    else if (files.size > 15) Text("${files.size - 15} more in the report", style = S.Body, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun JunkScreen(vm: ScanVM) {
    val ctx = LocalContext.current
    val j = vm.junk
    val d = vm.device
    val storage = Scanner.hasStorageAccess(ctx)
    val cacheApps = vm.apps.filter { it.cacheBytes > 20L * 1024 * 1024 }.sortedByDescending { it.cacheBytes }.take(15)

    ScreenList {
        item { ScreenHeader("Junk") }
        if (d != null) item {
            Panel {
                val (n, u) = splitBytes(d.storageFree)
                Reading("Storage free", n, u)
                Ruler(d.storageFree.toFloat() / d.storageTotal.coerceAtLeast(1))
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text("0", style = S.Axis, modifier = Modifier.weight(1f))
                    Text(fmtBytes(d.storageTotal), style = S.Axis)
                }
            }
        }
        item {
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(if (vm.scanningJunk) "Scanning" else "Scan files", { vm.scanJunk() }, Modifier.weight(1.6f), enabled = !vm.scanningJunk && storage)
                if (vm.scanningJunk) QuietButton("Stop", { vm.stopJunk() }, Modifier.weight(1f))
            }
            if (!storage) Text("Allow All files on the Overview tab first", style = S.Body, color = C.Warm, modifier = Modifier.padding(top = 8.dp))
            if (vm.scanningJunk) {
                Progress()
                Text(vm.junkProgress, style = S.Axis, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            }
            if (vm.error.isNotEmpty()) Text(vm.error, style = S.Body, color = C.Hot, modifier = Modifier.padding(top = 8.dp))
            Text("This tab only reads files. You decide what to delete.", style = S.Body, modifier = Modifier.padding(top = 8.dp))
        }
        if (j != null) {
            item { SectionHeader("Found", "${j.scannedFiles} files, ${j.durationMs / 1000}s") }
            item {
                ValueRow("Scanned", fmtBytes(j.scannedBytes))
                ValueRow("Temp, log and backup files", fmtBytes(j.junkFilesBytes))
                ValueRow("Cache and thumbnail folders", fmtBytes(j.junkDirs.sumOf { it.size }))
                ValueRow("Likely duplicates", fmtBytes(j.dupWaste))
                ValueRow("Leftover APK installers", fmtBytes(j.apkLeft.sumOf { it.size }))
                ValueRow("Empty folders", "${j.emptyDirs}")
                if (j.timedOut) Text("Time limit reached, so this result is partial", style = S.Body, color = C.Warm, modifier = Modifier.padding(top = 12.dp))
            }
            item { FileSection("Biggest folders", j.topFolders) }
            item { FileSection("Cache, thumbnail and temp folders", j.junkDirs) }
            item { FileSection("Largest files, 50 MB and up", j.large) }
            item { FileSection("Temp, log and backup files", j.junkFiles) }
            item { FileSection("Leftover APK installers", j.apkLeft) }
            if (j.dupGroups.isNotEmpty()) {
                item { SectionHeader("Likely duplicates", "${j.dupGroups.size}") }
                items(j.dupGroups.take(8)) { g ->
                    Row(Modifier.fillMaxWidth().hairline().padding(vertical = 12.dp)) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            g.take(3).forEach { Text(it.path.removePrefix("/storage/emulated/0/"), style = S.Body, color = C.Text) }
                        }
                        Text("${fmtBytes(g[0].size)} × ${g.size}", style = S.Value)
                    }
                }
            }
        }
        if (cacheApps.isNotEmpty()) {
            item { SectionHeader("Biggest app caches") }
            items(cacheApps, key = { "c" + it.pkg }) {
                ActionRow(it.label, "${fmtBytes(it.cacheBytes)} of cache") {
                    QuietButton("Open", { openAppSettings(ctx, it.pkg) }, small = true)
                }
            }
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

    fun copy(label: String, text: String, done: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(ctx, done, Toast.LENGTH_SHORT).show()
    }

    ScreenList {
        item { ScreenHeader("Share") }
        item {
            Text("Send the full report to Elena. Scan the phone first so nothing is missing.", style = S.Body, modifier = Modifier.padding(bottom = 16.dp))
            PrimaryButton("Share as file", { shareFile(ctx, report) }, Modifier.fillMaxWidth())
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton("Share as text", { shareText(ctx, report) }, Modifier.weight(1f))
                QuietButton("Copy", { copy("ElenaScanner report", report, "Report copied") }, Modifier.weight(1f))
            }
        }
        item { SectionHeader("Preview", "${report.length} characters") }
        item {
            Text(report.take(2500), style = S.Axis, color = C.Text2, modifier = Modifier.padding(top = 12.dp))
        }
        item { SectionHeader("ElenaScanner") }
        item {
            ValueRow("Installed", BuildConfig.VERSION_NAME)
            if (up != null) ValueRow("Latest", up.tag, if (up.isNewer) C.Warm else C.Text)
            if (vm.updateMsg.isNotEmpty()) Text(caption(vm.updateMsg), style = S.Body, modifier = Modifier.padding(top = 12.dp))
            if (vm.updateBusy && vm.updateProgress > 0) Progress(vm.updateProgress / 100f)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (up != null && up.isNewer) PrimaryButton("Update now", { vm.downloadAndInstall() }, Modifier.weight(1f), enabled = !vm.updateBusy)
                QuietButton("Check for update", { vm.checkUpdate() }, Modifier.weight(1f), enabled = !vm.updateBusy)
            }
            if (up != null && up.isNewer && up.notes.isNotBlank())
                Text(up.notes.take(400), style = S.Body, modifier = Modifier.padding(top = 12.dp))
        }
        item { SectionHeader("Direct APK link") }
        item {
            Text(Updater.DIRECT_LINK, style = S.Axis, color = C.Text2, modifier = Modifier.padding(top = 12.dp, bottom = 12.dp))
            QuietButton("Copy link", { copy("APK link", Updater.DIRECT_LINK, "Link copied") }, small = true)
        }
    }
}
