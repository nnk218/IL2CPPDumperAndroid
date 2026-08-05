package com.nnk218.il2cppdumper.maps

import com.topjohnwu.superuser.Shell

data class MemoryRegion(
    val start: Long,
    val end: Long,
    val perms: String,
    val offset: Long,
    val device: String,
    val inode: String,
    val pathname: String?,
) {
    val size: Long get() = end - start
    val anonymous: Boolean get() = pathname == null || pathname.startsWith("[")
}

enum class MapsFilter { ALL, READABLE, ANONYMOUS, EXECUTABLE }

fun MemoryRegion.matches(filter: MapsFilter): Boolean = when (filter) {
    MapsFilter.ALL -> true
    MapsFilter.READABLE -> perms.contains('r')
    MapsFilter.ANONYMOUS -> perms.contains('r') && anonymous
    MapsFilter.EXECUTABLE -> perms.contains('r') && perms.contains('x')
}

object MemoryMaps {

    private val MAPS_LINE = Regex(
        "^([0-9a-f]+)-([0-9a-f]+)\\s+(\\S{4})\\s+([0-9a-f]+)\\s+(\\S+)\\s+(\\S+)\\s*(.*)$"
    )

    fun readRegions(pid: Int): List<MemoryRegion>? {
        return try {
            val result = Shell.cmd("cat /proc/$pid/maps").exec()
            if (!result.isSuccess) return null
            result.out.mapNotNull { line ->
                val m = MAPS_LINE.matchEntire(line.trim()) ?: return@mapNotNull null
                val path = m.groups[7]?.value?.trim().orEmpty()
                MemoryRegion(
                    start = m.groupValues[1].toLong(16),
                    end = m.groupValues[2].toLong(16),
                    perms = m.groupValues[3],
                    offset = m.groupValues[4].toLong(16),
                    device = m.groupValues[5],
                    inode = m.groupValues[6],
                    pathname = path.ifEmpty { null },
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
