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
class AiContentEngineTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun testAutoCaptions_SrtParsingAndExport() {
        val srtSample = """
            1
            00:00:01,000 --> 00:00:04,500
            INSANE HEADSHOT CLUTCH!

            2
            00:00:05,200 --> 00:00:08,000
            BOOYAH VICTORY!
        """.trimIndent()

        val parsed = CaptionEngine.parseSrt(srtSample)
        assertEquals(2, parsed.size)
        assertEquals("INSANE HEADSHOT CLUTCH!", parsed[0].text)
        assertEquals(1000L, parsed[0].startMs)
        assertEquals(4500L, parsed[0].endMs)

        // Verify Word Timestamps
        assertTrue("Word timestamps should be generated", parsed[0].words.isNotEmpty())
        assertEquals("INSANE", parsed[0].words[0].word)

        // Verify Export back to SRT
        val exportedSrt = CaptionEngine.exportToSrt(parsed)
        assertTrue(exportedSrt.contains("00:00:01,000 --> 00:00:04,500"))
        assertTrue(exportedSrt.contains("INSANE HEADSHOT CLUTCH!"))
    }

    @Test
    fun testAutoCaptions_VttParsingAndExport() {
        val vttSample = """
            WEBVTT

            1
            00:00:02.500 --> 00:00:06.000
            UNSTOPPABLE BGMI RUN!
        """.trimIndent()

        val parsed = CaptionEngine.parseVtt(vttSample)
        assertEquals(1, parsed.size)
        assertEquals("UNSTOPPABLE BGMI RUN!", parsed[0].text)
        assertEquals(2500L, parsed[0].startMs)

        val exportedVtt = CaptionEngine.exportToVtt(parsed)
        assertTrue(exportedVtt.contains("WEBVTT"))
        assertTrue(exportedVtt.contains("00:00:02.500 --> 00:00:06.000"))
    }

    @Test
    fun testAutoCaptions_PresetStyles() {
        val baseSettings = EditorSettings()
        
        val gamingStyle = CaptionEngine.applyPresetStyle(CaptionPresetStyle.GAMING, baseSettings)
        assertEquals(CaptionPresetStyle.GAMING, gamingStyle.captionPresetStyle)
        assertEquals("#FFFF00", gamingStyle.captionColorHex)

        val esportsStyle = CaptionEngine.applyPresetStyle(CaptionPresetStyle.ESPORTS, baseSettings)
        assertEquals(CaptionPresetStyle.ESPORTS, esportsStyle.captionPresetStyle)
        assertEquals("#00E5FF", esportsStyle.captionColorHex)

        val boldStyle = CaptionEngine.applyPresetStyle(CaptionPresetStyle.BOLD, baseSettings)
        assertEquals(CaptionPresetStyle.BOLD, boldStyle.captionPresetStyle)
        assertEquals(CaptionPosition.CENTER, boldStyle.captionPosition)
    }

    @Test
    fun testMemeEngine_CategoriesAndMediaFormats() {
        val memeAsset = MemeAsset(
            id = 1L,
            title = "Headshot Meme",
            filePath = "/storage/memes/headshot.gif",
            mediaType = MemeMediaType.IMAGE,
            category = MemeCategory.HEADSHOT,
            volume = 0.9f,
            isMuted = false
        )

        assertEquals("Headshot Meme", memeAsset.title)
        assertEquals(MemeCategory.HEADSHOT, memeAsset.category)
        assertEquals(0.9f, memeAsset.volume, 0.01f)
        assertFalse(memeAsset.isMuted)

        // Verify category coverage
        val allCategories = MemeCategory.entries.map { it.name }
        assertTrue(allCategories.containsAll(listOf("FUNNY", "HEADSHOT", "KILL", "VICTORY", "FAIL", "RAGE", "REACTION", "EXPLOSION", "SHOCK")))
    }

    @Test
    fun testSoundEffectEngine_VolumeAndMute() {
        val sfxAsset = MemeAsset(
            id = 2L,
            title = "Bass Hit Sound",
            filePath = "/storage/sounds/bass_hit.mp3",
            mediaType = MemeMediaType.AUDIO,
            category = MemeCategory.BASS_HIT,
            volume = 0.5f,
            isMuted = true
        )

        assertEquals(MemeMediaType.AUDIO, sfxAsset.mediaType)
        assertEquals(MemeCategory.BASS_HIT, sfxAsset.category)
        assertTrue(sfxAsset.isMuted)

        val updatedSfx = sfxAsset.copy(isMuted = false, volume = 1.0f)
        assertFalse(updatedSfx.isMuted)
        assertEquals(1.0f, updatedSfx.volume, 0.01f)
    }

    @Test
    fun testAutoTextOverlay_HighConfidenceTriggering() {
        val highlights = listOf(
            AiHighlightEvent(
                startMs = 5000L,
                endMs = 8000L,
                eventType = "HEADSHOT",
                confidence = 0.92f,
                importance = 0.9f,
                recommendedText = "HEADSHOT 🎯"
            ),
            AiHighlightEvent(
                startMs = 12000L,
                endMs = 15000L,
                eventType = "VICTORY",
                confidence = 0.50f, // Low confidence -> should be skipped
                importance = 0.4f
            )
        )

        val overlays = AiContentGenerator.generateAutoTextOverlays(highlights)
        assertEquals("Only high confidence event (>=0.75) should produce overlay", 1, overlays.size)
        assertEquals("HEADSHOT 🎯", overlays[0].text)
        assertEquals("SCALE", overlays[0].animation)
    }

    @Test
    fun testTitleGenerator_ProducesFiveTitlesPerGame() {
        val mockHighlights = listOf(
            AiHighlightEvent(startMs = 1000L, endMs = 4000L, eventType = "CLUTCH", confidence = 0.9f, importance = 0.95f)
        )

        GameType.entries.forEach { game ->
            val titles = AiContentGenerator.generateTitles(game, mockHighlights)
            assertEquals("Should generate exactly 5 titles for ${game.name}", 5, titles.size)
            assertTrue("Titles should not be empty", titles.all { it.isNotBlank() })
        }
    }

    @Test
    fun testDescriptionGenerator_IncludesTimestampsAndChannelName() {
        val highlights = listOf(
            AiHighlightEvent(startMs = 65000L, endMs = 70000L, eventType = "BOOYAH", confidence = 0.95f, importance = 0.9f)
        )

        val description = AiContentGenerator.generateDescription(GameType.FREE_FIRE, "NinjaGamer", highlights)
        assertTrue(description.contains("NinjaGamer"))
        assertTrue(description.contains("FREE FIRE"))
        assertTrue(description.contains("01:05")) // Timestamp for 65000ms
    }

    @Test
    fun testHashtagGenerator_RelevantGameHashtags() {
        val ffHashtags = AiContentGenerator.generateHashtags(GameType.FREE_FIRE)
        assertTrue(ffHashtags.contains("#FreeFire"))
        assertTrue(ffHashtags.contains("#Booyah"))

        val bgmiHashtags = AiContentGenerator.generateHashtags(GameType.BGMI)
        assertTrue(bgmiHashtags.contains("#BGMI"))
        assertTrue(bgmiHashtags.contains("#BGMIClutch"))

        val pubgHashtags = AiContentGenerator.generateHashtags(GameType.PUBG)
        assertTrue(pubgHashtags.contains("#PUBG"))
        assertTrue(pubgHashtags.contains("#ChickenDinner"))
    }
}
