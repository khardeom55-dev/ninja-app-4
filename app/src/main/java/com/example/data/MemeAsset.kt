package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MemeCategory {
    FUNNY, FAIL, HEADSHOT, VICTORY, SHOCK, RAGE, IMPACT, KILL, DEFEAT, WHOOSH, BASS_HIT, RECORD_SCRATCH, CELEBRATION, SUSPENSE, REACTION, EXPLOSION
}

enum class MemeMediaType {
    IMAGE, AUDIO, VIDEO
}

@Entity(tableName = "meme_assets")
data class MemeAsset(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val filePath: String,
    val mediaType: MemeMediaType,
    val category: MemeCategory,
    val durationMs: Long = 0,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val dateAddedMs: Long = System.currentTimeMillis()
)
