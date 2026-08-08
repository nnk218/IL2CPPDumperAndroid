package com.nnk218.il2cppdumper.ui

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import com.nnk218.il2cppdumper.util.L
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nnk218.il2cppdumper.R
import com.nnk218.il2cppdumper.apps.ProcessLister
import com.nnk218.il2cppdumper.apps.RunningApp
import com.nnk218.il2cppdumper.export.DumpWorkflow
import com.nnk218.il2cppdumper.export.DumpStager
import com.nnk218.il2cppdumper.export.Exporter
import com.nnk218.il2cppdumper.parser.ParseConfig
import com.nnk218.il2cppdumper.parser.ParsePhase
import com.nnk218.il2cppdumper.parser.ParseProgress
import com.nnk218.il2cppdumper.parser.ParseResult
import com.nnk218.il2cppdumper.parser.Parser
import com.nnk218.il2cppdumper.root.RootChecker
import com.nnk218.il2cppdumper.root.RootStatus
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    var importCopyError by remember { mutableStateOf<String?>(null) }
    val workflow = remember { DumpWorkflow(context) }
    val ws by workflow.state.collectAsState()
    // All-files access lets dumps land in the public /storage/emulated/0/IlCppDump
    // folder; without it they stay in the app-private external dir.
    var allFilesGranted by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    var filesPermTick by remember { mutableIntStateOf(0) }
    val filesPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        allFilesGranted = Environment.isExternalStorageManager()
        filesPermTick++
    }
    LaunchedEffect(filesPermTick) {
        allFilesGranted = withContext(Dispatchers.IO) { Environment.isExternalStorageManager() }
        importRefresh++
    }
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
            importCopyError = null
            if (metaUri == null || binUri == null) return@LaunchedEffect
            importCopyError = workflow.importPair(metaUri, binUri)
            if (importCopyError == null) {
                val destDir = File(Exporter.dumpRoot(context), Exporter.IMPORT_PACKAGE)
                // Publish next to the pair in the app-private dump root. The
                // public Documents dir is not writable here (and root-created
                // files there are unreadable by the app), so both root and
                // non-root flows share this location.
                workflow.parse(Exporter.IMPORT_PACKAGE, destDir, destDir)
            }
            importRefresh++
        }
    }
    val imported = remember(importRefresh) {
        val root = Exporter.dumpRoot(context)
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
        L.d(TAG, "home apps=${apps.size} ${apps.take(8).map { it.label }}")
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
        if (!allFilesGranted) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.all_files_grant_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.all_files_grant_message),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = {
                            filesPermLauncher.launch(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }) {
                            Text(text = stringResource(R.string.all_files_grant_button))
                        }
                    }
                }
            }
        } else {
            item {
                Text(
                    text = stringResource(R.string.all_files_granted),
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusColors.Granted,
                )
            }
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
        items(filtered, key = { "app_${it.packageName}" }, contentType = { "app" }) { app ->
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
                    val canImport = pendingMeta != null && pendingBin != null && !ws.parsing
                    Button(
                        onClick = { importTick++ },
                        enabled = canImport,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.import_do))
                    }
                    if (ws.parsing) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val iphase = ws.parsePhase
                        if (iphase != null) {
                            Text(
                                text = stringResource(R.string.parse_progress, parsePhaseLabel(iphase), (ws.parseFraction * 100).toInt()),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.import_working),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    val ires = ws.parseResult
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
                        val outPath = ws.publishedOut?.absolutePath
                        if (outPath != null) {
                            Text(
                                text = stringResource(R.string.import_saved_to, outPath),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    val ierr2 = importCopyError ?: ws.parseError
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
            items(imported, key = { "import_${it.packageName}" }, contentType = { "import" }) { app ->
                AppRow(app = app, onClick = { onOpenApp(app) })
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun HomeScreenPreview() {
    MaterialTheme {
        HomeScreen(onOpenApp = {})
    }
}
