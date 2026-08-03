package com.example.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.data.GameType
import java.io.File
import java.io.FileOutputStream

data class AutoTextOverlayItem(
    val timestampMs: Long,
    val durationMs: Long = 2000L,
    val text: String,
    val animation: String = "SCALE", // FADE, SCALE, SLIDE
    val confidence: Float = 0.90f
)

object AiContentGenerator {

    /**
     * Generates 5 catchy YouTube titles tailored to game type and event highlights.
     */
    fun generateTitles(gameType: GameType, highlights: List<AiHighlightEvent>): List<String> {
        val topEvent = highlights.maxByOrNull { it.importance }?.eventType ?: "KILL"
        
        return when (gameType) {
            GameType.FREE_FIRE -> listOf(
                "INSANE FREE FIRE $topEvent MONTAGE 🔥",
                "1v4 IMPOSSIBLE BOOYAH CLUTCH 🏆",
                "FREE FIRE GOD MODE ACTIVATED ⚡",
                "UNSTOPPABLE HEADSHOT KING 🎯",
                "NEW FREE FIRE VIRAL SHORT 🎮"
            )
            GameType.BGMI -> listOf(
                "UNSTOPPABLE BGMI $topEvent MOMENT 🎯",
                "BGMI 1v4 SQUAD WIPE CLUTCH 🔥",
                "BEST BGMI HEADSHOT REFLEXES ⚡",
                "BGMI MONTAGE THAT WILL BLOW YOUR MIND 💥",
                "BGMI VIRAL HIGHLIGHTS 🏆"
            )
            GameType.PUBG -> listOf(
                "PUBG CHICKEN DINNER $topEvent HIGHLIGHTS 🏆",
                "PUBG MOBILE INSANE 1v4 CLUTCH 💥",
                "EPIC PUBG HEADSHOT MONTAGE 🎯",
                "PUBG GOD TIER REFLEXES 🔥",
                "PUBG MOBILE VIRAL SHORTS ⚡"
            )
            GameType.COD_MOBILE -> listOf(
                "COD MOBILE INSANE $topEvent MONTAGE 💥",
                "SNIPER GOD MODE COD MOBILE 🎯",
                "COD MOBILE 1v5 CLUTCH MOMENT 🔥",
                "COD MOBILE UNSTOPPABLE RUN ⚡",
                "BEST COD MOBILE HIGHLIGHTS 🏆"
            )
            GameType.VALORANT -> listOf(
                "INSANE VALORANT $topEvent ACE MONTAGE 🔥",
                "1v5 IMPOSSIBLE CLUTCH VALORANT 🏆",
                "VALORANT GOD TIER HEADSHOT REFLEXES 🎯",
                "UNSTOPPABLE VALORANT HIGHLIGHTS ⚡",
                "VALORANT VIRAL SHORTS 🎮"
            )
            GameType.CS2 -> listOf(
                "CS2 INSANE $topEvent ACE MONTAGE 💥",
                "CS2 1v4 IMPOSSIBLE CLUTCH 🏆",
                "BEST CS2 HEADSHOT REFLEXES 🎯",
                "CS2 GOD TIER HIGHLIGHTS ⚡",
                "CS2 VIRAL SHORTS 🎮"
            )
            GameType.MINECRAFT -> listOf(
                "MINECRAFT IMPOSSIBLE CLUTCH MOMENT 💥",
                "INSANE MINECRAFT $topEvent PLAY 👑",
                "MINECRAFT SPEEDRUN HIGHLIGHTS ⚡",
                "1000 IQ MINECRAFT BRAIN PLAY 🧠",
                "MINECRAFT VIRAL MOMENTS 🎮"
            )
            GameType.GTA -> listOf(
                "GTA 5 CRAZIEST $topEvent MOMENTS 💥",
                "GTA V IMPOSSIBLE ESCAPE 🔥",
                "GTA 5 HIGH SPEED HEIST PLAY 🏎️",
                "GTA V FUNNY VIRAL MOMENTS 😂",
                "GTA 5 EPIC HIGHLIGHTS 🏆"
            )
            GameType.CRICKET -> listOf(
                "INSANE SIXER & $topEvent HIGHLIGHTS 🏏",
                "IMPOSSIBLE LAST BALL CLUTCH WIN 🏆",
                "CRICKET GOD MODE SHOTS 💥",
                "UNSTOPPABLE MATCH WINNING MOMENT ⚡",
                "CRICKET VIRAL HIGHLIGHTS 💥"
            )
            else -> listOf(
                "INSANE GAMING $topEvent CLUTCH 🔥",
                "UNSTOPPABLE GOD TIER REFLEXES ⚡",
                "1v4 EPIC GAMEPLAY MONTAGE 🏆",
                "VIRAL GAMING MOMENT OF THE DAY 💥",
                "BEST GAMEPLAY HIGHLIGHTS 🎮"
            )
        }
    }

    /**
     * Generates SEO optimized description.
     */
    fun generateDescription(
        gameType: GameType,
        channelName: String,
        highlights: List<AiHighlightEvent>
    ): String {
        val gameTitle = gameType.name.replace("_", " ")
        val sb = StringBuilder()
        sb.append("🔥 $gameTitle Gameplay Highlights by $channelName 🔥\n\n")
        sb.append("Watch the most insane clutches, headshots, and viral gameplay moments in this epic montage!\n\n")
        
        if (highlights.isNotEmpty()) {
            sb.append("⏰ TIMESTAMPS & HIGHLIGHTS:\n")
            highlights.take(5).forEachIndexed { index, h ->
                val sec = (h.startMs / 1000) % 60
                val min = (h.startMs / 1000) / 60
                val timeStr = String.format("%02d:%02d", min, sec)
                sb.append("$timeStr - ${h.recommendedText.ifBlank { h.eventType }} (Score: ${(h.confidence * 100).toInt()}%)\n")
            }
            sb.append("\n")
        }

        sb.append("🎮 Game: $gameTitle\n")
        sb.append("🔔 Like & Subscribe to $channelName for more insane gaming shorts & edits!\n\n")
        sb.append("Disclaimer: All gameplay footage is captured & edited with AI assistance for entertainment purposes.")
        return sb.toString()
    }

    /**
     * Generates game-specific relevant hashtags.
     */
    fun generateHashtags(gameType: GameType): List<String> {
        return when (gameType) {
            GameType.FREE_FIRE -> listOf("#FreeFire", "#FreeFireHighlights", "#FFClutch", "#Booyah", "#FreeFireShorts", "#FFMontage")
            GameType.BGMI -> listOf("#BGMI", "#BGMIMoments", "#BGMIMontage", "#BGMIClutch", "#BGMIShorts", "#BGMIHeadshot")
            GameType.PUBG -> listOf("#PUBG", "#PUBGMobile", "#PUBGClutch", "#ChickenDinner", "#PUBGShorts", "#PUBGMontage")
            GameType.COD_MOBILE -> listOf("#CODMobile", "#COD", "#CODMontage", "#CODHighlights", "#CODShorts", "#CODSniper")
            GameType.VALORANT -> listOf("#Valorant", "#ValorantClutch", "#ValorantMontage", "#ValorantAce", "#ValorantShorts")
            GameType.CS2 -> listOf("#CS2", "#CounterStrike2", "#CS2Ace", "#CS2Clutch", "#CS2Shorts")
            GameType.MINECRAFT -> listOf("#Minecraft", "#MinecraftClutch", "#MinecraftBuilds", "#MinecraftShorts", "#MinecraftMemes")
            GameType.GTA -> listOf("#GTA5", "#GTAMoments", "#GTAV", "#GTAClutch", "#GTAShorts", "#GTAMemes")
            GameType.CRICKET -> listOf("#Cricket", "#CricketHighlights", "#CricketShorts", "#Sixer", "#CricketClutch")
            else -> listOf("#Gaming", "#GamingShorts", "#Gamer", "#ViralGaming", "#Clutch", "#GamingMontage")
        }
    }

    /**
     * Generates high confidence auto text overlays for events.
     */
    fun generateAutoTextOverlays(highlights: List<AiHighlightEvent>): List<AutoTextOverlayItem> {
        val overlays = mutableListOf<AutoTextOverlayItem>()
        for (event in highlights) {
            // Trigger overlays only when confidence is high (>= 0.75)
            if (event.confidence >= 0.75f) {
                val overlayText = when (event.eventType) {
                    "HEADSHOT" -> "HEADSHOT 🎯"
                    "KILL" -> "DOUBLE KILL ⚔️"
                    "CLUTCH" -> "CLUTCH ⚡"
                    "VICTORY" -> "BOOYAH 🏆"
                    "EXPLOSION" -> "GAME OVER 💀"
                    "VIRAL_MOMENT" -> "EPIC 🔥"
                    "FUNNY" -> "NO WAY 😂"
                    else -> if (event.recommendedText.isNotBlank()) event.recommendedText else "BOOYAH 🏆"
                }

                val anim = when (event.eventType) {
                    "HEADSHOT", "EXPLOSION" -> "SCALE"
                    "VICTORY", "CLUTCH" -> "SLIDE"
                    else -> "FADE"
                }

                overlays.add(
                    AutoTextOverlayItem(
                        timestampMs = event.startMs,
                        durationMs = 2500L,
                        text = overlayText,
                        animation = anim,
                        confidence = event.confidence
                    )
                )
            }
        }
        return overlays
    }

    /**
     * Generates thumbnail images (Best Frame, Gaming Thumbnail, Short Thumbnail) from video URI.
     */
    fun generateThumbnailFile(
        context: Context,
        uri: Uri,
        timestampMs: Long,
        gameType: GameType,
        mode: String = "GAMING" // BEST_FRAME, GAMING, SHORT
    ): File? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val bitmap = retriever.getFrameAtTime(
                timestampMs * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            ) ?: retriever.getFrameAtTime(1000000L) ?: return null

            val width = if (mode == "SHORT") 720 else 1280
            val height = if (mode == "SHORT") 1280 else 720

            val scaledBitmap = Bitmap.createScaledBitmap(bitmap, width, height, true)
            val canvas = Canvas(scaledBitmap)

            // Draw Gaming Banner / Badge on thumbnail
            if (mode == "GAMING" || mode == "SHORT") {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#E50914") // Ninja Red
                    style = Paint.Style.FILL
                }
                canvas.drawRect(20f, 20f, (width * 0.45f), 80f, paint)

                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 32f
                    typeface = Typeface.DEFAULT_BOLD
                }
                canvas.drawText("${gameType.name.replace("_", " ")} HIGHLIGHT", 35f, 62f, textPaint)
            }

            val file = File(context.cacheDir, "thumbnail_${mode.lowercase()}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }

            if (scaledBitmap != bitmap) scaledBitmap.recycle()
            bitmap.recycle()

            file
        } catch (e: Exception) {
            android.util.Log.e("AiContentGenerator", "Thumbnail generation failed", e)
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }
}
