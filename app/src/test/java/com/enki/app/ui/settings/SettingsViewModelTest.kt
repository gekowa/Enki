package com.enki.app.ui.settings

import androidx.test.core.app.ApplicationProvider
import com.enki.app.settings.SettingsRepository
import com.enki.app.study.StarThresholds
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Robolectric 4.16 supports up to SDK 36; app targets 37
class SettingsViewModelTest {
    private lateinit var settings: SettingsRepository
    private lateinit var viewModel: SettingsViewModel

    @Before fun setUp() {
        settings = SettingsRepository(ApplicationProvider.getApplicationContext())
        viewModel = SettingsViewModel(settings)
    }

    @Test fun outOfRangeThresholdKeepsItsOwnErrorAndNeverSaves() {
        viewModel.onFieldChanged(SettingsField.TWO_STAR, "40")
        viewModel.onFieldChanged(SettingsField.THREE_STAR, "60")
        viewModel.onFieldChanged(SettingsField.FOUR_STAR, "75")
        viewModel.onFieldChanged(SettingsField.FIVE_STAR, "101")

        val state = viewModel.uiState.value
        assertThat(state.errors.keys).containsExactly(SettingsField.FIVE_STAR)
        assertThat(state.errors[SettingsField.FIVE_STAR]).isEqualTo(SettingsFieldError.OUT_OF_RANGE)
        assertThat(state.isValid).isFalse()

        viewModel.save()

        assertThat(viewModel.uiState.value.saved).isFalse()
        assertThat(settings.dailyTarget()).isEqualTo(SettingsRepository.DEFAULT_DAILY_TARGET)
        assertThat(settings.thresholds()).isEqualTo(SettingsRepository.DEFAULT_THRESHOLDS)
    }

    @Test fun outOfRangeErrorIsNotOverwrittenByOrderingCheck() {
        // 90/80/75/101 is both unordered and out of range; the precise per-field error wins.
        viewModel.onFieldChanged(SettingsField.TWO_STAR, "90")
        viewModel.onFieldChanged(SettingsField.THREE_STAR, "80")
        viewModel.onFieldChanged(SettingsField.FOUR_STAR, "75")
        viewModel.onFieldChanged(SettingsField.FIVE_STAR, "101")

        val errors = viewModel.uiState.value.errors
        assertThat(errors.keys).containsExactly(SettingsField.FIVE_STAR)
        assertThat(errors[SettingsField.FIVE_STAR]).isEqualTo(SettingsFieldError.OUT_OF_RANGE)
    }

    @Test fun orderedInvalidThresholdsStillReportNotIncreasing() {
        viewModel.onFieldChanged(SettingsField.TWO_STAR, "60")
        viewModel.onFieldChanged(SettingsField.THREE_STAR, "50")
        viewModel.onFieldChanged(SettingsField.FOUR_STAR, "75")
        viewModel.onFieldChanged(SettingsField.FIVE_STAR, "90")

        val errors = viewModel.uiState.value.errors
        assertThat(errors.values.toSet()).containsExactly(SettingsFieldError.NOT_INCREASING)
        assertThat(viewModel.uiState.value.isValid).isFalse()
    }

    @Test fun validEditSavesAndReports() {
        viewModel.onFieldChanged(SettingsField.TARGET, "25")
        viewModel.onFieldChanged(SettingsField.THREE_STAR, "50")

        val state = viewModel.uiState.value
        assertThat(state.errors).isEmpty()
        assertThat(state.isValid).isTrue()

        viewModel.save()

        assertThat(viewModel.uiState.value.saved).isTrue()
        assertThat(settings.dailyTarget()).isEqualTo(25)
        assertThat(settings.thresholds()).isEqualTo(StarThresholds(40, 50, 75, 90))
    }
}
