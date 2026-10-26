package com.enki.app.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.enki.app.study.StarThresholds
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Robolectric 4.16 supports up to SDK 36; app targets 37
class SettingsRepositoryTest {
    private lateinit var context: Context
    private lateinit var repository: SettingsRepository

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = SettingsRepository(context)
    }

    @Test fun freshInstallReadsDefaults() {
        assertThat(repository.dailyTarget()).isEqualTo(SettingsRepository.DEFAULT_DAILY_TARGET)
        assertThat(repository.thresholds()).isEqualTo(SettingsRepository.DEFAULT_THRESHOLDS)
        assertThat(repository.thresholds()).isEqualTo(StarThresholds(40, 60, 75, 90))
    }

    @Test fun validatedUpdatePersistsAcrossInstances() {
        repository.update(25, StarThresholds(30, 50, 70, 90))

        val reloaded = SettingsRepository(context)
        assertThat(reloaded.dailyTarget()).isEqualTo(25)
        assertThat(reloaded.thresholds()).isEqualTo(StarThresholds(30, 50, 70, 90))
    }

    @Test fun invalidUpdateThrowsAndPersistsNothing() {
        assertThrows(IllegalArgumentException::class.java) {
            repository.update(0, StarThresholds(40, 60, 75, 90))
        }
        assertThrows(IllegalArgumentException::class.java) {
            repository.update(-3, StarThresholds(40, 60, 75, 90))
        }
        assertThrows(IllegalArgumentException::class.java) {
            repository.update(30, StarThresholds(90, 60, 75, 40))
        }

        assertThat(repository.dailyTarget()).isEqualTo(SettingsRepository.DEFAULT_DAILY_TARGET)
        assertThat(repository.thresholds()).isEqualTo(SettingsRepository.DEFAULT_THRESHOLDS)
    }

    @Test fun handEditedCorruptValuesFallBackToDefaults() {
        context.getSharedPreferences(SettingsRepository.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(SettingsRepository.KEY_DAILY_TARGET, -5)
            .putInt(SettingsRepository.KEY_TWO_STAR, 90)
            .putInt(SettingsRepository.KEY_THREE_STAR, 40)
            .putInt(SettingsRepository.KEY_FOUR_STAR, 75)
            .putInt(SettingsRepository.KEY_FIVE_STAR, 101)
            .commit()

        assertThat(repository.dailyTarget()).isEqualTo(SettingsRepository.DEFAULT_DAILY_TARGET)
        assertThat(repository.thresholds()).isEqualTo(SettingsRepository.DEFAULT_THRESHOLDS)
    }
}
