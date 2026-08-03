package com.example.editor

import com.example.data.GameType

data class FrameSample(
    val timestampMs: Long,
    val motionIntensity: Float,
    val isStaticOrMenu: Boolean,
    val focusCenterXRatio: Float = 0.5f
)

data class AiHighlightEvent(
    val startMs: Long,
    val endMs: Long,
    val eventType: String, // KILL, HEADSHOT, CLUTCH, VICTORY, VIRAL_MOMENT, EXPLOSION, FUNNY, HIGH_MOTION
    val confidence: Float,
    val importance: Float,
    val motionScore: Float = 0.8f,
    val audioScore: Float = 0.8f,
    val sceneScore: Float = 0.8f,
    val recommendedZoom: Boolean = false,
    val recommendedSlowMotion: Boolean = false,
    val recommendedTransition: String = "CROSS_FADE",
    val recommendedText: String = "",
    val recommendedMemeCategory: String = "FUNNY",
    val recommendedSoundCategory: String = "HEADSHOT",
    val trackingCenterXRatio: Float = 0.5f
)

data class WordTimestamp(
    val word: String,
    val startMs: Long,
    val endMs: Long,
    val confidence: Float = 0.95f
)

data class AiCaptionItem(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val confidence: Float = 0.95f,
    val words: List<WordTimestamp> = emptyList()
)

data class AiTimeRange(
    val startMs: Long,
    val endMs: Long,
    val reason: String = "BORING"
)

data class TimelineMarker(
    val timestampMs: Long,
    val label: String, // Kill, Headshot, Victory, Funny, High Motion, Explosion
    val eventType: String,
    val score: Float
)

data class AiVideoAnalysisResult(
    val gameType: GameType = GameType.GENERIC,
    val highlights: List<AiHighlightEvent> = emptyList(),
    val boringRanges: List<AiTimeRange> = emptyList(),
    val timelineMarkers: List<TimelineMarker> = emptyList(),
    val captions: List<AiCaptionItem> = emptyList(),
    val suggestedTitles: List<String> = emptyList(),
    val suggestedHashtags: List<String> = emptyList(),
    val thumbnailTimestampMs: Long = 0L,
    val isOnlineAiResult: Boolean = true
)

