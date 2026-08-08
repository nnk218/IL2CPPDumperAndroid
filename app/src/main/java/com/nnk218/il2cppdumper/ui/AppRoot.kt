package com.nnk218.il2cppdumper.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nnk218.il2cppdumper.MainActivity
import com.nnk218.il2cppdumper.R
import com.nnk218.il2cppdumper.apps.RunningApp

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

