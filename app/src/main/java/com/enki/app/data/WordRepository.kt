package com.enki.app.data

import androidx.room.withTransaction
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.data.db.StudyCardEntity
import com.enki.app.data.db.WordEntryEntity

/** Imports validated rows transactionally; card progress survives content updates. */
class WordRepository(private val database: EnkiDatabase) {
    private val wordDao = database.wordDao()
    private val studyDao = database.studyDao()

    suspend fun upsert(rows: List<ValidatedWordRow>): ImportSummary = database.withTransaction {
        var added = 0
        var updated = 0
        var unchanged = 0
        var cardsCreated = 0
        rows.forEach { row ->
            val key = naturalWordKey(row.side1, row.side2, row.partOfSpeech)
            val existing = wordDao.byKey(key)
            if (existing == null) {
                val wordId = wordDao.insert(row.toEntity(key))
                studyDao.insertCards(Direction.entries.map { StudyCardEntity.new(wordId, it) })
                added += 1
                cardsCreated += 2
            } else if (existing.hasSameContent(row)) {
                unchanged += 1
            } else {
                wordDao.update(existing.withContent(row))
                updated += 1
            }
        }
        ImportSummary(added, updated, unchanged, cardsCreated)
    }
}

private fun ValidatedWordRow.toEntity(key: String) = WordEntryEntity(
    normalizedKey = key,
    side1 = side1.trim(),
    side2 = side2.trim(),
    partOfSpeech = partOfSpeech.trim(),
    examples = examples,
    side1Distractors = side1Distractors,
    side2Distractors = side2Distractors,
)

private fun WordEntryEntity.hasSameContent(row: ValidatedWordRow) =
    side1 == row.side1.trim() &&
        side2 == row.side2.trim() &&
        partOfSpeech == row.partOfSpeech.trim() &&
        examples == row.examples &&
        side1Distractors == row.side1Distractors &&
        side2Distractors == row.side2Distractors

/** Updates content fields only; id, normalizedKey, and all cards stay untouched. */
private fun WordEntryEntity.withContent(row: ValidatedWordRow) = copy(
    side1 = row.side1.trim(),
    side2 = row.side2.trim(),
    partOfSpeech = row.partOfSpeech.trim(),
    examples = row.examples,
    side1Distractors = row.side1Distractors,
    side2Distractors = row.side2Distractors,
)
