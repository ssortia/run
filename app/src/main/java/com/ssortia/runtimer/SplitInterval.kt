package com.ssortia.runtimer

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

const val DEFAULT_SPLIT_INTERVAL_SEC = 0
val SPLIT_INTERVAL_OPTIONS_SEC = listOf(0, 15, 30, 45, 60, 90, 120, 180, 240, 300, 600)
val SPLIT_INTERVAL_SLIDER_STEPS = SPLIT_INTERVAL_OPTIONS_SEC.size - 2

fun snapSplitInterval(sec: Int): Int = SPLIT_INTERVAL_OPTIONS_SEC.minBy { abs(it - sec) }

fun splitIntervalToSlider(sec: Int): Float =
    SPLIT_INTERVAL_OPTIONS_SEC.indexOf(snapSplitInterval(sec)).toFloat()

fun sliderToSplitInterval(value: Float): Int =
    SPLIT_INTERVAL_OPTIONS_SEC[value.roundToInt().coerceIn(SPLIT_INTERVAL_OPTIONS_SEC.indices)]

fun splitIntervalLabel(
    sec: Int,
    none: String,
    secondsFormat: String,
    minutesFormat: String,
    minutesAndSecondsFormat: String,
): String {
    val value = snapSplitInterval(sec)
    if (value == 0) return none
    val mins = value / 60
    val secs = value % 60
    return when {
        mins == 0 -> String.format(Locale.getDefault(), secondsFormat, secs)
        secs == 0 -> String.format(Locale.getDefault(), minutesFormat, mins)
        else -> String.format(Locale.getDefault(), minutesAndSecondsFormat, mins, secs)
    }
}
