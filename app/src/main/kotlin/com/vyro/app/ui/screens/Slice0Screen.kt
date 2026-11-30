package com.vyro.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vyro.app.ui.theme.VyroBackground
import com.vyro.app.ui.theme.VyroDanger
import com.vyro.app.ui.theme.VyroPrimary
import com.vyro.app.ui.theme.VyroSuccess
import com.vyro.app.ui.theme.VyroSurfaceAlt
import com.vyro.app.ui.theme.VyroTextMuted
import com.vyro.app.ui.theme.VyroTextPrimary
import com.vyro.app.video.ExportState
import com.vyro.app.video.NineSixteenExporter

/**
 * Slice 0 harness: a local video in, a hardcoded 9:16 crop out, saved to `Movies/VYRO`.
 * Deliberately has no clip scoring, no transcription and no upload — only the video engine.
 */
@Composable
fun Slice0Screen(onBack: () -> Unit) {
    val context = LocalContext.current
    val exporter = remember { NineSixteenExporter(context) }
    DisposableEffect(Unit) { onDispose { exporter.cancel() } }

    var sourceUri by remember { mutableStateOf<Uri?>(null) }
    var sourceLabel by remember { mutableStateOf("No video selected") }
    var state by remember { mutableStateOf<ExportState>(ExportState.Idle) }

    fun startExport(uri: Uri) {
        state = ExportState.Running(0)
        exporter.export(
            sourceUri = uri,
            onProgress = { percent -> state = ExportState.Running(percent) },
            onFinished = { result ->
                state = result.fold(
                    onSuccess = { ExportState.Done(it) },
                    onFailure = { ExportState.Failed(it.message ?: it::class.java.simpleName) },
                )
            },
        )
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            sourceUri = uri
            sourceLabel = displayName(context, uri)
            state = ExportState.Idle
        }
    }

    // API 26-28 need WRITE_EXTERNAL_STORAGE to publish into shared storage.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val uri = sourceUri
        if (granted && uri != null) {
            startExport(uri)
        } else {
            state = ExportState.Failed("Storage permission denied")
        }
    }

    fun onExportClick() {
        val uri = sourceUri ?: return
        val needsLegacyPermission = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        if (needsLegacyPermission) {
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            startExport(uri)
        }
    }

    Column(
        Modifier.fillMaxSize().background(VyroBackground).verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            VyroChip("Back", onClick = onBack)
            Text("Video engine test", color = VyroTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            "Slice 0 — crops any local video to 9:16 with the Media3 GPU pipeline and saves it to Movies/VYRO.",
            color = VyroTextMuted,
            fontSize = 12.sp,
        )

        VyroCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Source", color = VyroTextMuted, fontSize = 12.sp)
                Text(sourceLabel, color = VyroTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VyroPrimaryButton("Choose video", onClick = { picker.launch(arrayOf("video/*")) })
                    VyroPrimaryButton(
                        "Export 9:16",
                        onClick = ::onExportClick,
                        enabled = sourceUri != null && state !is ExportState.Running,
                    )
                }
            }
        }

        when (val current = state) {
            is ExportState.Idle -> Unit

            is ExportState.Running -> VyroCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Encoding ${current.percent}%", color = VyroPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(
                        progress = current.percent / 100f,
                        color = VyroPrimary,
                        trackColor = VyroSurfaceAlt,
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                    )
                    Text("Cropping to 1080x1920", color = VyroTextMuted, fontSize = 12.sp)
                    VyroPrimaryButton("Cancel", onClick = { exporter.cancel(); state = ExportState.Idle })
                }
            }

            is ExportState.Done -> {
                VyroCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Saved to Movies/VYRO", color = VyroSuccess, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(current.uri.lastPathSegment ?: current.uri.toString(), color = VyroTextMuted, fontSize = 12.sp)
                        VyroPrimaryButton(
                            "Play result",
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(current.uri, "video/mp4")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                runCatching { context.startActivity(intent) }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            is ExportState.Failed -> VyroCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Export failed", color = VyroDanger, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(current.message, color = VyroTextMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

private fun displayName(context: Context, uri: Uri): String {
    val queried = context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    return queried ?: uri.lastPathSegment ?: "Selected video"
}
