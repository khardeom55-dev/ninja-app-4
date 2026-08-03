package com.example.editor

import com.example.data.CaptionPosition
import com.example.data.CaptionPresetStyle
import com.example.data.EditorSettings
import com.example.data.TextOverlayAnimation
import java.util.Locale

object CaptionEngine {

    /**
     * Parses SRT file content into a list of AiCaptionItem.
     */
    fun parseSrt(srtContent: String): List<AiCaptionItem> {
        val captions = mutableListOf<AiCaptionItem>()
        if (srtContent.isBlank()) return captions

        val blocks = srtContent.trim().replace("\r\n", "\n").split("\n\n")
        for (block in blocks) {
            val lines = block.lines().filter { it.isNotBlank() }
            if (lines.size >= 2) {
                val timeLineIndex = if (lines[0].trim().all { it.isDigit() }) 1 else 0
                if (timeLineIndex < lines.size) {
                    val timeLine = lines[timeLineIndex]
                    if (timeLine.contains("-->")) {
                        val times = timeLine.split("-->")
                        if (times.size == 2) {
                            val startMs = parseTimestampToMs(times[0].trim())
                            val endMs = parseTimestampToMs(times[1].trim())
                            val text = lines.drop(timeLineIndex + 1).joinToString(" ")
                            if (text.isNotBlank()) {
                                captions.add(
                                    AiCaptionItem(
                                        startMs = startMs,
                                        endMs = endMs,
                                        text = text.trim(),
                                        confidence = 0.98f,
                                        words = generateWordsFromText(text.trim(), startMs, endMs)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
        return captions
    }

    /**
     * Parses VTT file content into a list of AiCaptionItem.
     */
    fun parseVtt(vttContent: String): List<AiCaptionItem> {
        val captions = mutableListOf<AiCaptionItem>()
        if (vttContent.isBlank()) return captions

        val cleanContent = vttContent.replace("WEBVTT", "").trim().replace("\r\n", "\n")
        val blocks = cleanContent.split("\n\n")
        for (block in blocks) {
            val lines = block.lines().filter { it.isNotBlank() }
            for (i in lines.indices) {
                val line = lines[i]
                if (line.contains("-->")) {
                    val times = line.split("-->")
                    if (times.size == 2) {
                        val startMs = parseTimestampToMs(times[0].trim().split(" ")[0])
                        val endMs = parseTimestampToMs(times[1].trim().split(" ")[0])
                        val text = lines.drop(i + 1).joinToString(" ")
                        if (text.isNotBlank()) {
                            captions.add(
                                AiCaptionItem(
                                    startMs = startMs,
                                    endMs = endMs,
                                    text = text.trim(),
                                    confidence = 0.98f,
                                    words = generateWordsFromText(text.trim(), startMs, endMs)
                                )
                            )
                        }
                    }
                    break
                }
            }
        }
        return captions
    }

    /**
     * Exports captions to SRT string format.
     */
    fun exportToSrt(captions: List<AiCaptionItem>): String {
        val sb = StringBuilder()
        captions.forEachIndexed { index, item ->
            sb.append("${index + 1}\n")
            sb.append("${formatSrtTime(item.startMs)} --> ${formatSrtTime(item.endMs)}\n")
            sb.append("${item.text}\n\n")
        }
        return sb.toString()
    }

    /**
     * Exports captions to VTT string format.
     */
    fun exportToVtt(captions: List<AiCaptionItem>): String {
        val sb = StringBuilder("WEBVTT\n\n")
        captions.forEachIndexed { index, item ->
            sb.append("${index + 1}\n")
            sb.append("${formatVttTime(item.startMs)} --> ${formatVttTime(item.endMs)}\n")
            sb.append("${item.text}\n\n")
        }
        return sb.toString()
    }

    /**
     * Generates word-level timestamps from a sentence string.
     */
    fun generateWordsFromText(text: String, startMs: Long, endMs: Long): List<WordTimestamp> {
        val wordsList = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (wordsList.isEmpty()) return emptyList()

        val totalDuration = (endMs - startMs).coerceAtLeast(100L)
        val perWordDuration = totalDuration / wordsList.size

        return wordsList.mapIndexed { idx, word ->
            val wordStart = startMs + (idx * perWordDuration)
            val wordEnd = if (idx == wordsList.size - 1) endMs else wordStart + perWordDuration
            WordTimestamp(
                word = word,
                startMs = wordStart,
                endMs = wordEnd,
                confidence = 0.95f
            )
        }
    }

    /**
     * Converts hh:mm:ss,ms or mm:ss.ms string to milliseconds.
     */
    private fun parseTimestampToMs(timeStr: String): Long {
        return try {
            val clean = timeStr.replace(',', '.')
            val parts = clean.split(":")
            var hours = 0L
            var minutes = 0L
            var secondsWithMs = ""

            if (parts.size == 3) {
                hours = parts[0].toLong()
                minutes = parts[1].toLong()
                secondsWithMs = parts[2]
            } else if (parts.size == 2) {
                minutes = parts[0].toLong()
                secondsWithMs = parts[1]
            } else {
                return 0L
            }

            val secParts = secondsWithMs.split(".")
            val seconds = secParts[0].toLong()
            val millis = if (secParts.size > 1) {
                val rawMs = secParts[1].padEnd(3, '0').take(3)
                rawMs.toLong()
            } else 0L

            (hours * 3600_000L) + (minutes * 60_000L) + (seconds * 1000L) + millis
        } catch (e: Exception) {
            0L
        }
    }

    private fun formatSrtTime(ms: Long): String {
        val hours = ms / 3600_000L
        val minutes = (ms % 3600_000L) / 60_000L
        val seconds = (ms % 60_000L) / 1000L
        val millis = ms % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    private fun formatVttTime(ms: Long): String {
        val hours = ms / 3600_000L
        val minutes = (ms % 3600_000L) / 60_000L
        val seconds = (ms % 60_000L) / 1000L
        val millis = ms % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
    }

    /**
     * Applies preset style settings to EditorSettings.
     */
    fun applyPresetStyle(style: CaptionPresetStyle, currentSettings: EditorSettings): EditorSettings {
        return when (style) {
            CaptionPresetStyle.GAMING -> currentSettings.copy(
                captionPresetStyle = style,
                captionFont = "Roboto Bold",
                captionSizeSp = 26,
                captionColorHex = "#FFFF00", // Yellow
                captionStrokeColorHex = "#000000",
                captionStrokeWidthDp = 4,
                captionShadowColorHex = "#CC000000",
                captionBackgroundColorHex = "#00000000",
                captionBackgroundOpacity = 0.0f,
                captionAnimation = TextOverlayAnimation.SCALE,
                captionPosition = CaptionPosition.BOTTOM
            )
            CaptionPresetStyle.ESPORTS -> currentSettings.copy(
                captionPresetStyle = style,
                captionFont = "Impact",
                captionSizeSp = 28,
                captionColorHex = "#00E5FF", // Cyan Neon
                captionStrokeColorHex = "#000000",
                captionStrokeWidthDp = 5,
                captionShadowColorHex = "#FF00E5FF",
                captionBackgroundColorHex = "#101010",
                captionBackgroundOpacity = 0.8f,
                captionAnimation = TextOverlayAnimation.SLIDE,
                captionPosition = CaptionPosition.BOTTOM
            )
            CaptionPresetStyle.MINIMAL -> currentSettings.copy(
                captionPresetStyle = style,
                captionFont = "Roboto Regular",
                captionSizeSp = 20,
                captionColorHex = "#FFFFFF",
                captionStrokeColorHex = "#000000",
                captionStrokeWidthDp = 1,
                captionShadowColorHex = "#40000000",
                captionBackgroundColorHex = "#000000",
                captionBackgroundOpacity = 0.5f,
                captionAnimation = TextOverlayAnimation.FADE,
                captionPosition = CaptionPosition.BOTTOM
            )
            CaptionPresetStyle.BOLD -> currentSettings.copy(
                captionPresetStyle = style,
                captionFont = "Bebas",
                captionSizeSp = 30,
                captionColorHex = "#FF0055", // Neon Magenta
                captionStrokeColorHex = "#FFFFFF",
                captionStrokeWidthDp = 3,
                captionShadowColorHex = "#CC000000",
                captionBackgroundColorHex = "#00000000",
                captionBackgroundOpacity = 0.0f,
                captionAnimation = TextOverlayAnimation.SCALE,
                captionPosition = CaptionPosition.CENTER
            )
            CaptionPresetStyle.SHORTS -> currentSettings.copy(
                captionPresetStyle = style,
                captionFont = "Montserrat ExtraBold",
                captionSizeSp = 28,
                captionColorHex = "#00FF66", // Neon Lime
                captionStrokeColorHex = "#000000",
                captionStrokeWidthDp = 4,
                captionShadowColorHex = "#80000000",
                captionBackgroundColorHex = "#000000",
                captionBackgroundOpacity = 0.6f,
                captionAnimation = TextOverlayAnimation.TYPEWRITER,
                captionPosition = CaptionPosition.BOTTOM
            )
        }
    }
}
