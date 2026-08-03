package com.example.editor

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.BuildConfig
import com.example.data.GameType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class AiBackendService(private val context: Context) {

    fun isInternetAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (e: Exception) {
            false
        }
    }

    suspend fun analyzeVideoOnline(
        metadata: VideoMetadata,
        peaks: List<AudioPeak>,
        gameTypeHint: GameType
    ): AiVideoAnalysisResult = withContext(Dispatchers.IO) {
        if (!isInternetAvailable()) {
            Log.w("AiBackendService", "No internet connection available. Falling back to offline heuristic analysis.")
            return@withContext fallbackOfflineAnalysis(metadata, peaks, gameTypeHint, "Internet unavailable. Offline editing activated.")
        }

        val apiKey = try {
            val field = BuildConfig::class.java.getField("GEMINI_API_KEY")
            field.get(null) as? String ?: ""
        } catch (e: Throwable) {
            System.getenv("GEMINI_API_KEY") ?: ""
        }
        if (apiKey.isEmpty() || apiKey == "YOUR_GEMINI_API_KEY") {
            Log.w("AiBackendService", "Gemini API key missing. Falling back to offline heuristic analysis.")
            return@withContext fallbackOfflineAnalysis(metadata, peaks, gameTypeHint, "API Key missing. Offline editing active.")
        }

        try {
            val highEnergyPeaks = peaks.filter { it.amplitude > 0.5f || it.isGunshotOrBurst }.take(10)
            val peakTimestamps = highEnergyPeaks.joinToString(", ") { "${it.timestampMs / 1000}s (amp=${String.format("%.2f", it.amplitude)})" }

            val prompt = """
                Analyze this gaming video metadata and high audio energy timestamps:
                - Duration: ${metadata.durationMs / 1000} seconds
                - Resolution: ${metadata.width}x${metadata.height}
                - Selected Game Hint: ${gameTypeHint.name}
                - Key Audio Spikes: [$peakTimestamps]

                Return JSON matching this schema:
                {
                  "gameType": "${gameTypeHint.name}",
                  "highlights": [
                    {
                      "startMs": 10000,
                      "endMs": 30000,
                      "eventType": "KILL",
                      "confidence": 0.95,
                      "importance": 0.9,
                      "recommendedZoom": true,
                      "recommendedSlowMotion": true,
                      "recommendedTransition": "CROSS_FADE",
                      "recommendedText": "HEADSHOT 🔥",
                      "recommendedMemeCategory": "FUNNY",
                      "recommendedSoundCategory": "HEADSHOT"
                    }
                  ],
                  "boringRanges": [
                    {"startMs": 0, "endMs": 8000}
                  ],
                  "captions": [
                    {"startMs": 12000, "endMs": 16000, "text": "WATCH THIS INSANE PLAY!"}
                  ],
                  "suggestedTitles": [
                    "UNSTOPPABLE ${gameTypeHint.name.replace("_", " ")} CLUTCH!",
                    "GOD MODE ACTIVATED! 👑",
                    "TRIPLE KILL MOMENT 🔥",
                    "INSANE HEADSHOT MASTERCLASS",
                    "BOOYAH VICTORY RUN"
                  ],
                  "suggestedHashtags": ["#${gameTypeHint.name.replace("_", "")}", "#GamingShorts", "#Clutch", "#FreeFire", "#PUBG", "#GamingHighlights"],
                  "thumbnailTimestampMs": 15000
                }
            """.trimIndent()

            val jsonResponseStr = callGeminiApi(apiKey, prompt)
            if (jsonResponseStr != null) {
                parseAiAnalysisResult(jsonResponseStr, gameTypeHint, metadata)
            } else {
                fallbackOfflineAnalysis(metadata, peaks, gameTypeHint, "AI response empty")
            }
        } catch (e: Exception) {
            Log.e("AiBackendService", "Online AI analysis failed", e)
            fallbackOfflineAnalysis(metadata, peaks, gameTypeHint, e.message ?: "Online AI request failed")
        }
    }

    private fun callGeminiApi(apiKey: String, promptText: String): String? {
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=$apiKey")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.doOutput = true

            val requestBody = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", promptText))
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                })
            }

            OutputStreamWriter(conn.outputStream).use { it.write(requestBody.toString()) }

            val responseCode = conn.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
                    val sb = StringBuilder()
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        sb.append(line)
                    }
                    val respObj = JSONObject(sb.toString())
                    val candidates = respObj.optJSONArray("candidates")
                    if (candidates != null && candidates.length() > 0) {
                        val firstCand = candidates.getJSONObject(0)
                        val content = firstCand.optJSONObject("content")
                        val parts = content?.optJSONArray("parts")
                        if (parts != null && parts.length() > 0) {
                            return parts.getJSONObject(0).optString("text")
                        }
                    }
                }
            } else {
                Log.e("AiBackendService", "Gemini HTTP error $responseCode")
            }
            null
        } catch (e: Exception) {
            Log.e("AiBackendService", "Gemini API call failed", e)
            null
        }
    }

    private fun parseAiAnalysisResult(jsonStr: String, fallbackGame: GameType, metadata: VideoMetadata): AiVideoAnalysisResult {
        return try {
            val root = JSONObject(jsonStr)
            val gameTypeStr = root.optString("gameType", fallbackGame.name)
            val gameType = try { GameType.valueOf(gameTypeStr) } catch (_: Exception) { fallbackGame }

            val highlightsList = mutableListOf<AiHighlightEvent>()
            val hlArray = root.optJSONArray("highlights")
            if (hlArray != null) {
                for (i in 0 until hlArray.length()) {
                    val item = hlArray.getJSONObject(i)
                    highlightsList.add(
                        AiHighlightEvent(
                            startMs = item.optLong("startMs", 0L),
                            endMs = item.optLong("endMs", 20000L),
                            eventType = item.optString("eventType", "KILL"),
                            confidence = item.optDouble("confidence", 0.9).toFloat(),
                            importance = item.optDouble("importance", 0.8).toFloat(),
                            recommendedZoom = item.optBoolean("recommendedZoom", true),
                            recommendedSlowMotion = item.optBoolean("recommendedSlowMotion", false),
                            recommendedTransition = item.optString("recommendedTransition", "CROSS_FADE"),
                            recommendedText = item.optString("recommendedText", "CLUTCH MOMENT 🔥"),
                            recommendedMemeCategory = item.optString("recommendedMemeCategory", "FUNNY"),
                            recommendedSoundCategory = item.optString("recommendedSoundCategory", "HEADSHOT")
                        )
                    )
                }
            }

            val boringList = mutableListOf<AiTimeRange>()
            val boringArr = root.optJSONArray("boringRanges")
            if (boringArr != null) {
                for (i in 0 until boringArr.length()) {
                    val item = boringArr.getJSONObject(i)
                    boringList.add(AiTimeRange(item.optLong("startMs", 0L), item.optLong("endMs", 5000L)))
                }
            }

            val captionsList = mutableListOf<AiCaptionItem>()
            val capArr = root.optJSONArray("captions")
            if (capArr != null) {
                for (i in 0 until capArr.length()) {
                    val item = capArr.getJSONObject(i)
                    val sMs = item.optLong("startMs", 0L)
                    val eMs = item.optLong("endMs", 4000L)
                    val txt = item.optString("text", "")
                    val conf = item.optDouble("confidence", 0.95).toFloat()
                    captionsList.add(
                        AiCaptionItem(
                            startMs = sMs,
                            endMs = eMs,
                            text = txt,
                            confidence = conf,
                            words = CaptionEngine.generateWordsFromText(txt, sMs, eMs)
                        )
                    )
                }
            }

            val titlesList = mutableListOf<String>()
            val titleArr = root.optJSONArray("suggestedTitles")
            if (titleArr != null) {
                for (i in 0 until titleArr.length()) {
                    titlesList.add(titleArr.getString(i))
                }
            }
            if (titlesList.isEmpty()) {
                titlesList.addAll(AiContentGenerator.generateTitles(gameType, highlightsList))
            }

            val hashtagsList = mutableListOf<String>()
            val tagArr = root.optJSONArray("suggestedHashtags")
            if (tagArr != null) {
                for (i in 0 until tagArr.length()) {
                    hashtagsList.add(tagArr.getString(i))
                }
            }
            if (hashtagsList.isEmpty()) {
                hashtagsList.addAll(AiContentGenerator.generateHashtags(gameType))
            }

            val thumbTs = root.optLong("thumbnailTimestampMs", metadata.durationMs / 3)

            AiVideoAnalysisResult(
                gameType = gameType,
                highlights = if (highlightsList.isNotEmpty()) highlightsList else listOf(
                    AiHighlightEvent(
                        startMs = 0L,
                        endMs = minOf(metadata.durationMs, 25000L),
                        eventType = "CLUTCH",
                        confidence = 0.9f,
                        importance = 0.8f,
                        motionScore = 0.8f,
                        audioScore = 0.8f,
                        sceneScore = 0.8f,
                        recommendedZoom = true,
                        recommendedSlowMotion = false,
                        recommendedTransition = "CROSS_FADE",
                        recommendedText = "INSANE PLAY 🔥"
                    )
                ),
                boringRanges = boringList,
                captions = captionsList,
                suggestedTitles = if (titlesList.isNotEmpty()) titlesList else listOf("EPIC GAMING HIGHLIGHT", "INSANE CLUTCH RUN 🔥"),
                suggestedHashtags = if (hashtagsList.isNotEmpty()) hashtagsList else listOf("#GamingShorts", "#Clutch", "#FreeFire"),
                thumbnailTimestampMs = thumbTs,
                isOnlineAiResult = true
            )
        } catch (e: Exception) {
            Log.e("AiBackendService", "Failed to parse AI response, falling back to heuristics", e)
            fallbackOfflineAnalysis(metadata, emptyList(), fallbackGame, "JSON parse error")
        }
    }

    fun fallbackOfflineAnalysis(
        metadata: VideoMetadata,
        peaks: List<AudioPeak>,
        gameTypeHint: GameType,
        reason: String,
        frameSamples: List<FrameSample> = emptyList()
    ): AiVideoAnalysisResult {
        Log.i("AiBackendService", "Running offline heuristic analysis. Reason: $reason")

        val detector = HighlightDetector()
        val boring = detector.findBoringRanges(peaks, frameSamples, metadata.durationMs)
        val segments = detector.findHighlightShorts(
            peaks = peaks,
            frameSamples = frameSamples,
            videoDurationMs = metadata.durationMs,
            minDurationSec = 15,
            maxDurationSec = 35,
            targetClipCount = 5
        )

        val markers = detector.generateTimelineMarkers(peaks, frameSamples, metadata.durationMs)

        val highlights = segments.map { seg ->
            AiHighlightEvent(
                startMs = seg.startTimeMs,
                endMs = seg.endTimeMs,
                eventType = seg.eventType,
                confidence = seg.confidence,
                importance = seg.importance,
                motionScore = seg.motionScore,
                audioScore = seg.audioScore,
                sceneScore = seg.sceneScore,
                recommendedZoom = seg.recommendedZoom,
                recommendedSlowMotion = seg.recommendedSlowMotion,
                recommendedTransition = "SLIDE",
                recommendedText = seg.hookText,
                recommendedMemeCategory = "FUNNY",
                recommendedSoundCategory = "HEADSHOT",
                trackingCenterXRatio = seg.trackingCenterXRatio
            )
        }

        val captions = highlights.map { h ->
            val startMs = h.startMs + 500L
            val endMs = minOf(h.endMs, h.startMs + 3500L)
            val txt = h.recommendedText.ifBlank { "${h.eventType} MOMENT 🔥" }
            AiCaptionItem(
                startMs = startMs,
                endMs = endMs,
                text = txt,
                confidence = h.confidence,
                words = CaptionEngine.generateWordsFromText(txt, startMs, endMs)
            )
        }

        val titles = AiContentGenerator.generateTitles(gameTypeHint, highlights)
        val hashtags = AiContentGenerator.generateHashtags(gameTypeHint)

        return AiVideoAnalysisResult(
            gameType = gameTypeHint,
            highlights = highlights,
            boringRanges = boring,
            timelineMarkers = markers,
            captions = captions,
            suggestedTitles = titles,
            suggestedHashtags = hashtags,
            thumbnailTimestampMs = highlights.firstOrNull()?.startMs ?: (metadata.durationMs / 2),
            isOnlineAiResult = false
        )
    }
}
