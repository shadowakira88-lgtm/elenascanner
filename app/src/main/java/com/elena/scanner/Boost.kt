package com.elena.scanner

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

object Boost {

    private fun availRam(ctx: Context): Long {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return mi.availMem
    }

    private fun protectedPackages(ctx: Context, apps: List<AppRow>): Set<String> {
        val keep = HashSet<String>()
        keep.add(ctx.packageName)
        keep.add("moe.shizuku.privileged.api")
        try {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            ctx.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.let { keep.add(it) }
        } catch (_: Throwable) {
        }
        try {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')?.let { keep.add(it) }
        } catch (_: Throwable) {
        }
        apps.filter { it.accessibility }.forEach { keep.add(it.pkg) }
        return keep
    }

    /** Frees RAM (kills background apps) and cache (needs Shizuku/root for other apps). Returns a readable summary. */
    fun run(ctx: Context, apps: List<AppRow>): String {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val usage = Scanner.hasUsageAccess(ctx)
        val ramBefore = availRam(ctx)
        val cacheBefore = if (usage) Scanner.cacheTotal(ctx) else 0L
        val keep = protectedPackages(ctx, apps)
        val targets = apps.filter { !it.isSystem && it.pkg !in keep }.map { it.pkg }
        val mode = Shell.mode()
        val notes = ArrayList<String>()

        var cacheTrimmed = false
        if (mode != Shell.Mode.NONE) {
            try {
                val cmd = targets.joinToString("; ") { "am force-stop ${Shell.q(it)}" } +
                    "; pm trim-caches 999G"
                val (code, out) = Shell.run(cmd)
                cacheTrimmed = code == 0
                if (code != 0) notes.add("Shell reported: ${out.take(120)}")
            } catch (t: Throwable) {
                notes.add("Shell failed: ${t.message}")
            }
        }
        // normal (no special rights) way: ask Android to drop cached background processes
        for (p in targets) {
            try {
                am.killBackgroundProcesses(p)
            } catch (_: Throwable) {
            }
        }
        // own cache
        try {
            ctx.cacheDir.listFiles()?.filter { it.name != "updates" && it.name != "reports" }?.forEach { it.deleteRecursively() }
        } catch (_: Throwable) {
        }

        Thread.sleep(2000)
        val ramAfter = availRam(ctx)
        val cacheAfter = if (usage) Scanner.cacheTotal(ctx) else 0L

        val sb = StringBuilder()
        sb.append("Stopped ${targets.size} background apps.\n")
        val gained = ramAfter - ramBefore
        sb.append("RAM free: ${fmtBytes(ramBefore)} → ${fmtBytes(ramAfter)}")
        sb.append(if (gained > 0) " (+${fmtBytes(gained)})\n" else "\n")
        if (mode == Shell.Mode.NONE) {
            sb.append("Cache of other apps was not cleared: Android only allows that with Shizuku or root. Set up Startup control on this tab, then try again.\n")
        } else if (usage && cacheBefore > 0) {
            sb.append("Cache: ${fmtBytes(cacheBefore)} → ${fmtBytes(cacheAfter)} (freed ${fmtBytes((cacheBefore - cacheAfter).coerceAtLeast(0))})\n")
        } else if (cacheTrimmed) {
            sb.append("Cache cleared for all apps.\n")
        }
        notes.forEach { sb.append(it).append('\n') }
        sb.append("Apps may restart by themselves; use the Startup tab to stop them starting at boot.")
        return sb.toString()
    }
}
