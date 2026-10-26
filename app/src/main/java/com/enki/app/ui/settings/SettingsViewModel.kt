package com.enki.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.enki.app.settings.SettingsRepository
import com.enki.app.study.StarThresholds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SettingsField { TARGET, TWO_STAR, THREE_STAR, FOUR_STAR, FIVE_STAR }

enum class SettingsFieldError { NOT_A_NUMBER, NOT_POSITIVE, OUT_OF_RANGE, NOT_INCREASING }

data class SettingsUiState(
    val values: Map<SettingsField, String>,
    val errors: Map<SettingsField, SettingsFieldError>,
    val saved: Boolean = false,
) {
    val isValid: Boolean get() = errors.isEmpty()
}

/** The only caller of [SettingsRepository]; validates inline on every keystroke, persists only when valid. */
class SettingsViewModel(private val settings: SettingsRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(load())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    fun onFieldChanged(field: SettingsField, text: String) {
        _uiState.update { state ->
            state.copy(
                values = state.values + (field to text),
                errors = validate(state.values + (field to text)),
                saved = false,
            )
        }
    }

    /** No-op while any field is invalid; the repository re-validates as the final guard. */
    fun save() {
        val state = _uiState.value
        if (!state.isValid) return
        viewModelScope.launch {
            settings.update(
                dailyTarget = state.parsed(SettingsField.TARGET) ?: return@launch,
                thresholds = StarThresholds(
                    two = state.parsed(SettingsField.TWO_STAR)!!,
                    three = state.parsed(SettingsField.THREE_STAR)!!,
                    four = state.parsed(SettingsField.FOUR_STAR)!!,
                    five = state.parsed(SettingsField.FIVE_STAR)!!,
                ),
            )
            _uiState.update { it.copy(saved = true) }
        }
    }

    private fun load(): SettingsUiState {
        val thresholds = settings.thresholds()
        return SettingsUiState(
            values = mapOf(
                SettingsField.TARGET to settings.dailyTarget().toString(),
                SettingsField.TWO_STAR to thresholds.two.toString(),
                SettingsField.THREE_STAR to thresholds.three.toString(),
                SettingsField.FOUR_STAR to thresholds.four.toString(),
                SettingsField.FIVE_STAR to thresholds.five.toString(),
            ),
            errors = emptyMap(),
        )
    }

    private fun validate(values: Map<SettingsField, String>): Map<SettingsField, SettingsFieldError> {
        val errors = mutableMapOf<SettingsField, SettingsFieldError>()
        val target = values.number(SettingsField.TARGET)
        when {
            target == null -> errors[SettingsField.TARGET] = SettingsFieldError.NOT_A_NUMBER
            target <= 0 -> errors[SettingsField.TARGET] = SettingsFieldError.NOT_POSITIVE
        }
        THRESHOLD_FIELDS.forEach { field ->
            val value = values.number(field)
            when {
                value == null -> errors[field] = SettingsFieldError.NOT_A_NUMBER
                value !in 0..100 -> errors[field] = SettingsFieldError.OUT_OF_RANGE
            }
        }
        val parsed = THRESHOLD_FIELDS.mapNotNull { values.number(it) }
        // Ordering is only meaningful once every threshold is a valid 0..100 number; checking it
        // earlier would blanket-replace accurate per-field errors (e.g. five=101) with NOT_INCREASING.
        if (parsed.size == THRESHOLD_FIELDS.size && THRESHOLD_FIELDS.none { it in errors }) {
            val ordered = runCatching {
                StarThresholds(parsed[0], parsed[1], parsed[2], parsed[3])
            }.isSuccess
            if (!ordered) THRESHOLD_FIELDS.forEach { errors[it] = SettingsFieldError.NOT_INCREASING }
        }
        return errors
    }

    private fun SettingsUiState.parsed(field: SettingsField): Int? = values.number(field)

    private fun Map<SettingsField, String>.number(field: SettingsField): Int? = this[field]?.trim()?.toIntOrNull()

    private companion object {
        val THRESHOLD_FIELDS = listOf(
            SettingsField.TWO_STAR,
            SettingsField.THREE_STAR,
            SettingsField.FOUR_STAR,
            SettingsField.FIVE_STAR,
        )
    }
}
