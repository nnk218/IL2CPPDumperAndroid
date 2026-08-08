package com.nnk218.il2cppdumper

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nnk218.il2cppdumper.apps.ProcessLister
import com.nnk218.il2cppdumper.apps.RunningApp
import com.nnk218.il2cppdumper.bubble.BubbleService
import com.nnk218.il2cppdumper.bubble.WindowPrefs
import com.nnk218.il2cppdumper.export.Exporter
import com.nnk218.il2cppdumper.export.DumpRunner
import com.nnk218.il2cppdumper.export.DumpStager
import com.nnk218.il2cppdumper.maps.MapsFilter
import com.nnk218.il2cppdumper.maps.MemoryMaps
import com.nnk218.il2cppdumper.maps.MemoryRegion
import com.nnk218.il2cppdumper.maps.matches
import com.nnk218.il2cppdumper.parser.ParseConfig
import com.nnk218.il2cppdumper.parser.ParsePhase
import com.nnk218.il2cppdumper.parser.ParseProgress
import com.nnk218.il2cppdumper.parser.ParseResult
import com.nnk218.il2cppdumper.parser.Parser
import com.nnk218.il2cppdumper.root.RootChecker
import com.nnk218.il2cppdumper.root.RootStatus
import com.nnk218.il2cppdumper.scan.BinaryDumpResult
import com.nnk218.il2cppdumper.scan.ScanHit
import com.nnk218.il2cppdumper.scan.ScanResult
import com.nnk218.il2cppdumper.scan.ScanRunner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "IL2CPPDump"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instance = this
        WindowPrefs.init(this)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppRoot()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
    }

    fun minimizeToBubble() {
        BubbleService.start(this)
        moveTaskToBack(true)
    }

    companion object {
        @Volatile
        var instance: MainActivity? = null
    }
}

@Composable
fun AppRoot(showWindowBar: Boolean = true) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val canOverlay = remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                Settings.canDrawOverlays(context) else true
        )
    }
    val overlayPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { canOverlay.value = Settings.canDrawOverlays(context) }
    val showCloseConfirm = remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<RunningApp?>(null) }
    val app = target
    val minimizeCd = stringResource(R.string.win_minimize)

    Column(modifier = Modifier.fillMaxSize()) {
        if (canOverlay.value && showWindowBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF333333))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = { activity?.minimizeToBubble() }) {
                    Text(
                        "▾",
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { contentDescription = minimizeCd },
                    )
                }
                IconButton(onClick = { showCloseConfirm.value = true }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.win_close), tint = Color.White)
                }
            }
        }

        if (!canOverlay.value) {
            PermissionGate(
                onGrant = {
                    overlayPermLauncher.launch(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                },
            )
        } else {
            Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (app != null) {
                    MapsScreen(app = app, onBack = { target = null })
                } else {
                    HomeScreen(onOpenApp = { target = it })
                }
            }
        }
    }

    if (showCloseConfirm.value) {
        AlertDialog(
            onDismissRequest = { showCloseConfirm.value = false },
            title = { Text(stringResource(R.string.close_confirm_title)) },
            text = { Text(stringResource(R.string.close_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    showCloseConfirm.value = false
                    activity?.finishAndRemoveTask()
                }) { Text(stringResource(R.string.close_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { showCloseConfirm.value = false }) {
                    Text(stringResource(R.string.close_confirm_no))
                }
            },
        )
    }
}

@Composable
fun PermissionGate(onGrant: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.overlay_perm_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.overlay_perm_message),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onGrant) {
            Text(text = stringResource(R.string.overlay_perm_grant))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.overlay_perm_hint),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun HomeScreen(onOpenApp: (RunningApp) -> Unit) {
    val context = LocalContext.current
    var rootAttempt by remember { mutableIntStateOf(0) }
    var appAttempt by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var appsLoading by remember { mutableStateOf(false) }
    var appsError by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<RootStatus>(RootStatus.Checking) }
    var apps by remember { mutableStateOf<List<RunningApp>>(emptyList()) }

    // non-root manual import: two slots (metadata + binary), no package name;
    // Import copies the pair and runs the parse immediately, inline.
    var importRefresh by remember { mutableIntStateOf(0) }
    var pendingMeta by remember { mutableStateOf<Uri?>(null) }
    var pendingBin by remember { mutableStateOf<Uri?>(null) }
    var pendingMetaName by remember { mutableStateOf<String?>(null) }
    var pendingBinName by remember { mutableStateOf<String?>(null) }
    var importTick by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var importPhase by remember { mutableStateOf<ParsePhase?>(null) }
    var importFraction by remember { mutableStateOf(0f) }
    var importResult by remember { mutableStateOf<ParseResult?>(null) }
    var importPublishedOut by remember { mutableStateOf<File?>(null) }
    var importParseError by remember { mutableStateOf<String?>(null) }
    val metadataPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingMeta = uri
        pendingMetaName = uri?.let { queryDisplayName(context, it) }
    }
    val binaryPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingBin = uri
        pendingBinName = uri?.let { queryDisplayName(context, it) }
    }
    LaunchedEffect(importTick) {
        if (importTick > 0) {
            val metaUri = pendingMeta
            val binUri = pendingBin
            pendingMeta = null
            pendingBin = null
            pendingMetaName = null
            pendingBinName = null
            importing = true
            importParseError = null
            importResult = null
            importPublishedOut = null
            importPhase = null
            importFraction = 0f
            importResult = try {
                val result = withContext(Dispatchers.IO) {
                    val meta = metaUri ?: throw IllegalStateException("metadata not selected")
                    val bin = binUri ?: throw IllegalStateException("binary not selected")
                    val destDir = File(Exporter.dumpRoot(context, false), Exporter.IMPORT_PACKAGE)
                    val ok = copyUriToFile(context, meta, File(destDir, Exporter.EXPORT_METADATA)) &&
                        copyUriToFile(context, bin, File(destDir, Exporter.EXPORT_BINARY))
                    if (!ok) throw IllegalStateException(context.getString(R.string.import_failed, Exporter.IMPORT_PACKAGE))
                    // Publish to the same root-visible Documents dir as the rooted
                    // flow when root is available, otherwise keep it app-private.
                    val rootNow = com.topjohnwu.superuser.Shell.isAppGrantedRoot() == true
                    val publishDir = if (rootNow) {
                        Exporter.documentsDumpDir(context, Exporter.IMPORT_PACKAGE, true)
                    } else {
                        destDir
                    }
                    val dr = DumpRunner.parse(
                        context, Exporter.IMPORT_PACKAGE, destDir, publishDir,
                        ParseProgress { phase, fraction ->
                            importPhase = phase
                            importFraction = fraction
                        },
                    )
                    importPublishedOut = dr.publishedOut
                    dr.parseResult
                }
                android.util.Log.d(TAG, "import parse done methods=${result.methodCount}")
                result
            } catch (e: Exception) {
                importParseError = e.message ?: e.javaClass.simpleName
                android.util.Log.e(TAG, "import parse failed", e)
                null
            }
            importing = false
            importRefresh++
        }
    }
    val imported = remember(importRefresh) {
        val root = Exporter.dumpRoot(context, false)
        root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir ->
                val meta = File(dir, Exporter.EXPORT_METADATA)
                val bin = File(dir, Exporter.EXPORT_BINARY)
                if (meta.isFile && bin.isFile) {
                    val label = if (dir.name == Exporter.IMPORT_PACKAGE) {
                        context.getString(R.string.imported_label)
                    } else {
                        try {
                            context.packageManager.getApplicationInfo(dir.name, 0).loadLabel(context.packageManager).toString()
                        } catch (_: Exception) {
                            dir.name
                        }
                    }
                    RunningApp(dir.name, label, emptyList())
                } else null
            }
            ?.sortedBy { it.label.lowercase() }
            ?: emptyList()
    }

    LaunchedEffect(rootAttempt) {
        status = withContext(Dispatchers.IO) { RootChecker.check() }
    }
    LaunchedEffect(appAttempt) {
        appsLoading = true
        appsError = null
        apps = try {
            withContext(Dispatchers.IO) { ProcessLister.listRunningApps(context) }
        } catch (e: Exception) {
            appsError = e.message ?: e.javaClass.simpleName
            emptyList()
        }
        android.util.Log.d(TAG, "home apps=${apps.size} ${apps.take(8).map { it.label }}")
        appsLoading = false
    }

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter {
            it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(text = stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        }
        item {
            RootStatusCard(status)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { rootAttempt++ }) {
                    Text(text = stringResource(R.string.check_root))
                }
                Button(onClick = { appAttempt++ }, enabled = !appsLoading) {
                    Text(text = stringResource(R.string.refresh_apps))
                }
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = stringResource(R.string.search_apps)) },
                singleLine = true,
            )
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.opened_apps_count, filtered.size),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (appsLoading) {
                    Spacer(modifier = Modifier.padding(start = 12.dp))
                    CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp)
                }
            }
        }
        val error = appsError
        if (error != null) {
            item {
                Text(
                    text = stringResource(R.string.error_prefix, error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusColors.Denied,
                )
            }
        }
        if (apps.isEmpty() && !appsLoading && appsError == null) {
            item {
                Text(
                    text = stringResource(R.string.no_apps_yet),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (apps.isNotEmpty() && filtered.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.no_apps_match, query),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        items(filtered, key = { it.packageName }, contentType = { "app" }) { app ->
            AppRow(app = app, onClick = { onOpenApp(app) })
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.import_dumps_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.import_metadata_label),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pendingMetaName ?: stringResource(R.string.import_not_selected),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Button(onClick = { metadataPicker.launch(arrayOf("*/*")) }) {
                            Text(text = stringResource(R.string.import_pick))
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.import_binary_label),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pendingBinName ?: stringResource(R.string.import_not_selected),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Button(onClick = { binaryPicker.launch(arrayOf("*/*")) }) {
                            Text(text = stringResource(R.string.import_pick))
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    val canImport = pendingMeta != null && pendingBin != null && !importing
                    Button(
                        onClick = { importTick++ },
                        enabled = canImport,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.import_do))
                    }
                    if (importing) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val iphase = importPhase
                        if (iphase != null) {
                            Text(
                                text = stringResource(R.string.parse_progress, parsePhaseLabel(iphase), (importFraction * 100).toInt()),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.import_working),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    val ires = importResult
                    if (ires != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(
                                R.string.parse_counts,
                                ires.methodCount, ires.stringCount, ires.metadataCount,
                                ires.metaMethodCount, ires.addressCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusColors.Granted,
                        )
                        val outPath = importPublishedOut?.absolutePath
                        if (outPath != null) {
                            Text(
                                text = stringResource(R.string.import_saved_to, outPath),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    val ierr2 = importParseError
                    if (ierr2 != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.parse_error, ierr2),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusColors.Denied,
                        )
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.imported_dumps, imported.size),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        if (imported.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.no_imports),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            items(imported, key = { it.packageName }, contentType = { "import" }) { app ->
                AppRow(app = app, onClick = { onOpenApp(app) })
            }
        }
    }
}

@Composable
private fun AppRow(app: RunningApp, onClick: () -> Unit) {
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

@Composable
private fun ScanResultCard(scan: ScanResult) {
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
private fun BinResultCard(bin: BinaryDumpResult) {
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
private fun ParseResultCard(result: ParseResult, outDir: File) {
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
private fun parsePhaseLabel(phase: ParsePhase): String = when (phase) {
    ParsePhase.METADATA -> stringResource(R.string.parse_phase_metadata)
    ParsePhase.BINARY -> stringResource(R.string.parse_phase_binary)
    ParsePhase.REGISTRATIONS -> stringResource(R.string.parse_phase_registrations)
    ParsePhase.CONTEXT -> stringResource(R.string.parse_phase_context)
    ParsePhase.SCRIPT -> stringResource(R.string.parse_phase_script)
    ParsePhase.DUMP_CS -> stringResource(R.string.parse_phase_dump_cs)
    ParsePhase.DUMMY_DLL -> stringResource(R.string.parse_phase_dummy_dll)
}

@Composable
private fun filterLabel(filter: MapsFilter): String = when (filter) {
    MapsFilter.ALL -> stringResource(R.string.filter_all)
    MapsFilter.READABLE -> stringResource(R.string.filter_readable)
    MapsFilter.ANONYMOUS -> stringResource(R.string.filter_anonymous)
    MapsFilter.EXECUTABLE -> stringResource(R.string.filter_executable)
}
@Composable
private fun RegionRow(region: MemoryRegion) {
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

private fun copyUriToFile(context: Context, uri: Uri, dest: File): Boolean {
    return try {
        dest.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out -> input.copyTo(out) }
        } != null
    } catch (_: Exception) {
        false
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    } catch (_: Exception) {
        null
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KiB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MiB".format(mb)
    return "%.2f GiB".format(mb / 1024.0)
}

@Composable
private fun RootStatusCard(status: RootStatus) {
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

private object StatusColors {
    val Checking = Color(0xFF616161)
    val Granted = Color(0xFF2E7D32)
    val Denied = Color(0xFFC62828)
}

@Preview(showBackground = true)
@Composable
fun HomeScreenPreview() {
    MaterialTheme {
        HomeScreen(onOpenApp = {})
    }
}
