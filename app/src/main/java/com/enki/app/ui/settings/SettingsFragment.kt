package com.enki.app.ui.settings

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.enki.app.EnkiApplication
import com.enki.app.R
import com.enki.app.databinding.FragmentSettingsBinding
import com.enki.app.ui.common.EnkiViewModelFactory
import kotlinx.coroutines.launch

/** Numeric inputs with inline validation; every write goes through [SettingsViewModel]. */
class SettingsFragment : Fragment(R.layout.fragment_settings) {

    /** Test seam: set by a FragmentFactory before onCreate to inject seeded dependencies. */
    var viewModelFactory: ViewModelProvider.Factory? = null

    private val viewModel: SettingsViewModel by viewModels {
        viewModelFactory ?: defaultFactory()
    }

    private var binding: FragmentSettingsBinding? = null

    private fun defaultFactory(): ViewModelProvider.Factory {
        val container = (requireActivity().application as EnkiApplication).appContainer
        return EnkiViewModelFactory(container.studyRepository, container.settingsRepository, container.historyRepository)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentSettingsBinding.bind(view)
        this.binding = binding
        val fields = mapOf(
            SettingsField.TARGET to binding.settingsTarget,
            SettingsField.TWO_STAR to binding.settingsTwoStar,
            SettingsField.THREE_STAR to binding.settingsThreeStar,
            SettingsField.FOUR_STAR to binding.settingsFourStar,
            SettingsField.FIVE_STAR to binding.settingsFiveStar,
        )
        fields.forEach { (field, input) ->
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

                override fun afterTextChanged(s: Editable?) {
                    viewModel.onFieldChanged(field, s?.toString().orEmpty())
                }
            })
        }
        binding.settingsSave.setOnClickListener { viewModel.save() }
        binding.settingsImport.setOnClickListener { findNavController().navigate(R.id.importFragment) }
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.uiState.collect { render(fields, it) }
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private fun render(fields: Map<SettingsField, EditText>, state: SettingsUiState) {
        fields.forEach { (field, input) ->
            val value = state.values[field].orEmpty()
            if (!input.hasFocus() && input.text.toString() != value) input.setText(value)
            input.error = state.errors[field]?.let(::message)
        }
        binding?.settingsSaved?.isVisible = state.saved
    }

    private fun message(error: SettingsFieldError): String = getString(
        when (error) {
            SettingsFieldError.NOT_A_NUMBER -> R.string.settings_error_number
            SettingsFieldError.NOT_POSITIVE -> R.string.settings_error_positive
            SettingsFieldError.OUT_OF_RANGE -> R.string.settings_error_range
            SettingsFieldError.NOT_INCREASING -> R.string.settings_error_increasing
        },
    )
}
