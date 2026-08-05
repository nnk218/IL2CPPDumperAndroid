package com.nnk218.il2cppdumper.root

import com.topjohnwu.superuser.Shell

sealed interface RootStatus {
    data object Checking : RootStatus
    data class Granted(val uid: Int, val raw: String) : RootStatus
    data object Denied : RootStatus
    data object NotAvailable : RootStatus
    data class Error(val message: String) : RootStatus
}

object RootChecker {

    private val UID_RE = Regex("uid=(\\d+)")

    fun check(): RootStatus {
        if (Shell.isAppGrantedRoot() == false) {
            return RootStatus.NotAvailable
        }
        return try {
            val shell = Shell.getShell()
            if (!shell.isAlive) return RootStatus.Denied
            val result = Shell.cmd("id").exec()
            val out = result.out.joinToString("\n")
            if (result.isSuccess) {
                val uid = result.out.asSequence()
                    .mapNotNull { line -> UID_RE.find(line)?.groupValues?.get(1)?.toIntOrNull() }
                    .firstOrNull()
                if (uid == 0) RootStatus.Granted(uid, out) else RootStatus.Denied
            } else {
                RootStatus.Denied
            }
        } catch (e: Exception) {
            RootStatus.Error(e.message ?: e.javaClass.simpleName)
        }
    }
}
