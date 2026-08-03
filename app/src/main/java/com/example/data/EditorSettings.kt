package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class EditMode {
    OFFLINE_BASIC, ONLINE_AI
}

enum class EditIntensity {
    LIGHT, BALANCED, VIRAL
}

enum class GameType {
    FREE_FIRE, BGMI, PUBG, COD_MOBILE, VALORANT, CS2, GTA, MINECRAFT, FORTNITE, RACING, CRICKET, FOOTBALL, FIGHTING, HORROR, GENERIC
}

enum class MemeFrequency {
    OFF, LOW, MEDIUM, HIGH
}

enum class OutputMode {
    SHORTS, MULTIPLE_SHORTS, LONG, BOTH
}

enum class ExportQuality {
    P720, P1080, P4K
}

enum class CaptionPresetStyle {
    GAMING, ESPORTS, MINIMAL, BOLD, SHORTS
}

enum class TextOverlayAnimation {
    FADE, SCALE, SLIDE, TYPEWRITER, NONE
}

enum class CaptionPosition {
    TOP, CENTER, BOTTOM
}

enum class WatermarkPosition {
    TOP_RIGHT, TOP_LEFT, BOTTOM_RIGHT, BOTTOM_LEFT
}

@Entity(tableName = "editor_settings")
data class EditorSettings(
    @PrimaryKey val id: Int = 1,
    val channelName: String = "King Ninja55",
    val channelLogoPath: String? = null,
    val introVideoPath: String? = null,
    val outroVideoPath: String? = null,
    val watermarkImagePath: String? = null,
    val preferredFontPath: String? = null,
    val bgMusicPath: String? = null,
    
    val editMode: EditMode = EditMode.OFFLINE_BASIC,
    val editIntensity: EditIntensity = EditIntensity.BALANCED,
    val selectedGameType: GameType = GameType.GENERIC,
    
    val memeFrequency: MemeFrequency = MemeFrequency.LOW,
    val masterMemesEnabled: Boolean = true,
    val autoMemeDetection: Boolean = true,
    val memePack: String = "Default Gaming Pack",
    val soundFrequency: String = "NORMAL",
    val soundAudioVolume: Float = 0.8f,
    
    val isSmartCropEnabled: Boolean = true,
    val isAutoZoomEnabled: Boolean = true,
    val isAutoSlowMotionEnabled: Boolean = true,
    val isAutoTransitionsEnabled: Boolean = true,
    val isAutoTextOverlaysEnabled: Boolean = true,
    val isCinematicColorEnabled: Boolean = false,
    
    val isCaptionsEnabled: Boolean = true,
    val captionPresetStyle: CaptionPresetStyle = CaptionPresetStyle.GAMING,
    val captionFont: String = "Roboto Bold",
    val captionSizeSp: Int = 24,
    val captionColorHex: String = "#FFFF00",
    val captionStrokeColorHex: String = "#000000",
    val captionStrokeWidthDp: Int = 3,
    val captionShadowColorHex: String = "#80000000",
    val captionBackgroundColorHex: String = "#00000000",
    val captionBackgroundOpacity: Float = 0.0f,
    val captionAnimation: TextOverlayAnimation = TextOverlayAnimation.SCALE,
    val captionPosition: CaptionPosition = CaptionPosition.BOTTOM,
    
    val isBgMusicEnabled: Boolean = false,
    
    val minShortDurationSec: Int = 15,
    val maxShortDurationSec: Int = 35,
    val numberOfShorts: Int = 3,
    
    val watermarkPosition: WatermarkPosition = WatermarkPosition.TOP_RIGHT,
    val watermarkOpacityPercent: Int = 80,
    val watermarkScalePercent: Int = 15,
    val isWatermarkEnabled: Boolean = true,
    
    val isIntroEnabled: Boolean = true,
    val isOutroEnabled: Boolean = true,
    
    val gameAudioVolume: Float = 1.0f,
    val memeAudioVolume: Float = 0.8f,
    val bgMusicVolume: Float = 0.4f,
    
    val shortsQuality: ExportQuality = ExportQuality.P1080,
    val longVideoQuality: ExportQuality = ExportQuality.P1080,
    val defaultOutputQuality: ExportQuality = ExportQuality.P1080,
    val exportFps: Int = 60,
    val exportBitrateMbps: Int = 12,
    val outputFolder: String = "Movies/NinjaAutoEditor"
)
