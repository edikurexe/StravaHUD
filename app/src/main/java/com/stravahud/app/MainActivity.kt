package com.stravahud.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stravahud.app.hud.SportCategory
import com.stravahud.app.ui.ExportState
import com.stravahud.app.ui.ExportTab
import com.stravahud.app.ui.MainViewModel
import com.stravahud.app.ui.MediaSyncTab
import com.stravahud.app.ui.PreviewStage
import com.stravahud.app.ui.StylePresetTab
import com.stravahud.app.ui.WidgetsTuningTab
import com.stravahud.app.ui.theme.BgCard
import com.stravahud.app.ui.theme.BgDeep
import com.stravahud.app.ui.theme.BgSurface
import com.stravahud.app.ui.theme.InstaCyan
import com.stravahud.app.ui.theme.StravaHudTheme
import com.stravahud.app.ui.theme.StravaOrange
import com.stravahud.app.ui.theme.TextPrimary
import com.stravahud.app.ui.theme.TextSecondary
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashReporter.install(this)
        val previousCrash = CrashReporter.consumeLastCrash(this)
        setContent {
            StravaHudTheme {
                StravaHudApp(initialCrashLog = previousCrash)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StravaHudApp(
    initialCrashLog: String? = null,
    vm: MainViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var crashLogToShow by remember { mutableStateOf(initialCrashLog) }

    // File pickers
    val telemetryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            vm.loadTelemetryUri(uri)
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            vm.loadVideoUri(uri)
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearSnackbar()
        }
    }

    val tabs = listOf(
        Pair("Media & Sync", Icons.Default.VideoLibrary),
        Pair("Gaya HUD", Icons.Default.Palette),
        Pair("Widget", Icons.Default.Tune),
        Pair("Export", Icons.Default.Download)
    )

    Scaffold(
        containerColor = BgDeep,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BgSurface,
                    titleContentColor = TextPrimary
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = StravaOrange,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "StravaHUD Studio",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = if (state.sportCategory == SportCategory.RUNNING) {
                                    "Mode Lari · Pace, HR Zone & KM Splits"
                                } else {
                                    "Mode Sepeda · Telemetry Video Overlay"
                                },
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                },
                actions = {
                    Button(
                        onClick = { selectedTab = 3 },
                        colors = ButtonDefaults.buttonColors(containerColor = StravaOrange),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Text("Export", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = BgSurface) {
                tabs.forEachIndexed { idx, (label, icon) ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = StravaOrange,
                            selectedTextColor = StravaOrange,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary,
                            indicatorColor = StravaOrange.copy(alpha = 0.16f)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top Pinned Live Preview Stage
            PreviewStage(
                state = state,
                onTogglePlay = { vm.togglePlayPause() },
                onSeek = { vm.setPreviewPosition(it) },
                onPickVideo = {
                    videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                }
            )

            // Active Editor Panel
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(BgDeep)
            ) {
                when (selectedTab) {
                    0 -> MediaSyncTab(
                        state = state,
                        vm = vm,
                        onImportTelemetry = { telemetryPicker.launch(arrayOf("*/*")) },
                        onPickVideo = {
                            videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        }
                    )

                    1 -> StylePresetTab(state = state, vm = vm)
                    2 -> WidgetsTuningTab(state = state, vm = vm)
                    3 -> ExportTab(state = state, vm = vm)
                }

                if (state.isLoadingFile) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xAA000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = StravaOrange)
                    }
                }
            }
        }
    }

    // Export Progress / Result / Error Dialogs
    when (val exp = state.exportState) {
        is ExportState.Exporting -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = BgCard,
                title = { Text("Merender Video HUD...", color = TextPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Menggunakan hardware encoder Media3 agar cepat & jernih.",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                        LinearProgressIndicator(
                            progress = { (exp.progress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                            color = StravaOrange,
                            trackColor = BgSurface
                        )
                        Text(
                            text = "${exp.progress}%",
                            color = InstaCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { vm.cancelExport() }) {
                        Text("Batalkan", color = Color(0xFFFF453A))
                    }
                }
            )
        }

        is ExportState.Success -> {
            val sizeMb = exp.info.fileSizeBytes / (1024.0 * 1024.0)
            AlertDialog(
                onDismissRequest = { vm.dismissExportDialog() },
                containerColor = BgCard,
                icon = {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF32D74B),
                        modifier = Modifier.size(36.dp)
                    )
                },
                title = { Text("Export Berhasil!", color = TextPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = exp.info.fileName,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = String.format(Locale.US, "Ukuran: %.2f MB  •  Tersimpan di Movies/StravaHUD", sizeMb),
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "video/mp4"
                                putExtra(Intent.EXTRA_STREAM, exp.info.galleryUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Bagikan Video HUD"))
                        }) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Bagikan")
                        }
                        Button(
                            onClick = {
                                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(exp.info.galleryUri, "video/mp4")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                try {
                                    context.startActivity(viewIntent)
                                } catch (_: Exception) {
                                }
                                vm.dismissExportDialog()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = StravaOrange)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Putar")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { vm.dismissExportDialog() }) {
                        Text("Tutup", color = TextSecondary)
                    }
                }
            )
        }

        is ExportState.Error -> {
            AlertDialog(
                onDismissRequest = { vm.dismissExportDialog() },
                containerColor = BgCard,
                icon = {
                    Icon(
                        Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFFF453A),
                        modifier = Modifier.size(34.dp)
                    )
                },
                title = { Text("Export Gagal", color = TextPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text = exp.message,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    )
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            clipboard.setText(AnnotatedString(exp.message))
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Salin Log")
                        }
                        Button(
                            onClick = { vm.dismissExportDialog() },
                            colors = ButtonDefaults.buttonColors(containerColor = StravaOrange)
                        ) {
                            Text("OK")
                        }
                    }
                }
            )
        }

        ExportState.Idle -> Unit
    }

    crashLogToShow?.let { crashText ->
        AlertDialog(
            onDismissRequest = { crashLogToShow = null },
            containerColor = BgCard,
            title = { Text("Log Crash Sebelumnya", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = crashText.take(2500),
                    color = TextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(crashText))
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Salin")
                    }
                    Button(
                        onClick = { crashLogToShow = null },
                        colors = ButtonDefaults.buttonColors(containerColor = StravaOrange)
                    ) {
                        Text("Tutup")
                    }
                }
            }
        )
    }
}
