package com.stravahud.app.video

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.stravahud.app.hud.ExportResolution
import com.stravahud.app.hud.HudConfig
import com.stravahud.app.hud.HudRenderer
import com.stravahud.app.hud.OverlayBackgroundMode
import com.stravahud.app.telemetry.TelemetryTrack
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportCompletedInfo(
    val galleryUri: Uri,
    val fileName: String,
    val fileSizeBytes: Long
)

@OptIn(UnstableApi::class)
class VideoExporter(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeTransformer: Transformer? = null
    private var progressRunnable: Runnable? = null

    /**
     * Thread-safe double-buffered BitmapOverlay: caches the current frame's presentationTimeUs
     * so getTextureSize() + getTextureId() never redraw twice, while alternating between two
     * pre-allocated Bitmaps across frames so Media3 always re-uploads the updated HUD texture.
     */
    private class HudBitmapOverlay(
        private val track: TelemetryTrack,
        private val hudConfig: HudConfig,
        private val timeOffsetSec: Double,
        private val isBlackBlend: Boolean
    ) : BitmapOverlay() {

        private val renderer = HudRenderer()
        private var videoWidth = 1080
        private var videoHeight = 1920
        private var bitmapA: Bitmap? = null
        private var bitmapB: Bitmap? = null
        private var canvasA: Canvas? = null
        private var canvasB: Canvas? = null
        private var activeBitmap: Bitmap? = null
        private var lastPtsUs: Long = Long.MIN_VALUE
        private var useA = true

        @Synchronized
        override fun configure(videoSize: Size) {
            super.configure(videoSize)
            videoWidth = videoSize.width.coerceAtLeast(2)
            videoHeight = videoSize.height.coerceAtLeast(2)
            lastPtsUs = Long.MIN_VALUE
            activeBitmap = null
            allocateBuffers()
        }

        private fun allocateBuffers() {
            val a = Bitmap.createBitmap(videoWidth, videoHeight, Bitmap.Config.ARGB_8888)
            val b = Bitmap.createBitmap(videoWidth, videoHeight, Bitmap.Config.ARGB_8888)
            bitmapA = a
            bitmapB = b
            canvasA = Canvas(a)
            canvasB = Canvas(b)
        }

        @Synchronized
        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val cached = activeBitmap
            if (cached != null && !cached.isRecycled && presentationTimeUs == lastPtsUs) {
                return cached
            }
            if (bitmapA == null || bitmapB == null || bitmapA!!.isRecycled || bitmapB!!.isRecycled) {
                allocateBuffers()
            }
            val bmp = if (useA) bitmapA!! else bitmapB!!
            val c = if (useA) canvasA!! else canvasB!!
            useA = !useA

            c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val timeSec = (presentationTimeUs / 1_000_000.0) + timeOffsetSec
            val frame = track.sampleAt(timeSec)
            renderer.draw(
                canvas = c,
                width = videoWidth,
                height = videoHeight,
                track = track,
                frame = frame,
                config = hudConfig,
                isBlackBlendMode = isBlackBlend
            )
            activeBitmap = bmp
            lastPtsUs = presentationTimeUs
            return bmp
        }

        @Synchronized
        override fun release() {
            try {
                super.release()
            } catch (_: Throwable) {
            }
            activeBitmap = null
            bitmapA?.recycle()
            bitmapB?.recycle()
            bitmapA = null
            bitmapB = null
            canvasA = null
            canvasB = null
        }
    }

    fun exportVideoWithHud(
        videoUri: Uri,
        track: TelemetryTrack,
        hudConfig: HudConfig,
        syncOffsetSec: Double,
        trimStartSec: Double = 0.0,
        trimEndSec: Double = 0.0,
        videoFullDurationSec: Double = 0.0,
        onProgress: (Int) -> Unit,
        onCompleted: (ExportCompletedInfo) -> Unit,
        onError: (String) -> Unit
    ) {
        // Delay slightly so ExoPlayer in PreviewStage finishes releasing its hardware decoder
        mainHandler.postDelayed({
            try {
                val safeStart = trimStartSec.coerceAtLeast(0.0)
                val isTrimmed = videoFullDurationSec > 0.5 &&
                    (safeStart > 0.05 || (trimEndSec > safeStart + 0.5 && trimEndSec < videoFullDurationSec - 0.05))

                val overlay: TextureOverlay = HudBitmapOverlay(
                    track = track,
                    hudConfig = hudConfig,
                    timeOffsetSec = syncOffsetSec + (if (isTrimmed) safeStart else 0.0),
                    isBlackBlend = false
                )

                val effects = Effects(emptyList(), listOf(OverlayEffect(listOf(overlay))))
                val mediaItemBuilder = MediaItem.Builder().setUri(videoUri)
                if (isTrimmed) {
                    val startMs = (safeStart * 1000.0).toLong().coerceAtLeast(0L)
                    val endMs = (trimEndSec * 1000.0).toLong().coerceAtLeast(startMs + 500L)
                    mediaItemBuilder.setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(startMs)
                            .setEndPositionMs(endMs)
                            .build()
                    )
                }
                val editedItem = EditedMediaItem.Builder(mediaItemBuilder.build())
                    .setEffects(effects)
                    .build()

                val sequence = EditedMediaItemSequence.Builder(editedItem).build()
                val composition = Composition.Builder(sequence)
                    .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                    .build()

                startTransformation(
                    composition = composition,
                    prefix = "StravaHUD_Video",
                    tempFilesToClean = emptyList(),
                    onProgress = onProgress,
                    onCompleted = onCompleted,
                    onError = onError
                )
            } catch (t: Throwable) {
                onError("Gagal menyiapkan render video:\n${t.javaClass.simpleName}: ${t.message}")
            }
        }, 180L)
    }

    fun exportStandaloneOverlay(
        track: TelemetryTrack,
        hudConfig: HudConfig,
        startSec: Double,
        durationSec: Double,
        resolution: ExportResolution,
        fps: Int,
        bgMode: OverlayBackgroundMode,
        onProgress: (Int) -> Unit,
        onCompleted: (ExportCompletedInfo) -> Unit,
        onError: (String) -> Unit
    ) {
        // Generate PNG off the main thread to avoid UI jank/ANR
        Thread {
            val bgFile = try {
                createSolidBackgroundPng(resolution.width, resolution.height, bgMode.bgColorInt)
            } catch (t: Throwable) {
                mainHandler.post {
                    onError("Gagal membuat canvas background:\n${t.javaClass.simpleName}: ${t.message}")
                }
                return@Thread
            }

            mainHandler.post {
                try {
                    val overlay: TextureOverlay = HudBitmapOverlay(
                        track = track,
                        hudConfig = hudConfig,
                        timeOffsetSec = startSec,
                        isBlackBlend = (bgMode == OverlayBackgroundMode.BLACK_SCREEN)
                    )

                    val durationMs = (durationSec.coerceAtLeast(1.0) * 1000.0).toLong()
                    val effects = Effects(emptyList(), listOf(OverlayEffect(listOf(overlay))))
                    val mediaItem = MediaItem.Builder()
                        .setUri(Uri.fromFile(bgFile))
                        .setMimeType(MimeTypes.IMAGE_PNG)
                        .setImageDurationMs(durationMs)
                        .build()

                    val editedItem = EditedMediaItem.Builder(mediaItem)
                        .setFrameRate(fps.coerceIn(24, 60))
                        .setEffects(effects)
                        .build()

                    val sequence = EditedMediaItemSequence.Builder(editedItem).build()
                    val composition = Composition.Builder(sequence).build()

                    startTransformation(
                        composition = composition,
                        prefix = "StravaHUD_Overlay",
                        tempFilesToClean = listOf(bgFile),
                        onProgress = onProgress,
                        onCompleted = onCompleted,
                        onError = onError
                    )
                } catch (t: Throwable) {
                    bgFile.delete()
                    onError("Gagal menyiapkan render overlay:\n${t.javaClass.simpleName}: ${t.message}")
                }
            }
        }.start()
    }

    fun cancel() {
        mainHandler.post {
            cancelInternal()
        }
    }

    private fun startTransformation(
        composition: Composition,
        prefix: String,
        tempFilesToClean: List<File>,
        onProgress: (Int) -> Unit,
        onCompleted: (ExportCompletedInfo) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            cancelInternal()

            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val finalFileName = "${prefix}_${timestamp}.mp4"
            val tempOutput = File(exportDir, finalFileName)
            if (tempOutput.exists()) tempOutput.delete()

            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        stopProgressPolling()
                        activeTransformer = null
                        tempFilesToClean.forEach { it.delete() }

                        Thread {
                            val result = try {
                                val sizeBytes = tempOutput.length()
                                val savedUri = saveVideoToGallery(tempOutput, finalFileName)
                                tempOutput.delete()
                                ExportCompletedInfo(
                                    galleryUri = savedUri,
                                    fileName = finalFileName,
                                    fileSizeBytes = sizeBytes
                                )
                            } catch (_: Throwable) {
                                val fallbackUri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    tempOutput
                                )
                                ExportCompletedInfo(
                                    galleryUri = fallbackUri,
                                    fileName = finalFileName,
                                    fileSizeBytes = tempOutput.length()
                                )
                            }
                            mainHandler.post {
                                onProgress(100)
                                onCompleted(result)
                            }
                        }.start()
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        stopProgressPolling()
                        activeTransformer = null
                        tempFilesToClean.forEach { it.delete() }
                        tempOutput.delete()
                        val causeMsg = exportException.cause?.let {
                            "\nCause: ${it.javaClass.simpleName}: ${it.message}"
                        } ?: ""
                        onError("Render gagal (${exportException.errorCodeName}): ${exportException.message}$causeMsg")
                    }
                })
                .build()

            activeTransformer = transformer
            onProgress(0)

            transformer.start(composition, tempOutput.absolutePath)
            startProgressPolling(transformer, onProgress)
        } catch (t: Throwable) {
            stopProgressPolling()
            activeTransformer = null
            tempFilesToClean.forEach { it.delete() }
            val cause = t.cause?.let { "\nCause: ${it.javaClass.simpleName}: ${it.message}" } ?: ""
            onError("Gagal memulai encoder:\n${t.javaClass.simpleName}: ${t.message}$cause")
        }
    }

    private fun cancelInternal() {
        stopProgressPolling()
        try {
            activeTransformer?.cancel()
        } catch (_: Throwable) {
        }
        activeTransformer = null
    }

    private fun startProgressPolling(transformer: Transformer, onProgress: (Int) -> Unit) {
        val holder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                if (activeTransformer !== transformer) return
                try {
                    val state = transformer.getProgress(holder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(holder.progress.coerceIn(0, 99))
                    }
                } catch (_: Throwable) {
                }
                mainHandler.postDelayed(this, 180L)
            }
        }
        progressRunnable = runnable
        mainHandler.postDelayed(runnable, 180L)
    }

    private fun stopProgressPolling() {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
    }

    private fun createSolidBackgroundPng(width: Int, height: Int, colorInt: Int): File {
        val bgFile = File(context.cacheDir, "hud_bg_${width}x${height}_${colorInt}.png")
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(colorInt)
        FileOutputStream(bgFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return bgFile
    }

    private fun saveVideoToGallery(sourceFile: File, displayName: String): Uri {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/StravaHUD")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore insert gagal")

            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            } ?: throw IllegalStateException("OutputStream MediaStore null")

            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } else {
            @Suppress("DEPRECATION")
            val moviesDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                "StravaHUD"
            ).apply { mkdirs() }
            val destFile = File(moviesDir, displayName)
            sourceFile.copyTo(destFile, overwrite = true)
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.TITLE, displayName)
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.DATA, destFile.absolutePath)
            }
            return resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
        }
    }
}
