package com.nnk218.il2cppdumper.ui

import android.app.Activity
import android.content.Intent
import com.nnk218.il2cppdumper.util.L
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nnk218.il2cppdumper.R
import com.nnk218.il2cppdumper.apps.RunningApp
import com.nnk218.il2cppdumper.export.DumpStager
import com.nnk218.il2cppdumper.export.DumpWorkflow
import com.nnk218.il2cppdumper.export.Exporter
import com.nnk218.il2cppdumper.maps.MapsFilter
import com.nnk218.il2cppdumper.maps.MemoryRegion
import com.nnk218.il2cppdumper.maps.matches
import com.nnk218.il2cppdumper.parser.ParseResult
import com.nnk218.il2cppdumper.parser.Parser
import com.nnk218.il2cppdumper.scan.BinaryDumpResult
import com.nnk218.il2cppdumper.scan.ScanResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun MapsScreen(app: RunningApp, onBack: () -> Unit) {
    var pid by remember { mutableStateOf(app.pids.firstOrNull()) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var regions by remember { mutableStateOf<List<MemoryRegion>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf(MapsFilter.ALL) }
    var query by remember { mutableStateOf("") }
    var anonOnly by remember { mutableStateOf(false) }
    var scanTick by remember { mutableIntStateOf(0) }
    var binTick by remember { mutableIntStateOf(0) }
    var parseTick by remember { mutableIntStateOf(0) }

    val context = LocalContext.current
    val workflow = remember { DumpWorkflow(context) }
    val ws by workflow.state.collectAsState()

    var rootAvailable by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        rootAvailable = withContext(Dispatchers.IO) { com.topjohnwu.superuser.Shell.isAppGrantedRoot() == true }
    }
    // Every dump (root or imported) lands in the app-private external dump
    // root: the root helper writes to a /data/local/tmp staging dir and the app
    // copies the pair here, so all files are app-owned and readable. The public
    // Documents dir is not writable without MANAGE_EXTERNAL_STORAGE and files
    // created there by root are unreadable by the app (0660 root:everybody).
    val outDir = remember(context, app.packageName) {
        File(Exporter.dumpRoot(context, false), app.packageName)
    }

    LaunchedEffect(scanTick, pid) {
        val currentPid = pid
        if (scanTick > 0 && currentPid != null) {
            val anon = anonOnly
            workflow.scanMetadata(currentPid, outDir, anon)
        }
    }
    LaunchedEffect(binTick, pid) {
        val currentPid = pid
        if (binTick > 0 && currentPid != null) {
            workflow.dumpBinary(currentPid, outDir)
        }
    }

    LaunchedEffect(parseTick) {
        if (parseTick > 0) {
            workflow.parse(app.packageName, outDir, outDir)
        }
    }

    LaunchedEffect(pid, reloadTick) {
        loading = true
        error = null
        val currentPid = pid
        regions = if (currentPid == null) null else try {
            withContext(Dispatchers.IO) { com.nnk218.il2cppdumper.maps.MemoryMaps.readRegions(currentPid) }.also {
                L.d(TAG, "maps pid=$currentPid regions=${it?.size}")
            }
        } catch (e: Exception) {
            error = e.message ?: e.javaClass.simpleName
            null
        }
        loading = false
    }

    val shareFiles = remember(ws.stagedDir, ws.parseResult) {
        val d = ws.stagedDir
        buildList {
            if (d != null) {
                add(Exporter.metadataFile(d))
                add(Exporter.binaryFile(d))
                val out = File(d, DumpStager.OUT_DIR)
                for (name in listOf(Parser.FILE_SCRIPT, Parser.FILE_STRING_LITERAL, Parser.FILE_STRINGS, Parser.FILE_DUMP_CS)) {
                    val f = File(out, name)
                    if (f.isFile) add(f)
                }
            }
        }.filter { it.isFile }
    }

    val all = regions ?: emptyList()
    val filtered = remember(all, filter, query) {
        val q = query.trim()
        all.filter {
            it.matches(filter) && (q.isEmpty() || it.pathname?.contains(q, ignoreCase = true) == true)
        }
    }
    val totalSize = filtered.sumOf { it.size }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.maps_back),
                        )
                    }
                    Column {
                        Text(text = app.label, style = MaterialTheme.typography.titleLarge)
                        Text(text = app.packageName, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (app.pids.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (candidate in app.pids) {
                            FilterChip(
                                selected = candidate == pid,
                                onClick = { pid = candidate },
                                label = { Text(text = stringResource(R.string.maps_pid_select, candidate)) },
                            )
                        }
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (f in MapsFilter.entries) {
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text(text = filterLabel(f)) },
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    label = { Text(text = stringResource(R.string.maps_search)) },
                    singleLine = true,
                )
                Button(onClick = { reloadTick++ }, enabled = !loading) {
                    Text(text = stringResource(R.string.maps_refresh))
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = { scanTick++ },
                    enabled = !ws.scanning && pid != null && rootAvailable,
                ) {
                    Text(text = stringResource(R.string.scan_button))
                }
                Button(
                    onClick = { binTick++ },
                    enabled = !ws.dumpingBin && pid != null && rootAvailable,
                ) {
                    Text(text = stringResource(R.string.bin_button))
                }
                if (ws.scanning || ws.dumpingBin) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp)
                }
            }
        }
        if (!rootAvailable) {
            item {
                Text(
                    text = stringResource(R.string.requires_root),
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusColors.Denied,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = { parseTick++ },
                    enabled = !ws.parsing,
                ) {
                    Text(text = stringResource(R.string.parse_button))
                }
                if (ws.parsing) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp)
                }
            }
        }
        val phase = ws.parsePhase
        if (phase != null && ws.parsing) {
            item {
                Text(
                    text = stringResource(R.string.parse_progress, parsePhaseLabel(phase), (ws.parseFraction * 100).toInt()),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }
        val perr = ws.parseError
        if (perr != null) {
            item {
                Text(
                    text = stringResource(R.string.parse_error, perr),
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusColors.Denied,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }
        val pres = ws.parseResult
        if (pres != null) {
            item {
                ParseResultCard(pres, ws.publishedOut ?: File(ws.stagedDir ?: outDir, DumpStager.OUT_DIR))
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                FilterChip(
                    selected = anonOnly,
                    onClick = { anonOnly = !anonOnly },
                    label = { Text(text = stringResource(R.string.scan_anon)) },
                )
            }
        }
        val scan = ws.scanResult
        if (scan != null) {
            item {
                ScanResultCard(scan)
            }
        }
        val bin = ws.binResult
        if (bin != null) {
            item {
                BinResultCard(bin)
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        val intent = Exporter.buildShareIntent(context, shareFiles)
                        if (intent != null) {
                            if (context is Activity) {
                                context.startActivity(intent)
                            } else {
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }
                        }
                    },
                    enabled = shareFiles.isNotEmpty(),
                ) {
                    Text(text = stringResource(R.string.export_share))
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.maps_summary, filtered.size, formatSize(totalSize)),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (loading) {
                    Spacer(modifier = Modifier.width(12.dp))
                    CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp)
                }
            }
        }
        val err = error
        if (err != null) {
            item {
                Text(
                    text = stringResource(R.string.maps_error, err),
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusColors.Denied,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }
        if (pid == null) {
            item {
                Text(
                    text = stringResource(R.string.maps_no_pid, app.label),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }
        if (pid != null && regions != null && !loading && filtered.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.maps_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }
        items(filtered, key = { it.start }, contentType = { "region" }) { region ->
            RegionRow(region)
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}
