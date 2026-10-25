package com.enki.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One dictionary entry. `normalizedKey` is the immutable natural key (side1, side2, POS). */
@Entity(tableName = "word_entries", indices = [Index(value = ["normalizedKey"], unique = true)])
data class WordEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val normalizedKey: String,
    val side1: String,
    val side2: String,
    val partOfSpeech: String,
    val examples: List<String>,
    val side1Distractors: List<String>,
    val side2Distractors: List<String>,
)
