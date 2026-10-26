package com.enki.app.ui.common

import android.graphics.Typeface
import android.widget.TextView

/**
 * Requests Helvetica and silently falls back to the system sans-serif when the
 * family is absent. No font binary ships until a redistribution license does.
 */
object Helvetica {
    fun apply(view: TextView) {
        view.typeface = Typeface.create("Helvetica", Typeface.NORMAL)
    }
}
