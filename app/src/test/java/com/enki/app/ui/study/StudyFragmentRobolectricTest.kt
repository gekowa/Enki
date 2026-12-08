package com.enki.app.ui.study

import android.view.LayoutInflater
import android.widget.Button
import com.enki.app.MainActivity
import com.enki.app.databinding.FragmentStudyBinding
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudyFragmentRobolectricTest {
    @Test fun quizLayoutPreservesOptionCasingAndShowsGroupTitles() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        try {
            val binding = FragmentStudyBinding.inflate(LayoutInflater.from(activity))
            val options = listOf("Mixed Case Answer", "Second Choice", "Third Choice", "Fourth Choice")
            val meaningButtons = listOf(
                binding.studyMeaning0,
                binding.studyMeaning1,
                binding.studyMeaning2,
                binding.studyMeaning3,
            )
            meaningButtons.forEachIndexed { index, button -> button.text = options[index] }

            assertThat(meaningButtons.map { it.text.toString() })
                .containsExactlyElementsIn(options)
                .inOrder()
            val optionButtons = meaningButtons + listOf<Button>(
                binding.studyPos0,
                binding.studyPos1,
                binding.studyPos2,
                binding.studyPos3,
            )
            optionButtons.forEach { assertThat(it.isAllCaps).isFalse() }

            assertThat(binding.studyPosTitle.text.toString()).isEqualTo("词性")
            assertThat(binding.studyMeaningTitle.text.toString()).isEqualTo("释义")
            assertThat(binding.studyPosGroup).isNotNull()
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
