package com.example.editor

import android.net.Uri

data class VideoMetadata(
    val uri: Uri,
    val fileName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val rotation: Int = 0,
    val frameRate: Float = 30f,
    val sizeBytes: Long = 0,
    val hasAudio: Boolean = true
)

data class AudioPeak(
    val timestampMs: Long,
    val amplitude: Float, // 0.0 to 1.0 energy
    val isGunshotOrBurst: Boolean = false
)

data class HighlightSegment(
    val id: Int,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val score: Float,
    val confidence: Float = 0.9f,
    val importance: Float = 0.85f,
    val motionScore: Float = 0.8f,
    val audioScore: Float = 0.8f,
    val sceneScore: Float = 0.85f,
    val eventType: String = "KILL",
    val hookText: String,
    val subtitleText: String = "",
    val suggestedEffect: String = "ZOOM_PULSE",
    val recommendedZoom: Boolean = true,
    val recommendedSlowMotion: Boolean = false,
    val trackingCenterXRatio: Float = 0.5f
) {
    val durationSec: Int get() = ((endTimeMs - startTimeMs) / 1000).toInt()
}
