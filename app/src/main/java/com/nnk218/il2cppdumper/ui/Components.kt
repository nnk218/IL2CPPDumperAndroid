package com.nnk218.il2cppdumper.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.nnk218.il2cppdumper.R
import com.nnk218.il2cppdumper.apps.RunningApp
import com.nnk218.il2cppdumper.export.DumpStager
import com.nnk218.il2cppdumper.maps.MapsFilter
import com.nnk218.il2cppdumper.maps.MemoryRegion
import com.nnk218.il2cppdumper.parser.ParsePhase
import com.nnk218.il2cppdumper.parser.ParseResult
import com.nnk218.il2cppdumper.root.RootStatus
import com.nnk218.il2cppdumper.scan.BinaryDumpResult
import com.nnk218.il2cppdumper.scan.ScanResult
import java.io.File

internal const val TAG = "IL2CPPDump"

@Composable
internal fun AppRow(app: RunningApp, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(text = app.label, style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.app_pid_detail, app.packageName, app.pids.joinToString(",")),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
internal fun ScanResultCard(scan: ScanResult) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            val err = scan.error
            if (err != null) {
                Text(
                    text = stringResource(R.string.scan_error, err),
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusColors.Denied,
                )
            }
            if (scan.totalRegions > 0) {
                Text(
                    text = stringResource(
                        R.string.scan_summary,
                        scan.scannedRegions,
                        scan.totalRegions,
                        formatSize(scan.scannedBytes),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (scan.hits.isEmpty() && scan.error == null) {
                Text(
                    text = stringResource(R.string.scan_no_hits),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            for (hit in scan.hits) {
                Text(
                    text = stringResource(R.string.scan_hit, hit.va, hit.version),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                )
                val path = hit.path
                if (path != null) {
                    Text(text = path, style = MaterialTheme.typography.bodySmall)
                }
            }
            for (file in scan.wroteFiles) {
                Text(
                    text = stringResource(R.string.scan_wrote, file),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
internal fun BinResultCard(bin: BinaryDumpResult) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            val err = bin.error
            if (err != null) {
                Text(
                    text = stringResource(R.string.bin_error, err),
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusColors.Denied,
                )
            }
            val path = bin.path
            if (path != null) {
                Text(
                    text = stringResource(
                        R.string.bin_ok,
                        path,
                        bin.size,
                        stringResource(if (bin.elfOk) R.string.bin_elf_ok else R.string.bin_elf_invalid),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                )
            } else if (bin.error == null) {
                Text(
                    text = stringResource(R.string.bin_no),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
internal fun ParseResultCard(result: ParseResult, outDir: File) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(R.string.parse_ok, File(outDir, DumpStager.OUT_DIR).absolutePath),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(
                    R.string.parse_counts,
                    result.methodCount,
                    result.stringCount,
                    result.metadataCount,
                    result.metaMethodCount,
                    result.addressCount,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
internal fun parsePhaseLabel(phase: ParsePhase): String = when (phase) {
    ParsePhase.METADATA -> stringResource(R.string.parse_phase_metadata)
    ParsePhase.BINARY -> stringResource(R.string.parse_phase_binary)
    ParsePhase.REGISTRATIONS -> stringResource(R.string.parse_phase_registrations)
    ParsePhase.CONTEXT -> stringResource(R.string.parse_phase_context)
    ParsePhase.SCRIPT -> stringResource(R.string.parse_phase_script)
    ParsePhase.DUMP_CS -> stringResource(R.string.parse_phase_dump_cs)
    ParsePhase.DUMMY_DLL -> stringResource(R.string.parse_phase_dummy_dll)
}

@Composable
internal fun filterLabel(filter: MapsFilter): String = when (filter) {
    MapsFilter.ALL -> stringResource(R.string.filter_all)
    MapsFilter.READABLE -> stringResource(R.string.filter_readable)
    MapsFilter.ANONYMOUS -> stringResource(R.string.filter_anonymous)
    MapsFilter.EXECUTABLE -> stringResource(R.string.filter_executable)
}
@Composable
internal fun RegionRow(region: MemoryRegion) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                text = "%016x-%016x %s".format(region.start, region.end, region.perms),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = stringResource(
                    R.string.maps_region_detail,
                    formatSize(region.size),
                    region.pathname ?: stringResource(R.string.maps_anon),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

internal fun copyUriToFile(context: Context, uri: Uri, dest: File): Boolean {
    return try {
        dest.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out -> input.copyTo(out) }
        } != null
    } catch (_: Exception) {
        false
    }
}

internal fun queryDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    } catch (_: Exception) {
        null
    }
}

internal fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KiB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MiB".format(mb)
    return "%.2f GiB".format(mb / 1024.0)
}

@Composable
internal fun RootStatusCard(status: RootStatus) {
    val appLabel = stringResource(R.string.app_name)
    val (color, title, detail) = when (status) {
        is RootStatus.Checking -> Triple(
            StatusColors.Checking,
            stringResource(R.string.root_checking_title),
            stringResource(R.string.root_checking_detail),
        )
        is RootStatus.Granted -> Triple(
            StatusColors.Granted,
            stringResource(R.string.root_granted_title, status.uid),
            status.raw,
        )
        is RootStatus.Denied -> Triple(
            StatusColors.Denied,
            stringResource(R.string.root_denied_title),
            stringResource(R.string.root_denied_detail),
        )
        is RootStatus.NotAvailable -> Triple(
            StatusColors.Denied,
            stringResource(R.string.root_not_available_title),
            stringResource(R.string.root_not_available_detail, appLabel),
        )
        is RootStatus.Error -> Triple(
            StatusColors.Denied,
            stringResource(R.string.root_error_title),
            status.message ?: stringResource(R.string.root_error_unknown),
        )
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().background(color).padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text(text = detail, style = MaterialTheme.typography.bodyMedium, color = Color.White)
        }
    }
}

internal object StatusColors {
    val Checking = Color(0xFF616161)
    val Granted = Color(0xFF2E7D32)
    val Denied = Color(0xFFC62828)
}

