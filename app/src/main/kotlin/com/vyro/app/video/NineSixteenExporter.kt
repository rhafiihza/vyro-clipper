package com.vyro.app.video

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import kotlin.concurrent.thread

/** UI state for a single export run. */
sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val percent: Int) : ExportState
    data class Done(val uri: Uri) : ExportState
    data class Failed(val message: String) : ExportState
}

/**
 * Slice 0 of the Android port: prove the video engine before any other pipeline work.
 *
 * One local MP4 in, one hardcoded 9:16 MP4 out, written to `Movies/VYRO` through MediaStore.
 * The crop is a static centre crop done by the GPU during decode/encode, so there is no
 * rawvideo pipe and no FFmpeg dependency.
 */
@OptIn(UnstableApi::class)
class NineSixteenExporter(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null
    private var progressPoller: Runnable? = null

    /** Cancels the running export, if any. Safe to call at any time. */
    fun cancel() {
        progressPoller?.let { mainHandler.removeCallbacks(it) }
        progressPoller = null
        transformer?.cancel()
        transformer = null
    }

    /**
     * Exports [sourceUri] as a 1080x1920 centre-cropped MP4.
     *
     * [onProgress] and [onFinished] are invoked on the main thread. [onFinished] carries the
     * MediaStore URI of the saved clip, or the failure that stopped the export.
     */
    fun export(
        sourceUri: Uri,
        onProgress: (Int) -> Unit,
        onFinished: (Result<Uri>) -> Unit,
    ) {
        cancel()

        // Transformer writes to a plain file, so export to the cache and publish to MediaStore after.
        val tempFile = File(context.cacheDir, "vyro_slice0_${System.currentTimeMillis()}.mp4")

        val editedMediaItem = EditedMediaItem.Builder(MediaItem.fromUri(sourceUri))
            .setEffects(
                Effects(
                    /* audioProcessors = */ emptyList<AudioProcessor>(),
                    /* videoEffects = */ listOf(
                        Presentation.createForWidthAndHeight(
                            OUTPUT_WIDTH,
                            OUTPUT_HEIGHT,
                            Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
                        )
                    ),
                )
            )
            .build()

        val built = Transformer.Builder(context)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    thread {
                        val published = runCatching { publishToMediaStore(tempFile) }
                        tempFile.delete()
                        mainHandler.post {
                            onFinished(published.mapCatching { it })
                            transformer = null
                            progressPoller?.let { mainHandler.removeCallbacks(it) }
                            progressPoller = null
                        }
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    tempFile.delete()
                    mainHandler.post {
                        onFinished(Result.failure(exportException))
                        transformer = null
                        progressPoller?.let { mainHandler.removeCallbacks(it) }
                        progressPoller = null
                    }
                }
            })
            .build()

        transformer = built
        built.start(editedMediaItem, tempFile.absolutePath)

        val poller = object : Runnable {
            override fun run() {
                val current = transformer ?: return
                val holder = ProgressHolder()
                if (current.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(holder.progress.coerceIn(0, 100))
                }
                mainHandler.postDelayed(this, PROGRESS_INTERVAL_MS)
            }
        }
        progressPoller = poller
        mainHandler.postDelayed(poller, PROGRESS_INTERVAL_MS)
    }

    /**
     * Copies the finished file into the shared video collection and clears the pending flag,
     * so it shows up in the gallery and survives app uninstall.
     */
    private fun publishToMediaStore(file: File): Uri {
        val resolver = context.contentResolver
        val displayName = "VYRO_9x16_${System.currentTimeMillis()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/VYRO")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val target = resolver.insert(collection, values)
            ?: throw IllegalStateException("Could not create the output entry in MediaStore")

        try {
            file.inputStream().use { input ->
                val output = resolver.openOutputStream(target)
                    ?: throw IllegalStateException("Could not open the MediaStore output stream")
                output.use { input.copyTo(it) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    target,
                    ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
            }
        } catch (error: Throwable) {
            resolver.delete(target, null, null)
            throw error
        }

        return target
    }

    companion object {
        const val OUTPUT_WIDTH = 1080
        const val OUTPUT_HEIGHT = 1920
        private const val PROGRESS_INTERVAL_MS = 200L
    }
}
