package com.enki.app

import android.content.pm.ActivityInfo
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.navigation.Navigation
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Robolectric 4.16 supports up to SDK 36; app targets 37
class MainActivityTest {
    @Test fun locksPortraitAndHostsNavigation() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertThat(activity.requestedOrientation)
            .isEqualTo(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        assertThat(activity.findViewById<View>(R.id.nav_host)).isNotNull()
    }

    @Test fun backButtonIsHiddenOnHomeAndReturnsFromHistory() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val back = activity.findViewById<View>(R.id.main_back)
        val navController = Navigation.findNavController(activity, R.id.nav_host)

        assertThat(back.visibility).isEqualTo(View.GONE)
        navController.navigate(R.id.historyFragment)
        assertThat(back.visibility).isEqualTo(View.VISIBLE)

        back.performClick()

        assertThat(navController.currentDestination?.id).isEqualTo(R.id.homeFragment)
        assertThat(back.visibility).isEqualTo(View.GONE)
    }

    @Test fun backButtonUsesActivityBackDispatcher() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        var received = false
        activity.onBackPressedDispatcher.addCallback(
            activity,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    received = true
                }
            },
        )

        activity.findViewById<View>(R.id.main_back).performClick()

        assertThat(received).isTrue()
    }
}
