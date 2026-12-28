package com.elena.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w412dp-h1700dp-xhdpi")
class Shots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val gb = 1024L * 1024 * 1024
    private val mb = 1024L * 1024

    private fun app(n: String, score: Int, boot: Boolean, blocked: Boolean, now: Boolean, fg: Long, cache: Long) = AppRow(
        "com.example.$n".lowercase(), "Contoh $n", false, boot, if (boot) listOf("a.B") else emptyList(), blocked, score > 40, score > 60,
        false, false, 12, 8, fg, 2, now, 5_400_000L * score / 40, 0, cache, 300 * mb, 200 * mb, score,
        listOf("Registered to start at boot", "Was active in the first 10 min after boot", "Foreground service ran 5h 10m in last 24h")
    )

    @Test fun shots() {
        val vm = ScanVM(rule.activity.application)
        vm.device = DeviceInfo("Contoh Armor Pad", "Android 14 (API 34)", 34, 1766614440000, 274_000_000, 7945 * mb, 1454 * mb, false, 228 * gb, 11 * gb,
            39.4f, 64, false, 1, listOf("battery" to 39.4f, "cpu-0-0" to 47.2f, "gpu" to 44.8f), 96, 312)
        vm.apps = listOf(app("Satu", 101, true, false, true, 18_600_000, 412 * mb), app("Dua dengan nama yang sangat panjang sekali", 47, true, false, false, 7_200_000, 98 * mb),
            app("Tiga", 22, true, true, false, 0, 40 * mb), app("Empat", 22, true, false, false, 0, 12 * mb))
        val f = { p: String, s: Long -> FileItem("/storage/emulated/0/$p", s, 0) }
        val files = (1..9).map { f("Download/Telegram/Telegram Video/VID_2026120$it.mp4", (900 - it * 70) * mb) }
        vm.junk = JunkResult(48210, 96 * gb, files, files.take(2), 212 * mb, listOf(f("Android/media/cache", 640 * mb)), listOf(f("Download/app-release.apk", 88 * mb)),
            listOf(listOf(files[0], files[1])), 830 * mb, 41, listOf(f("DCIM", 42 * gb), f("Download", 18 * gb)), 38000, false)
        vm.updateMsg = "You have the latest version (1.0.9)."
        rule.setContent { MaterialTheme(darkColorScheme(primary = C.Accent)) { AppRoot(vm) } }
        val dir = File("../shots").apply { mkdirs() }
        fun shot(n: String) {
            rule.waitForIdle()
            rule.runOnUiThread {
                val v = rule.activity.window.decorView
                val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
                v.draw(Canvas(b))
                File(dir, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        fun tab(n: String) = rule.onAllNodes(hasText(n) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).onLast().performClick()
        shot("1-overview")
        tab("Startup"); shot("2-startup")
        rule.onNodeWithText("Contoh Satu").performClick(); shot("2b-startup-open")
        tab("Heat"); shot("3-heat")
        tab("Junk"); shot("4-junk")
        tab("Share"); shot("5-share")
    }
}
