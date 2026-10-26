package com.enki.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

/** Natural-key reads and upserts for word entries. */
@Dao
interface WordDao {
    @Query("SELECT * FROM word_entries WHERE normalizedKey = :key")
    suspend fun byKey(key: String): WordEntryEntity?

    @Insert
    suspend fun insert(entity: WordEntryEntity): Long

    @Update
    suspend fun update(entity: WordEntryEntity)

    @Query("SELECT * FROM word_entries ORDER BY id")
    suspend fun all(): List<WordEntryEntity>

    @Query("SELECT COUNT(*) FROM word_entries")
    suspend fun count(): Int

    @Query("SELECT * FROM word_entries WHERE id = :id")
    suspend fun word(id: Long): WordEntryEntity?
}
