package com.nnk218.il2cppdumper.apps

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import com.topjohnwu.superuser.Shell

data class RunningApp(
    val packageName: String,
    val label: String,
    val pids: List<Int>,
)

object ProcessLister {

    private const val CMD_PS = "ps -A -o PID,UID,NAME"
    private const val CMD_RECENTS =
        "dumpsys activity recents | grep -E '\\* Recent #|mRootProcess'"

    private val TASK_HEADER = Regex("^\\s*\\* Recent #\\d+: Task\\{.*\\btype=(\\S+)")
    private val ROOT_PROCESS = Regex("mRootProcess=ProcessRecord\\{[^ ]* (\\d+):([\\w.]+)/")
    private val WHITESPACE = Regex("\\s+")

    fun listRunningApps(context: Context): List<RunningApp> {
        // Root gives a full process view (ps + recents); without root fall back
        // to the standard ActivityManager API, which only lists running apps.
        return if (Shell.isAppGrantedRoot() == true) {
            listRunningAppsRoot(context)
        } else {
            listRunningAppsNonRoot(context)
        }
    }

    private fun listRunningAppsNonRoot(context: Context): List<RunningApp> {
        val pm = context.packageManager
        val self = context.packageName
        val byPkg = LinkedHashMap<String, MutableList<Int>>()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        for (pi in am.runningAppProcesses ?: emptyList()) {
            if (pi.pid <= 0) continue
            byPkg.getOrPut(pi.processName.substringBefore(':')) { ArrayList() }.add(pi.pid)
        }
        return byPkg
            .filterKeys { it != self }
            .mapNotNull { (pkg, pids) ->
                val label = try {
                    pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
                } catch (_: PackageManager.NameNotFoundException) {
                    return@mapNotNull null
                }
                RunningApp(pkg, label, pids.distinct())
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun listRunningAppsRoot(context: Context): List<RunningApp> {
        val processes = queryProcesses() ?: return emptyList()
        val pm = context.packageManager
        val self = context.packageName
        val openedRoots = queryOpenedRootProcessNames()
        val matching = if (openedRoots == null) processes
        else processes.filter { it.baseName in openedRoots }
        val uidPackagesCache = mutableMapOf<Int, List<String>?>()
        val labelsCache = mutableMapOf<String, String?>()
        return matching
            .mapNotNull { proc ->
                if (proc.baseName == self) return@mapNotNull null
                val pkg = resolvePackage(pm, proc, uidPackagesCache) ?: return@mapNotNull null
                pkg to proc.pid
            }
            .groupBy({ it.first }, { it.second })
            .mapNotNull { (pkg, pids) ->
                val label = labelsCache.getOrPut(pkg) {
                    try {
                        pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
                    } catch (_: PackageManager.NameNotFoundException) {
                        null
                    }
                } ?: return@mapNotNull null
                RunningApp(pkg, label, pids.distinct())
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun queryOpenedRootProcessNames(): Set<String>? {
        return try {
            val result = Shell.cmd(CMD_RECENTS).exec()
            if (!result.isSuccess) return null
            val names = mutableSetOf<String>()
            var inHomeTask = false
            for (line in result.out) {
                val header = TASK_HEADER.find(line)
                if (header != null) {
                    inHomeTask = header.groupValues[1] == "home"
                    continue
                }
                if (inHomeTask) continue
                val root = ROOT_PROCESS.find(line)
                if (root != null) names.add(root.groupValues[2])
            }
            names
        } catch (_: Exception) {
            null
        }
    }

    private fun resolvePackage(
        pm: PackageManager,
        proc: ProcessInfo,
        uidPackagesCache: MutableMap<Int, List<String>?>,
    ): String? {
        val uidPackages = uidPackagesCache.getOrPut(proc.uid) {
            pm.getPackagesForUid(proc.uid)?.toList()
        }
        if (!uidPackages.isNullOrEmpty()) {
            return uidPackages.firstOrNull { proc.baseName == it } ?: uidPackages.first()
        }
        return try {
            pm.getApplicationInfo(proc.baseName, 0)
            proc.baseName
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun queryProcesses(): List<ProcessInfo>? {
        return try {
            val result = Shell.cmd(CMD_PS).exec()
            if (!result.isSuccess) return null
            result.out.mapNotNull { line ->
                val parts = line.trim().split(WHITESPACE)
                if (parts.size != 3) return@mapNotNull null
                val pid = parts[0].toIntOrNull() ?: return@mapNotNull null
                val uid = parts[1].toIntOrNull() ?: return@mapNotNull null
                val name = parts[2]
                if (name.startsWith("[")) return@mapNotNull null
                ProcessInfo(pid, uid, name.substringBefore(':'))
            }
        } catch (_: Exception) {
            null
        }
    }

    private data class ProcessInfo(val pid: Int, val uid: Int, val baseName: String)
}
