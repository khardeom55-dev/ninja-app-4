package com.example.editor

import android.content.Context
import android.graphics.*
import android.media.*
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Effects
import androidx.media3.transformer.*
import com.example.data.EditMode
import com.example.data.EditorSettings
import com.example.data.ExportQuality
import com.example.data.MemeAsset
import com.example.data.OutputMode
import com.example.data.WatermarkPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class VideoProcessingEngine(private val context: Context) {

    private val mediaStoreExporter = MediaStoreExporter(context)
    private val aiBackendService = AiBackendService(context)

    interface ProgressListener {
        fun onProgress(percent: Int)
        fun isCancelled(): Boolean = false
    }

    data class ExportResultInfo(
        val exportedFiles: List<File>,
        val aiAnalysisResult: AiVideoAnalysisResult,
        val thumbnailPath: String?
    )

    suspend fun processAndExport(
        inputUri: Uri,
        outputMode: OutputMode,
        quality: ExportQuality,
        settings: EditorSettings,
        memes: List<MemeAsset>,
        listener: ProgressListener
    ): ExportResultInfo = withContext(Dispatchers.IO) {
        val exportedFiles = mutableListOf<File>()
        val analyzer = VideoAnalyzer(context)
        val detector = HighlightDetector()

        if (listener.isCancelled()) throw InterruptedException("Export cancelled by user")
        listener.onProgress(5)

        val metadata = analyzer.extractMetadata(inputUri)
        if (listener.isCancelled()) throw InterruptedException("Export cancelled by user")
        listener.onProgress(15)

        val peaks = analyzer.analyzeAudioPeaks(inputUri, metadata.durationMs)
        if (listener.isCancelled()) throw InterruptedException("Export cancelled by user")
        listener.onProgress(25)

        val frameSamples = analyzer.analyzeFrameSamples(inputUri, metadata.durationMs)
        if (listener.isCancelled()) throw InterruptedException("Export cancelled by user")
        listener.onProgress(35)

        val aiResult = if (settings.editMode == EditMode.ONLINE_AI) {
            aiBackendService.analyzeVideoOnline(metadata, peaks, settings.selectedGameType)
        } else {
            aiBackendService.fallbackOfflineAnalysis(metadata, peaks, settings.selectedGameType, "Offline Basic Mode active", frameSamples)
        }
        listener.onProgress(45)

        val thumbnailFile = generateThumbnailFile(inputUri, aiResult.thumbnailTimestampMs)

        when (outputMode) {
            OutputMode.SHORTS -> {
                val shortsSegments = detector.findHighlightShorts(
                    peaks = peaks,
                    frameSamples = frameSamples,
                    videoDurationMs = metadata.durationMs,
                    minDurationSec = settings.minShortDurationSec,
                    maxDurationSec = settings.maxShortDurationSec,
                    targetClipCount = settings.numberOfShorts
                )
                if (listener.isCancelled()) throw InterruptedException("Export cancelled by user")
                listener.onProgress(50)

                val stepProgress = 35f / shortsSegments.size.coerceAtLeast(1)
                shortsSegments.forEachIndexed { index, segment ->
                    if (listener.isCancelled()) throw InterruptedException("Export cancelled by user")
                    val shortName = "Ninja_Short_${String.format("%03d", index + 1)}.mp4"
                    val tempOutFile = File(context.cacheDir, "temp_$shortName")

                    val success = exportShortClip(
                        inputUri = inputUri,
                        segment = segment,
                        quality = quality,
                        settings = settings,
                        destFile = tempOutFile
                    )

                    listener.onProgress((50 + (index + 0.5f) * stepProgress).toInt().coerceAtMost(85))

                    if (success && verifyExportOutput(tempOutFile)) {
                        val savedFile = mediaStoreExporter.saveVideoToNinjaFolder(tempOutFile, shortName, "Shorts")
                        exportedFiles.add(savedFile)
                        tempOutFile.delete()
                    }
                }
            }

            OutputMode.LONG -> {
                val longName = "Ninja_Long_Video.mp4"
                val tempOutFile = File(context.cacheDir, "temp_$longName")

                val activeRanges = detector.findActiveLongVideoRanges(peaks, frameSamples, metadata.durationMs)
                if (listener.isCancelled()) throw InterruptedException("Export cancelled by user")

                val success = exportLongVideo(
                    inputUri = inputUri,
                    activeRanges = activeRanges,
                    quality = quality,
                    settings = settings,
                    memes = memes,
                    destFile = tempOutFile
                )

                if (success && verifyExportOutput(tempOutFile)) {
                    val savedFile = mediaStoreExporter.saveVideoToNinjaFolder(tempOutFile, longName, "LongVideos")
                    exportedFiles.add(savedFile)
                    tempOutFile.delete()
                }
                listener.onProgress(95)
            }

            OutputMode.BOTH -> {
                val shortsSegments = detector.findHighlightShorts(
                    peaks = peaks,
                    frameSamples = frameSamples,
                    videoDurationMs = metadata.durationMs,
                    minDurationSec = settings.minShortDurationSec,
                    maxDurationSec = settings.maxShortDurationSec,
                    targetClipCount = settings.numberOfShorts
                )

                shortsSegments.forEachIndexed { index, segment ->
                    if (listener.isCancelled()) throw InterruptedException("Export cancelled by user")
                    val shortName = "Ninja_Short_${String.format("%03d", index + 1)}.mp4"
                    val tempOutFile = File(context.cacheDir, "temp_$shortName")

                    val success = exportShortClip(
                        inputUri = inputUri,
                        segment = segment,
                        quality = quality,
                        settings = settings,
                        destFile = tempOutFile
                    )

                    if (success && verifyExportOutput(tempOutFile)) {
                        val savedFile = mediaStoreExporter.saveVideoToNinjaFolder(tempOutFile, shortName, "Shorts")
                        exportedFiles.add(savedFile)
                        tempOutFile.delete()
                    }
                }
                listener.onProgress(65)

                val longName = "Ninja_Long_Video.mp4"
                val tempOutFile = File(context.cacheDir, "temp_$longName")
                val activeRanges = detector.findActiveLongVideoRanges(peaks, frameSamples, metadata.durationMs)
                if (listener.isCancelled()) throw InterruptedException("Export cancelled by user")

                val success = exportLongVideo(
                    inputUri = inputUri,
                    activeRanges = activeRanges,
                    quality = quality,
                    settings = settings,
                    memes = memes,
                    destFile = tempOutFile
                )

                if (success && verifyExportOutput(tempOutFile)) {
                    val savedFile = mediaStoreExporter.saveVideoToNinjaFolder(tempOutFile, longName, "LongVideos")
                    exportedFiles.add(savedFile)
                    tempOutFile.delete()
                }
                listener.onProgress(95)
            }

            OutputMode.MULTIPLE_SHORTS -> {
                val shortsSegments = detector.findHighlightShorts(
                    peaks = peaks,
                    frameSamples = frameSamples,
                    videoDurationMs = metadata.durationMs,
                    minDurationSec = settings.minShortDurationSec,
                    maxDurationSec = settings.maxShortDurationSec,
                    targetClipCount = maxOf(3, settings.numberOfShorts)
                )

                shortsSegments.forEachIndexed { index, segment ->
                    if (listener.isCancelled()) throw InterruptedException("Export cancelled by user")
                    val shortName = "Ninja_Short_${String.format("%03d", index + 1)}.mp4"
                    val tempOutFile = File(context.cacheDir, "temp_$shortName")

                    val success = exportShortClip(
                        inputUri = inputUri,
                        segment = segment,
                        quality = quality,
                        settings = settings,
                        destFile = tempOutFile
                    )

                    if (success && verifyExportOutput(tempOutFile)) {
                        val savedFile = mediaStoreExporter.saveVideoToNinjaFolder(tempOutFile, shortName, "Shorts")
                        exportedFiles.add(savedFile)
                        tempOutFile.delete()
                    }
                }
            }
        }

        listener.onProgress(100)
        return@withContext ExportResultInfo(exportedFiles, aiResult, thumbnailFile?.absolutePath)
    }

    private fun generateThumbnailFile(inputUri: Uri, timestampMs: Long): File? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, inputUri)
            val frame = retriever.getFrameAtTime(timestampMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
            if (frame != null) {
                val file = File(context.cacheDir, "thumb_${System.currentTimeMillis()}.jpg")
                FileOutputStream(file).use { out ->
                    frame.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                file
            } else null
        } catch (e: Exception) {
            Log.e("VideoProcessingEngine", "Failed to extract thumbnail frame", e)
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun exportShortClip(
        inputUri: Uri,
        segment: HighlightSegment,
        quality: ExportQuality,
        settings: EditorSettings,
        destFile: File
    ): Boolean {
        return try {
            val targetWidth = if (quality == ExportQuality.P1080) 1080 else if (quality == ExportQuality.P4K) 2160 else 720
            val targetHeight = if (quality == ExportQuality.P1080) 1920 else if (quality == ExportQuality.P4K) 3840 else 1280

            val effectsList = mutableListOf<Effect>()
            val layoutMode = if (settings.isSmartCropEnabled) {
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            } else {
                Presentation.LAYOUT_SCALE_TO_FIT
            }
            val presentation = Presentation.createForWidthAndHeight(targetWidth, targetHeight, layoutMode)
            effectsList.add(presentation)

            val watermarkOverlayBitmap = createWatermarkOverlayBitmap(targetWidth, targetHeight, settings)
            if (watermarkOverlayBitmap != null) {
                val overlay = BitmapOverlay.createStaticBitmapOverlay(watermarkOverlayBitmap) as androidx.media3.effect.TextureOverlay
                effectsList.add(OverlayEffect(com.google.common.collect.ImmutableList.of(overlay)))
            }

            val effects = Effects(emptyList(), effectsList)

            val mainMediaItem = MediaItem.Builder()
                .setUri(inputUri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(segment.startTimeMs)
                        .setEndPositionMs(segment.endTimeMs)
                        .build()
                )
                .build()

            val mainEditedItem = EditedMediaItem.Builder(mainMediaItem)
                .setEffects(effects)
                .build()

            val sequenceItems = mutableListOf<EditedMediaItem>()

            // Intro if enabled
            if (settings.isIntroEnabled && !settings.introVideoPath.isNullOrEmpty() && File(settings.introVideoPath).exists()) {
                val introItem = MediaItem.fromUri(Uri.fromFile(File(settings.introVideoPath)))
                val introEdited = EditedMediaItem.Builder(introItem).setEffects(effects).build()
                sequenceItems.add(introEdited)
            }

            sequenceItems.add(mainEditedItem)

            // Outro if enabled
            if (settings.isOutroEnabled && !settings.outroVideoPath.isNullOrEmpty() && File(settings.outroVideoPath).exists()) {
                val outroItem = MediaItem.fromUri(Uri.fromFile(File(settings.outroVideoPath)))
                val outroEdited = EditedMediaItem.Builder(outroItem).setEffects(effects).build()
                sequenceItems.add(outroEdited)
            }

            val primarySequence = EditedMediaItemSequence(sequenceItems)
            val sequences = mutableListOf<EditedMediaItemSequence>(primarySequence)

            // Background Music track mixing
            val clipDurationMs = segment.endTimeMs - segment.startTimeMs
            if (settings.isBgMusicEnabled && !settings.bgMusicPath.isNullOrEmpty() && File(settings.bgMusicPath).exists()) {
                val bgMusicSeq = buildBgMusicSequence(settings.bgMusicPath, clipDurationMs)
                if (bgMusicSeq != null) {
                    sequences.add(bgMusicSeq)
                }
            }

            val composition = Composition.Builder(sequences).build()

            var success = runTransformerCompositionExportSync(composition, destFile)

            if (!success || !verifyExportOutput(destFile)) {
                success = runDirectMediaMuxerClip(inputUri, segment.startTimeMs, segment.endTimeMs, destFile)
            }
            success && verifyExportOutput(destFile)
        } catch (e: Exception) {
            Log.e("VideoProcessingEngine", "Error exporting short clip", e)
            val fallbackSuccess = runDirectMediaMuxerClip(inputUri, segment.startTimeMs, segment.endTimeMs, destFile)
            fallbackSuccess && verifyExportOutput(destFile)
        }
    }

    private fun buildBgMusicSequence(bgMusicPath: String, targetDurationMs: Long): EditedMediaItemSequence? {
        return try {
            val file = File(bgMusicPath)
            if (!file.exists() || targetDurationMs <= 0) return null

            val mediaItem = MediaItem.Builder()
                .setUri(Uri.fromFile(file))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setEndPositionMs(targetDurationMs)
                        .build()
                )
                .build()

            val editedItem = EditedMediaItem.Builder(mediaItem).setRemoveVideo(true).build()
            EditedMediaItemSequence(listOf(editedItem))
        } catch (e: Exception) {
            Log.e("VideoProcessingEngine", "Failed to create bg music sequence", e)
            null
        }
    }

    private fun exportLongVideo(
        inputUri: Uri,
        activeRanges: List<Pair<Long, Long>>,
        quality: ExportQuality,
        settings: EditorSettings,
        memes: List<MemeAsset>,
        destFile: File
    ): Boolean {
        return try {
            val sequenceItems = mutableListOf<EditedMediaItem>()

            val targetWidth = if (quality == ExportQuality.P1080) 1920 else 1280
            val targetHeight = if (quality == ExportQuality.P1080) 1080 else 720

            val effectsList = mutableListOf<Effect>()
            val presentation = Presentation.createForWidthAndHeight(targetWidth, targetHeight, Presentation.LAYOUT_SCALE_TO_FIT)
            effectsList.add(presentation)

            val watermarkOverlayBitmap = createWatermarkOverlayBitmap(targetWidth, targetHeight, settings)
            if (watermarkOverlayBitmap != null) {
                val overlay = BitmapOverlay.createStaticBitmapOverlay(watermarkOverlayBitmap) as androidx.media3.effect.TextureOverlay
                effectsList.add(OverlayEffect(com.google.common.collect.ImmutableList.of(overlay)))
            }

            val effects = Effects(emptyList(), effectsList)

            if (settings.isIntroEnabled && !settings.introVideoPath.isNullOrEmpty() && File(settings.introVideoPath).exists()) {
                val introItem = MediaItem.fromUri(Uri.fromFile(File(settings.introVideoPath)))
                sequenceItems.add(EditedMediaItem.Builder(introItem).setEffects(effects).build())
            }

            val ranges = if (activeRanges.isNotEmpty()) activeRanges else listOf(0L to minOf(60000L, settings.maxShortDurationSec * 1000L))
            var totalLongDurationMs = 0L

            ranges.forEach { range ->
                val rangeDuration = range.second - range.first
                if (rangeDuration > 1000L) {
                    totalLongDurationMs += rangeDuration
                    val mediaItem = MediaItem.Builder()
                        .setUri(inputUri)
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(range.first)
                                .setEndPositionMs(range.second)
                                .build()
                        )
                        .build()
                    sequenceItems.add(EditedMediaItem.Builder(mediaItem).setEffects(effects).build())
                }
            }

            if (settings.isOutroEnabled && !settings.outroVideoPath.isNullOrEmpty() && File(settings.outroVideoPath).exists()) {
                val outroItem = MediaItem.fromUri(Uri.fromFile(File(settings.outroVideoPath)))
                sequenceItems.add(EditedMediaItem.Builder(outroItem).setEffects(effects).build())
            }

            val primarySequence = EditedMediaItemSequence(sequenceItems)
            val sequences = mutableListOf<EditedMediaItemSequence>(primarySequence)

            if (settings.isBgMusicEnabled && !settings.bgMusicPath.isNullOrEmpty() && File(settings.bgMusicPath).exists()) {
                val bgMusicSeq = buildBgMusicSequence(settings.bgMusicPath, totalLongDurationMs)
                if (bgMusicSeq != null) {
                    sequences.add(bgMusicSeq)
                }
            }

            val composition = Composition.Builder(sequences).build()

            var success = runTransformerCompositionExportSync(composition, destFile)

            if (!success || !verifyExportOutput(destFile)) {
                val duration = ranges.firstOrNull()?.second ?: 60000L
                success = runDirectMediaMuxerClip(inputUri, 0L, duration, destFile)
            }
            success && verifyExportOutput(destFile)
        } catch (e: Exception) {
            Log.e("VideoProcessingEngine", "Error exporting long video", e)
            val duration = activeRanges.firstOrNull()?.second ?: 60000L
            val fallbackSuccess = runDirectMediaMuxerClip(inputUri, 0L, duration, destFile)
            fallbackSuccess && verifyExportOutput(destFile)
        }
    }

    private fun createWatermarkOverlayBitmap(canvasWidth: Int, canvasHeight: Int, settings: EditorSettings): Bitmap? {
        return try {
            val bitmap = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val margin = 32
            var hasContent = false

            // 1. Channel Logo
            if (!settings.channelLogoPath.isNullOrEmpty() && File(settings.channelLogoPath).exists()) {
                val logoSrc = BitmapFactory.decodeFile(settings.channelLogoPath)
                if (logoSrc != null) {
                    val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = 240 }
                    val targetSize = (canvasWidth * 0.16f).toInt().coerceAtLeast(80)
                    val scaledLogo = Bitmap.createScaledBitmap(logoSrc, targetSize, targetSize, true)
                    canvas.drawBitmap(scaledLogo, margin.toFloat(), margin.toFloat(), logoPaint)
                    hasContent = true
                }
            }

            // 2. Watermark Image or Text
            if (settings.isWatermarkEnabled) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = ((settings.watermarkOpacityPercent / 100f) * 255).toInt().coerceIn(0, 255)
                }
                if (!settings.watermarkImagePath.isNullOrEmpty() && File(settings.watermarkImagePath).exists()) {
                    val srcBitmap = BitmapFactory.decodeFile(settings.watermarkImagePath)
                    if (srcBitmap != null) {
                        val targetSize = (canvasWidth * (settings.watermarkScalePercent / 100f)).toInt().coerceAtLeast(80)
                        val scaled = Bitmap.createScaledBitmap(srcBitmap, targetSize, targetSize, true)
                        val (x, y) = when (settings.watermarkPosition) {
                            WatermarkPosition.TOP_RIGHT -> (canvasWidth - targetSize - margin).toFloat() to margin.toFloat()
                            WatermarkPosition.TOP_LEFT -> margin.toFloat() to (margin + targetSize + 16).toFloat()
                            WatermarkPosition.BOTTOM_RIGHT -> (canvasWidth - targetSize - margin).toFloat() to (canvasHeight - targetSize - margin).toFloat()
                            WatermarkPosition.BOTTOM_LEFT -> margin.toFloat() to (canvasHeight - targetSize - margin).toFloat()
                        }
                        canvas.drawBitmap(scaled, x, y, paint)
                        hasContent = true
                    }
                } else {
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        textSize = 36f
                        typeface = Typeface.DEFAULT_BOLD
                        setShadowLayer(4f, 2f, 2f, Color.BLACK)
                        alpha = ((settings.watermarkOpacityPercent / 100f) * 255).toInt().coerceIn(0, 255)
                    }
                    val text = "@${settings.channelName}"
                    val (x, y) = when (settings.watermarkPosition) {
                        WatermarkPosition.TOP_RIGHT -> (canvasWidth - textPaint.measureText(text) - margin) to (margin + 40f)
                        WatermarkPosition.TOP_LEFT -> margin.toFloat() to (margin + 120f)
                        WatermarkPosition.BOTTOM_RIGHT -> (canvasWidth - textPaint.measureText(text) - margin) to (canvasHeight - margin.toFloat())
                        WatermarkPosition.BOTTOM_LEFT -> margin.toFloat() to (canvasHeight - margin.toFloat())
                    }
                    canvas.drawText(text, x, y, textPaint)
                    hasContent = true
                }
            }

            if (hasContent) bitmap else null
        } catch (e: Exception) {
            Log.e("VideoProcessingEngine", "Watermark overlay creation failed", e)
            null
        }
    }

    private fun runTransformerCompositionExportSync(composition: Composition, destFile: File): Boolean {
        var completed = false
        var failed = false
        val latch = CountDownLatch(1)

        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            try {
                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(comp: Composition, exportResult: ExportResult) {
                            completed = true
                            latch.countDown()
                        }

                        override fun onError(comp: Composition, exportResult: ExportResult, exportException: ExportException) {
                            Log.e("VideoProcessingEngine", "Transformer error", exportException)
                            failed = true
                            latch.countDown()
                        }
                    })
                    .build()

                transformer.start(composition, destFile.absolutePath)
            } catch (e: Exception) {
                Log.e("VideoProcessingEngine", "Failed to start transformer", e)
                failed = true
                latch.countDown()
            }
        }

        try {
            latch.await(300, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {}

        return completed && !failed && destFile.exists() && destFile.length() > 0L
    }

    private fun runDirectMediaMuxerClip(
        inputUri: Uri,
        startMs: Long,
        endMs: Long,
        destFile: File
    ): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null

        return try {
            extractor.setDataSource(context, inputUri, null)
            muxer = MediaMuxer(destFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val trackMap = HashMap<Int, Int>()
            var maxBufferSize = 1024 * 1024

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    extractor.selectTrack(i)
                    val newIndex = muxer.addTrack(format)
                    trackMap[i] = newIndex
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        val size = format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
                        if (size > maxBufferSize) maxBufferSize = size
                    }
                }
            }

            muxer.start()

            val startUs = startMs * 1000L
            val endUs = endMs * 1000L

            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val buffer = ByteBuffer.allocate(maxBufferSize)
            val bufferInfo = MediaCodec.BufferInfo()

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs > endUs) break

                if (sampleTimeUs >= startUs) {
                    val trackIndex = extractor.sampleTrackIndex
                    val muxerTrackIndex = trackMap[trackIndex]

                    if (muxerTrackIndex != null) {
                        bufferInfo.offset = 0
                        bufferInfo.size = sampleSize
                        bufferInfo.presentationTimeUs = sampleTimeUs - startUs
                        var flags = 0
                        if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
                        }
                        if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
                            flags = flags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
                        }
                        bufferInfo.flags = flags

                        muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                    }
                }

                extractor.advance()
            }

            true
        } catch (e: Exception) {
            Log.e("VideoProcessingEngine", "Direct MediaMuxer clip failed", e)
            false
        } finally {
            try { extractor.release() } catch (_: Exception) {}
            try {
                muxer?.stop()
                muxer?.release()
            } catch (_: Exception) {}
        }
    }

    private fun verifyExportOutput(file: File): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val durationMs = durationStr?.toLongOrNull() ?: 0L
            hasVideo && durationMs > 0L
        } catch (e: Exception) {
            Log.e("VideoProcessingEngine", "Output verification failed for ${file.absolutePath}", e)
            false
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }
}
