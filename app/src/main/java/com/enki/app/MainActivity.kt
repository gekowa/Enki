package com.enki.app

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.navigation.fragment.NavHostFragment
import com.enki.app.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.mainBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        val navHost = supportFragmentManager.findFragmentById(R.id.nav_host) as NavHostFragment
        navHost.navController.addOnDestinationChangedListener { _, destination, _ ->
            binding.mainBack.isVisible = destination.id != R.id.homeFragment
        }
        val content = findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            applyNavigationBarPadding(view, insets)
            insets
        }
        content.doOnLayout { view ->
            applyNavigationBarPadding(
                view,
                ViewCompat.getRootWindowInsets(view) ?: WindowInsetsCompat.CONSUMED,
            )
        }
    }

    private fun applyNavigationBarPadding(view: View, insets: WindowInsetsCompat) {
        val reportedBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
        val availableHeight = (
            resources.configuration.screenHeightDp * resources.displayMetrics.density
        ).toInt()
        val unreportedOverlap = (view.height - availableHeight).coerceAtLeast(0)
        val navigationBarHeightId = resources.getIdentifier(
            "navigation_bar_height",
            "dimen",
            "android",
        )
        val navigationBarHeight = if (navigationBarHeightId == 0) {
            0
        } else {
            resources.getDimensionPixelSize(navigationBarHeightId)
        }
        val fallbackBottom = minOf(unreportedOverlap, navigationBarHeight)
        view.setPadding(
            view.paddingLeft,
            view.paddingTop,
            view.paddingRight,
            maxOf(reportedBottom, fallbackBottom),
        )
    }
    }
