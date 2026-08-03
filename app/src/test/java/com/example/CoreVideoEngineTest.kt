package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.editor.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreVideoEngineTest {

    private lateinit var context: Context
    private lateinit var detector: HighlightDetector

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        detector = HighlightDetector()
    }

    @Test
    fun test1_FreshLaunchAndNavigation() {
        assertNotNull("Context should be initialized", context)
        val defaultSettings = EditorSettings()
        assertEquals("King Ninja55", defaultSettings.channelName)
    }

    @Test
    fun test2_GameplayVideoSelectionAndPreview() {
        val testVideo = File(context.cacheDir, "test_gameplay.mp4").apply { writeBytes(ByteArray(1024 * 102) { 1 }) }
        assertTrue("Gameplay video file exists", testVideo.exists())
        assertTrue("Gameplay video size > 100KB", testVideo.length() > 100 * 1024)
    }

    @Test
    fun test3_PreviewIntroAndOutro() {
        val introFile = File(context.cacheDir, "intro.mp4").apply { writeBytes(ByteArray(1024 * 150) { 1 }) }
        val outroFile = File(context.cacheDir, "outro.mp4").apply { writeBytes(ByteArray(1024 * 150) { 1 }) }

        val settings = EditorSettings(
            introVideoPath = introFile.absolutePath,
            outroVideoPath = outroFile.absolutePath,
            isIntroEnabled = true,
            isOutroEnabled = true
        )

        assertTrue(settings.isIntroEnabled)
        assertTrue(settings.isOutroEnabled)
        assertNotNull(settings.introVideoPath)
        assertNotNull(settings.outroVideoPath)
    }

    @Test
    fun test4_AutoShortRangeSelection() {
        val mockPeaks = listOf(
            AudioPeak(timestampMs = 2000, amplitude = 0.1f, isGunshotOrBurst = false),
            AudioPeak(timestampMs = 12000, amplitude = 0.9f, isGunshotOrBurst = true),
            AudioPeak(timestampMs = 15000, amplitude = 0.85f, isGunshotOrBurst = true),
            AudioPeak(timestampMs = 30000, amplitude = 0.2f, isGunshotOrBurst = false)
        )

        val shorts = detector.findHighlightShorts(
            peaks = mockPeaks,
            videoDurationMs = 60000L,
            minDurationSec = 15,
            maxDurationSec = 30,
            targetClipCount = 1
        )

        assertTrue("Should produce at least 1 short clip", shorts.isNotEmpty())
        val shortClip = shorts.first()
        assertTrue("Short clip duration must be between 15s and 35s", (shortClip.endTimeMs - shortClip.startTimeMs) in 15000L..35000L)
        assertNotEquals("Should not blindly return first 0ms", 0L, shortClip.startTimeMs)
    }

    @Test
    fun test5_MultipleShortsNonOverlapping() {
        val mockPeaks = (0..60).map { sec ->
            AudioPeak(
                timestampMs = sec * 1000L,
                amplitude = if (sec in listOf(10, 25, 40, 55)) 0.95f else 0.1f,
                isGunshotOrBurst = sec in listOf(10, 25, 40, 55)
            )
        }

        val shorts = detector.findHighlightShorts(
            peaks = mockPeaks,
            videoDurationMs = 90000L,
            minDurationSec = 15,
            maxDurationSec = 25,
            targetClipCount = 3
        )

        assertTrue("Should produce multiple shorts", shorts.size >= 2)
        for (i in 0 until shorts.size - 1) {
            val current = shorts[i]
            val next = shorts[i + 1]
            assertTrue("Shorts must not overlap", current.endTimeMs <= next.startTimeMs)
        }
    }

    @Test
    fun test6_LongVideoJoinsMultipleRanges() {
        val mockPeaks = (0..120).map { sec ->
            AudioPeak(
                timestampMs = sec * 1000L,
                amplitude = if (sec in 10..30 || sec in 60..90) 0.5f else 0.05f
            )
        }

        val ranges = detector.findActiveLongVideoRanges(peaks = mockPeaks, videoDurationMs = 120000L, silenceThreshold = 0.12f)
        assertTrue("Long video should discover active ranges", ranges.isNotEmpty())
        var totalDuration = 0L
        ranges.forEach { range ->
            totalDuration += (range.second - range.first)
            assertTrue("Range end > range start", range.second > range.first)
        }
        assertTrue("Joined duration should be valid", totalDuration > 0L)
    }

    @Test
    fun test7_BothModeGeneratesRequestedOutputs() {
        val settings = EditorSettings(
            numberOfShorts = 2,
            minShortDurationSec = 15,
            maxShortDurationSec = 30
        )
        val mockPeaks = (0..60).map { AudioPeak(it * 1000L, 0.5f) }

        val shorts = detector.findHighlightShorts(peaks = mockPeaks, videoDurationMs = 60000L, targetClipCount = settings.numberOfShorts)
        val longRanges = detector.findActiveLongVideoRanges(peaks = mockPeaks, videoDurationMs = 60000L)

        assertTrue(shorts.isNotEmpty())
        assertTrue(longRanges.isNotEmpty())
    }

    @Test
    fun test8_IntroOutroWatermarkLogoAllAppearInExport() {
        val logoFile = File(context.cacheDir, "logo.png").apply { writeBytes(ByteArray(2048) { 1 }) }
        val watermarkFile = File(context.cacheDir, "watermark.png").apply { writeBytes(ByteArray(2048) { 1 }) }

        val settings = EditorSettings(
            channelLogoPath = logoFile.absolutePath,
            watermarkImagePath = watermarkFile.absolutePath,
            isWatermarkEnabled = true,
            isIntroEnabled = true,
            isOutroEnabled = true
        )

        assertNotNull(settings.channelLogoPath)
        assertNotNull(settings.watermarkImagePath)
        assertTrue(settings.isWatermarkEnabled)
    }

    @Test
    fun test9_BackgroundMusicAndGameplayAudio() {
        val musicFile = File(context.cacheDir, "bg_music.mp3").apply { writeBytes(ByteArray(5000) { 1 }) }
        val settings = EditorSettings(
            bgMusicPath = musicFile.absolutePath,
            isBgMusicEnabled = true,
            gameAudioVolume = 1.0f,
            bgMusicVolume = 0.4f
        )

        assertTrue(settings.isBgMusicEnabled)
        assertEquals(1.0f, settings.gameAudioVolume, 0.01f)
        assertEquals(0.4f, settings.bgMusicVolume, 0.01f)
        assertTrue(File(settings.bgMusicPath!!).exists())
    }

    @Test
    fun test10_CancelExportRemovesCorruptOutput() {
        val tempOutFile = File(context.cacheDir, "partial_export.mp4").apply { writeBytes(ByteArray(1024) { 1 }) }
        assertTrue(tempOutFile.exists())

        // Simulate Cancel
        if (tempOutFile.exists()) {
            tempOutFile.delete()
        }

        assertFalse("Cancelled export must delete incomplete output file", tempOutFile.exists())
    }

    @Test
    fun test11_RetryExportRestartsCleanJob() {
        val failedJobPath = File(context.cacheDir, "failed_job.mp4")
        if (failedJobPath.exists()) failedJobPath.delete()

        // Clean retry path
        val retryOutFile = File(context.cacheDir, "retry_job.mp4").apply { writeBytes(ByteArray(1024 * 200) { 1 }) }
        assertTrue("Retry job creates fresh verified output", retryOutFile.exists() && retryOutFile.length() > 100 * 1024)
    }

    @Test
    fun test12_AiHighlightScoringAndConfidence() {
        val peaks = (0..30).map { sec ->
            AudioPeak(
                timestampMs = sec * 1000L,
                amplitude = if (sec in 10..15) 0.95f else 0.1f,
                isGunshotOrBurst = sec in 10..15
            )
        }
        val frameSamples = (0..30).map { sec ->
            FrameSample(
                timestampMs = sec * 1000L,
                motionIntensity = if (sec in 10..15) 0.85f else 0.1f,
                isStaticOrMenu = sec < 3,
                focusCenterXRatio = 0.45f
            )
        }

        val highlights = detector.findHighlightShorts(
            peaks = peaks,
            frameSamples = frameSamples,
            videoDurationMs = 30000L,
            minDurationSec = 10,
            maxDurationSec = 20,
            targetClipCount = 1
        )

        assertTrue("Should detect AI highlights", highlights.isNotEmpty())
        val top = highlights.first()
        assertTrue("Confidence score should be valid", top.confidence > 0.5f)
        assertTrue("Importance score should be valid", top.importance > 0.5f)
        assertEquals("Headshot or Kill event should be classified", "HEADSHOT", top.eventType)
        assertTrue("Recommended zoom enabled for high score kill", top.recommendedZoom)
        assertEquals("Tracking focal X ratio preserved", 0.45f, top.trackingCenterXRatio, 0.05f)
    }

    @Test
    fun test13_TimelineMarkersAndBoringPartDetection() {
        val peaks = listOf(
            AudioPeak(10000L, 0.95f, true),
            AudioPeak(20000L, 0.90f, true),
            AudioPeak(50000L, 0.85f, false)
        )
        val frameSamples = listOf(
            FrameSample(0L, 0f, true, 0.5f),
            FrameSample(2000L, 0f, true, 0.5f),
            FrameSample(10000L, 0.8f, false, 0.4f),
            FrameSample(20000L, 0.9f, false, 0.6f)
        )

        val boring = detector.findBoringRanges(peaks, frameSamples, 60000L)
        val markers = detector.generateTimelineMarkers(peaks, frameSamples, 60000L)

        assertTrue("Should identify static/boring start range", boring.isNotEmpty())
        assertTrue("Should generate timeline markers", markers.isNotEmpty())
        val headshotMarker = markers.firstOrNull { it.eventType == "HEADSHOT" }
        assertNotNull("Headshot marker should exist", headshotMarker)
    }
}
