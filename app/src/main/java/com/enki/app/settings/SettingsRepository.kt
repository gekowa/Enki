package com.enki.app.settings

import android.content.Context
import com.enki.app.study.StarThresholds

/**
 * One named [SharedPreferences] file. Invalid values are never written (update validates first)
 * and never read back (corrupt stored values fall back to defaults).
 */
class SettingsRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun dailyTarget(): Int =
        prefs.getInt(KEY_DAILY_TARGET, DEFAULT_DAILY_TARGET).takeIf { it > 0 } ?: DEFAULT_DAILY_TARGET

    fun thresholds(): StarThresholds = runCatching {
        StarThresholds(
            two = prefs.getInt(KEY_TWO_STAR, DEFAULT_THRESHOLDS.two),
            three = prefs.getInt(KEY_THREE_STAR, DEFAULT_THRESHOLDS.three),
            four = prefs.getInt(KEY_FOUR_STAR, DEFAULT_THRESHOLDS.four),
            five = prefs.getInt(KEY_FIVE_STAR, DEFAULT_THRESHOLDS.five),
        )
    }.getOrDefault(DEFAULT_THRESHOLDS)

    /** One atomic commit; nothing is persisted unless every value validates. */
    fun update(dailyTarget: Int, thresholds: StarThresholds) {
        require(dailyTarget > 0) { "dailyTarget must be positive: $dailyTarget" }
        prefs.edit()
            .putInt(KEY_DAILY_TARGET, dailyTarget)
            .putInt(KEY_TWO_STAR, thresholds.two)
            .putInt(KEY_THREE_STAR, thresholds.three)
            .putInt(KEY_FOUR_STAR, thresholds.four)
            .putInt(KEY_FIVE_STAR, thresholds.five)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "enki_settings"
        const val KEY_DAILY_TARGET = "daily_target"
        const val KEY_TWO_STAR = "threshold_two_star"
        const val KEY_THREE_STAR = "threshold_three_star"
        const val KEY_FOUR_STAR = "threshold_four_star"
        const val KEY_FIVE_STAR = "threshold_five_star"
        const val DEFAULT_DAILY_TARGET = 40
        val DEFAULT_THRESHOLDS = StarThresholds(40, 60, 75, 90)
    }
}
