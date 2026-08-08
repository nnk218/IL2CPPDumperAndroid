package com.nnk218.il2cppdumper.ui

import android.app.Activity
import android.content.Intent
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.nnk218.il2cppdumper.export.DumpRunner
import com.nnk218.il2cppdumper.export.DumpStager
import com.nnk218.il2cppdumper.export.Exporter
import com.nnk218.il2cppdumper.maps.MapsFilter
import com.nnk218.il2cppdumper.maps.MemoryMaps
import com.nnk218.il2cppdumper.maps.MemoryRegion
import com.nnk218.il2cppdumper.maps.matches
import com.nnk218.il2cppdumper.parser.ParseConfig
import com.nnk218.il2cppdumper.parser.ParsePhase
import com.nnk218.il2cppdumper.parser.ParseProgress
import com.nnk218.il2cppdumper.parser.ParseResult
import com.nnk218.il2cppdumper.parser.Parser
import com.nnk218.il2cppdumper.scan.BinaryDumpResult
import com.nnk218.il2cppdumper.scan.ScanResult
import com.nnk218.il2cppdumper.scan.ScanRunner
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
    var scanning by remember { mutableStateOf(false) }
    var anonOnly by remember { mutableStateOf(false) }
    var scanTick by remember { mutableIntStateOf(0) }
    var scanResult by remember { mutableStateOf<ScanResult?>(null) }
    var dumpingBin by remember { mutableStateOf(false) }
    var binTick by remember { mutableIntStateOf(0) }
    var binResult by remember { mutableStateOf<BinaryDumpResult?>(null) }
    var parsing by remember { mutableStateOf(false) }
    var parseTick by remember { mutableIntStateOf(0) }
    var parseResult by remember { mutableStateOf<ParseResult?>(null) }
    var parseError by remember { mutableStateOf<String?>(null) }
    var parsePhase by remember { mutableStateOf<ParsePhase?>(null) }
    var parseFraction by remember { mutableStateOf(0f) }
    var stagedDir by remember { mutableStateOf<File?>(null) }
    var publishedOut by remember { mutableStateOf<File?>(null) }
    var lastParsePct by remember { mutableIntStateOf(-1) }
    var lastParsePhase by remember { mutableStateOf<ParsePhase?>(null) }

    val context = LocalContext.current
    var rootAvailable by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        rootAvailable = withContext(Dispatchers.IO) { com.topjohnwu.superuser.Shell.isAppGrantedRoot() == true }
    }
    // Imported dumps (no pids) live in the app-private dump root regardless of
    // root status; running apps use the root-visible Documents dir when root
    // is available.
    val isImported = app.pids.isEmpty()
    val outDir = remember(context, app.packageName, rootAvailable, isImported) {
        Exporter.documentsDumpDir(context, app.packageName, rootAvailable && !isImported)
    }

    LaunchedEffect(scanTick, pid) {
        val currentPid = pid
        if (scanTick > 0 && currentPid != null) {
            val anon = anonOnly
            scanning = true
            scanResult = withContext(Dispatchers.IO) {
                ScanRunner.runScan(context, currentPid, outDir, anon)
            }.also {
                android.util.Log.d(TAG, "scan done hits=${it.hits.size} err=${it.error} wrote=${it.wroteFiles}")
            }
            scanning = false
        }
    }
    LaunchedEffect(binTick, pid) {
        val currentPid = pid
        if (binTick > 0 && currentPid != null) {
            dumpingBin = true
            binResult = withContext(Dispatchers.IO) {
                ScanRunner.dumpBinary(context, currentPid, outDir)
            }.also {
                android.util.Log.d(TAG, "bin done err=${it.error} path=${it.path}")
            }
            dumpingBin = false
        }
    }

    LaunchedEffect(parseTick) {
        if (parseTick > 0) {
            android.util.Log.d(TAG, "parse tick outDir=${outDir.absolutePath} pkg=${app.packageName} imported=$isImported root=$rootAvailable")
            parsing = true
            parseError = null
            parseResult = null
            parsePhase = null
            parseFraction = 0f
            lastParsePct = -1
            lastParsePhase = null
            parseResult = try {
                val result = withContext(Dispatchers.IO) {
                    val dr = DumpRunner.parse(
                        context, app.packageName, outDir, outDir,
                        ParseProgress { phase, fraction ->
                            val pct = (fraction * 100).toInt()
                            if (phase != lastParsePhase || pct != lastParsePct) {
                                lastParsePhase = phase
                                lastParsePct = pct
                                parsePhase = phase
                                parseFraction = fraction
                            }
                        },
                    )
                    stagedDir = dr.stagedDir
                    publishedOut = dr.publishedOut
                    dr.parseResult
                }
                android.util.Log.d(
                    TAG,
                    "parse done methods=${result.methodCount} strings=${result.stringCount} metadata=${result.metadataCount}",
                )
                result
            } catch (e: Exception) {
                parseError = e.message ?: e.javaClass.simpleName
                android.util.Log.e(TAG, "parse failed", e)
                null
            }
            parsing = false
        }
    }

    LaunchedEffect(pid, reloadTick) {
        loading = true
        error = null
        val currentPid = pid
        regions = if (currentPid == null) null else try {
            withContext(Dispatchers.IO) { MemoryMaps.readRegions(currentPid) }.also {
                android.util.Log.d(TAG, "maps pid=$currentPid regions=${it?.size}")
            }
        } catch (e: Exception) {
            error = e.message ?: e.javaClass.simpleName
            null
        }
        loading = false
    }

    val shareFiles = remember(stagedDir, parseResult) {
        val d = stagedDir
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
                    enabled = !scanning && pid != null && rootAvailable,
                ) {
                    Text(text = stringResource(R.string.scan_button))
                }
                Button(
                    onClick = { binTick++ },
                    enabled = !dumpingBin && pid != null && rootAvailable,
                ) {
                    Text(text = stringResource(R.string.bin_button))
                }
                if (scanning || dumpingBin) {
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
                    enabled = !parsing,
                ) {
                    Text(text = stringResource(R.string.parse_button))
                }
                if (parsing) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp)
                }
            }
        }
        val phase = parsePhase
        if (phase != null && parsing) {
            item {
                Text(
                    text = stringResource(R.string.parse_progress, parsePhaseLabel(phase), (parseFraction * 100).toInt()),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }
        val perr = parseError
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
        val pres = parseResult
        if (pres != null) {
            item {
                ParseResultCard(pres, publishedOut ?: File(stagedDir ?: outDir, DumpStager.OUT_DIR))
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
        val scan = scanResult
        if (scan != null) {
            item {
                ScanResultCard(scan)
            }
        }
        val bin = binResult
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

