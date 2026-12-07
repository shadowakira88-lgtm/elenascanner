package com.elena.scanner

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/** Runs shell commands with elevated rights through Shizuku or root (needed to disable other apps' boot receivers). */
object Shell {
    enum class Mode { NONE, SHIZUKU, ROOT }

    @Volatile
    var rootOk = false

    fun shizukuRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun shizukuGranted(): Boolean = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun requestShizuku() {
        try {
            Shizuku.requestPermission(1001)
        } catch (_: Throwable) {
        }
    }

    fun mode(): Mode = when {
        shizukuGranted() -> Mode.SHIZUKU
        rootOk -> Mode.ROOT
        else -> Mode.NONE
    }

    fun tryRoot(): Boolean {
        rootOk = try {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            out.contains("uid=0")
        } catch (_: Throwable) {
            false
        }
        return rootOk
    }

    private fun shizukuProc(cmd: String): Process {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        m.isAccessible = true
        return m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
    }

    fun run(cmd: String): Pair<Int, String> {
        val p: Process = when {
            shizukuGranted() -> shizukuProc(cmd)
            rootOk -> Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            else -> throw IllegalStateException("No Shizuku or root access")
        }
        val out = p.inputStream.bufferedReader().readText()
        val err = p.errorStream.bufferedReader().readText()
        val code = p.waitFor()
        return code to (out + err).trim()
    }

    fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"
}
