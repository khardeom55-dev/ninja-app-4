package com.example.editor

import kotlin.math.max
import kotlin.math.min

class HighlightDetector {

    private val hookTemplates = listOf(
        "INSANE CLUTCH 🔥",
        "HEADSHOT MASTER 🎯",
        "UNSTOPPABLE RUN ⚡",
        "EPIC NINJA PLAY 👑",
        "GOD MODE ACTIVATED 💥",
        "IMPRACTICAL PLAY 😱",
        "1v4 CLUTCH MOMENT 🏆",
        "FULL SEND ENERGY 🚀",
        "PUNISHED THEM ALL ⚔️",
        "KING NINJA55 MOMENT 🎮"
    )

    private val subtitleTemplates = listOf(
        "GET RECKT!",
        "NO WAY BRO!",
        "CLEAN HEADSHOT!",
        "TRIPLE KILL!",
        "ABSOLUTE MADNESS!",
        "TOO EASY!",
        "VICTORY SECURED!"
    )

    /**
     * Detects boring ranges (black screens, static menus, long silence).
     */
    fun findBoringRanges(
        peaks: List<AudioPeak>,
        frameSamples: List<FrameSample>,
        videoDurationMs: Long
    ): List<AiTimeRange> {
        val boringRanges = mutableListOf<AiTimeRange>()

        // 1. Static frame / Menu / Black screen ranges from frame samples
        if (frameSamples.isNotEmpty()) {
            var rangeStart: Long? = null
            for (sample in frameSamples) {
                if (sample.isStaticOrMenu) {
                    if (rangeStart == null) rangeStart = sample.timestampMs
                } else {
                    if (rangeStart != null) {
                        val duration = sample.timestampMs - rangeStart
                        if (duration >= 2000L) {
                            boringRanges.add(AiTimeRange(rangeStart, sample.timestampMs, "STATIC_MENU_OR_BLACK"))
                        }
                        rangeStart = null
                    }
                }
            }
            if (rangeStart != null && (videoDurationMs - rangeStart) >= 2000L) {
                boringRanges.add(AiTimeRange(rangeStart, videoDurationMs, "STATIC_MENU_OR_BLACK"))
            }
        }

        // 2. Long silent audio gaps (>5s of near-zero audio < 0.03f)
        if (peaks.isNotEmpty()) {
            var silentStart: Long? = null
            for (peak in peaks) {
                if (peak.amplitude < 0.03f) {
                    if (silentStart == null) silentStart = peak.timestampMs
                } else {
                    if (silentStart != null) {
                        val duration = peak.timestampMs - silentStart
                        if (duration >= 5000L) {
                            boringRanges.add(AiTimeRange(silentStart, peak.timestampMs, "LONG_SILENCE"))
                        }
                        silentStart = null
                    }
                }
            }
        }

        return boringRanges
    }

    /**
     * Finds non-overlapping AI highlight short clips using multi-signal scoring.
     */
    fun findHighlightShorts(
        peaks: List<AudioPeak>,
        frameSamples: List<FrameSample> = emptyList(),
        videoDurationMs: Long,
        minDurationSec: Int = 15,
        maxDurationSec: Int = 35,
        targetClipCount: Int = 5,
        minThresholdScore: Float = 0.35f
    ): List<HighlightSegment> {
        if (videoDurationMs < minDurationSec * 1000L) {
            return listOf(
                HighlightSegment(
                    id = 1,
                    startTimeMs = 0L,
                    endTimeMs = videoDurationMs,
                    score = 1.0f,
                    confidence = 0.95f,
                    importance = 0.9f,
                    motionScore = 0.85f,
                    audioScore = 0.85f,
                    sceneScore = 0.9f,
                    eventType = "KILL",
                    hookText = hookTemplates.first(),
                    subtitleText = subtitleTemplates.first(),
                    recommendedZoom = true,
                    recommendedSlowMotion = false,
                    trackingCenterXRatio = 0.5f
                )
            )
        }

        val boringRanges = findBoringRanges(peaks, frameSamples, videoDurationMs)
        val targetDurationMs = ((minDurationSec + maxDurationSec) / 2) * 1000L
        val candidateWindows = mutableListOf<HighlightSegment>()

        val windowStepMs = 2000L
        var startMs = 0L

        while (startMs + minDurationSec * 1000L <= videoDurationMs) {
            val endMs = min(startMs + targetDurationMs, videoDurationMs)

            // Check if window is predominantly boring / static menu
            val isBoring = boringRanges.any { range ->
                val overlapStart = max(startMs, range.startMs)
                val overlapEnd = min(endMs, range.endMs)
                (overlapEnd - overlapStart) > (endMs - startMs) * 0.4f
            }

            if (!isBoring) {
                val windowPeaks = peaks.filter { it.timestampMs in startMs..endMs }
                val windowFrames = frameSamples.filter { it.timestampMs in startMs..endMs }

                // Audio score
                val audioScore = if (windowPeaks.isNotEmpty()) {
                    val avgAmp = windowPeaks.map { it.amplitude }.average().toFloat()
                    val burstCount = windowPeaks.count { it.isGunshotOrBurst }
                    val maxAmp = windowPeaks.maxOfOrNull { it.amplitude } ?: 0f
                    ((avgAmp * 0.4f) + (burstCount * 0.15f) + (maxAmp * 0.45f)).coerceIn(0f, 1f)
                } else 0.5f

                // Motion score
                val motionScore = if (windowFrames.isNotEmpty()) {
                    windowFrames.map { it.motionIntensity }.average().toFloat().coerceIn(0f, 1f)
                } else 0.6f

                // Scene score
                val sceneScore = if (windowFrames.isNotEmpty()) {
                    val staticCount = windowFrames.count { it.isStaticOrMenu }
                    (1f - (staticCount.toFloat() / windowFrames.size.coerceAtLeast(1))).coerceIn(0f, 1f)
                } else 0.8f

                // Overall composite score
                val compositeScore = ((audioScore * 0.35f) + (motionScore * 0.35f) + (sceneScore * 0.30f)).coerceIn(0f, 1f)

                if (compositeScore >= minThresholdScore) {
                    val burstCount = windowPeaks.count { it.isGunshotOrBurst }
                    val maxAmp = windowPeaks.maxOfOrNull { it.amplitude } ?: 0f

                    // Event classification
                    val eventType = when {
                        burstCount >= 3 && maxAmp > 0.85f -> "HEADSHOT"
                        burstCount in 1..2 && maxAmp > 0.7f -> "KILL"
                        compositeScore > 0.75f && motionScore > 0.7f -> "CLUTCH"
                        compositeScore > 0.7f && audioScore > 0.75f -> "VIRAL_MOMENT"
                        motionScore > 0.8f -> "HIGH_MOTION"
                        else -> "KILL"
                    }

                    // Auto Zoom rule: zoom on kills, headshots, viral moments
                    val recommendedZoom = eventType in listOf("KILL", "HEADSHOT", "VICTORY", "VIRAL_MOMENT")

                    // Auto Slow Motion rule: slow mo on headshots, kills, clutch, victory
                    val recommendedSlowMotion = eventType in listOf("HEADSHOT", "KILL", "CLUTCH", "VICTORY")

                    // Smart 9:16 player tracking focal X center
                    val avgCenterX = if (windowFrames.isNotEmpty()) {
                        windowFrames.map { it.focusCenterXRatio }.average().toFloat().coerceIn(0.2f, 0.8f)
                    } else 0.5f

                    val hookIndex = candidateWindows.size % hookTemplates.size
                    val subIndex = candidateWindows.size % subtitleTemplates.size

                    candidateWindows.add(
                        HighlightSegment(
                            id = candidateWindows.size + 1,
                            startTimeMs = startMs,
                            endTimeMs = endMs,
                            score = compositeScore,
                            confidence = (compositeScore * 0.95f).coerceIn(0.6f, 0.99f),
                            importance = (compositeScore * 0.9f + if (burstCount > 0) 0.1f else 0f).coerceIn(0.5f, 0.99f),
                            motionScore = motionScore,
                            audioScore = audioScore,
                            sceneScore = sceneScore,
                            eventType = eventType,
                            hookText = hookTemplates[hookIndex],
                            subtitleText = subtitleTemplates[subIndex],
                            suggestedEffect = if (recommendedZoom) "ZOOM_PULSE" else "NONE",
                            recommendedZoom = recommendedZoom,
                            recommendedSlowMotion = recommendedSlowMotion,
                            trackingCenterXRatio = avgCenterX
                        )
                    )
                }
            }

            startMs += windowStepMs
        }

        // Sort by highest composite score
        candidateWindows.sortByDescending { it.score }

        // Select non-overlapping clips
        val selectedClips = mutableListOf<HighlightSegment>()
        for (candidate in candidateWindows) {
            if (selectedClips.size >= targetClipCount) break

            val overlaps = selectedClips.any { existing ->
                candidate.startTimeMs < existing.endTimeMs + 1000L && candidate.endTimeMs > existing.startTimeMs - 1000L
            }

            if (!overlaps) {
                selectedClips.add(candidate.copy(id = selectedClips.size + 1))
            }
        }

        selectedClips.sortBy { it.startTimeMs }

        // Fallback if no high energy candidate found
        if (selectedClips.isEmpty()) {
            val chunkMs = targetDurationMs
            var currentMs = 0L
            var idCounter = 1
            while (currentMs + minDurationSec * 1000L <= videoDurationMs && selectedClips.size < targetClipCount) {
                val clipEnd = min(currentMs + chunkMs, videoDurationMs)
                selectedClips.add(
                    HighlightSegment(
                        id = idCounter,
                        startTimeMs = currentMs,
                        endTimeMs = clipEnd,
                        score = 0.5f,
                        confidence = 0.7f,
                        importance = 0.6f,
                        motionScore = 0.6f,
                        audioScore = 0.5f,
                        sceneScore = 0.7f,
                        eventType = "KILL",
                        hookText = hookTemplates[(idCounter - 1) % hookTemplates.size],
                        subtitleText = subtitleTemplates[(idCounter - 1) % subtitleTemplates.size],
                        recommendedZoom = true,
                        recommendedSlowMotion = false,
                        trackingCenterXRatio = 0.5f
                    )
                )
                currentMs += chunkMs + 3000L
                idCounter++
            }
        }

        return selectedClips
    }

    /**
     * Generates timeline markers for UI display.
     */
    fun generateTimelineMarkers(
        peaks: List<AudioPeak>,
        frameSamples: List<FrameSample>,
        videoDurationMs: Long
    ): List<TimelineMarker> {
        val markers = mutableListOf<TimelineMarker>()

        // Find high energy spikes
        val highPeaks = peaks.filter { it.amplitude > 0.65f || it.isGunshotOrBurst }
        highPeaks.forEach { peak ->
            val label = if (peak.isGunshotOrBurst && peak.amplitude > 0.85f) "Headshot 🎯"
                       else if (peak.isGunshotOrBurst) "Kill ⚔️"
                       else if (peak.amplitude > 0.9f) "Explosion 💥"
                       else "High Motion ⚡"

            val type = if (label.contains("Headshot")) "HEADSHOT"
                       else if (label.contains("Kill")) "KILL"
                       else if (label.contains("Explosion")) "EXPLOSION"
                       else "HIGH_MOTION"

            // Prevent duplicate markers within 3s
            if (markers.none { kotlin.math.abs(it.timestampMs - peak.timestampMs) < 3000L }) {
                markers.add(
                    TimelineMarker(
                        timestampMs = peak.timestampMs,
                        label = label,
                        eventType = type,
                        score = peak.amplitude
                    )
                )
            }
        }

        // Add Victory marker near end if high energy
        if (videoDurationMs > 10000L) {
            val endPeaks = peaks.filter { it.timestampMs > videoDurationMs - 8000L }
            val avgEnd = if (endPeaks.isNotEmpty()) endPeaks.map { it.amplitude }.average().toFloat() else 0.5f
            if (avgEnd > 0.4f) {
                markers.add(
                    TimelineMarker(
                        timestampMs = maxOf(0L, videoDurationMs - 5000L),
                        label = "Victory 🏆",
                        eventType = "VICTORY",
                        score = 0.9f
                    )
                )
            }
        }

        markers.sortBy { it.timestampMs }
        return markers
    }

    /**
     * Filters out silent/flat gaps & boring loading screens for Auto Long Video editing.
     */
    fun findActiveLongVideoRanges(
        peaks: List<AudioPeak>,
        frameSamples: List<FrameSample> = emptyList(),
        videoDurationMs: Long,
        silenceThreshold: Float = 0.12f
    ): List<Pair<Long, Long>> {
        val activeRanges = mutableListOf<Pair<Long, Long>>()
        if (peaks.isEmpty()) {
            return listOf(0L to videoDurationMs)
        }

        val boring = findBoringRanges(peaks, frameSamples, videoDurationMs)

        var inActiveRange = false
        var rangeStart = 0L
        var silentStartTime = 0L

        for (peak in peaks) {
            val isBoringAtTs = boring.any { peak.timestampMs in it.startMs..it.endMs }
            val isSilent = peak.amplitude < silenceThreshold || isBoringAtTs

            if (!inActiveRange) {
                if (!isSilent) {
                    inActiveRange = true
                    rangeStart = max(0L, peak.timestampMs - 1000L)
                }
            } else {
                if (isSilent) {
                    if (silentStartTime == 0L) {
                        silentStartTime = peak.timestampMs
                    } else if (peak.timestampMs - silentStartTime > 3000L) {
                        inActiveRange = false
                        activeRanges.add(rangeStart to silentStartTime)
                        silentStartTime = 0L
                    }
                } else {
                    silentStartTime = 0L
                }
            }
        }

        if (inActiveRange) {
            activeRanges.add(rangeStart to videoDurationMs)
        }

        if (activeRanges.isEmpty()) {
            return listOf(0L to videoDurationMs)
        }

        return activeRanges
    }
}
