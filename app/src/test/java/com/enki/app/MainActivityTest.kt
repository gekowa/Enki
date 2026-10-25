package com.enki.app

import android.content.pm.ActivityInfo
import android.view.View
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
}
