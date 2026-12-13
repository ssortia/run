package com.ssortia.runtimer

import org.junit.Assert.assertEquals
import org.junit.Test

class PresetRowTextTest {
    private fun row(week: Int): PresetRowText {
        val preset = WORKOUT_PRESETS.first { it.week == week }
        return presetRowText(preset, "Неделя $week", "Бег", "Шаг", "мин", "с")
    }

    @Test
    fun `неделя 2`() {
        assertEquals(PresetRowText("Неделя 2", "Бег 2:00 · Шаг 2:00 · ×6", "22 мин"), row(2))
    }

    @Test
    fun `бег с секундами`() {
        assertEquals("Бег 4:30 · Шаг 2:00 · ×4", row(4).details)
    }

    @Test
    fun `неделя 12 без шага`() {
        assertEquals("Бег 30:00 · ×1", row(12).details)
        assertEquals("30 мин", row(12).total)
    }

    @Test
    fun `общее время без последнего шага`() {
        assertEquals("23 мин", row(3).total)
        assertEquals("28 мин", row(7).total)
        assertEquals("26 мин", row(8).total)
    }

    @Test
    fun `общее время целыми минутами`() {
        assertEquals("5 мин", formatPresetTotal(300_000, "мин", "с"))
    }

    @Test
    fun `общее время с секундами`() {
        assertEquals("2 мин 5 с", formatPresetTotal(125_000, "мин", "с"))
    }

    @Test
    fun `меньше минуты только секунды`() {
        assertEquals("45 с", formatPresetTotal(45_000, "мин", "с"))
    }

    @Test
    fun `час и больше без часов`() {
        assertEquals("60 мин", formatPresetTotal(3_600_000, "мин", "с"))
        assertEquals("125 мин 10 с", formatPresetTotal(7_510_000, "мин", "с"))
    }

    @Test
    fun `ноль даёт ноль минут`() {
        assertEquals("0 мин", formatPresetTotal(0, "мин", "с"))
    }

    @Test
    fun `отрицательное время прижимается к нулю`() {
        assertEquals("0 мин", formatPresetTotal(-5_000, "мин", "с"))
    }

    @Test
    fun `параметры тренировки с шагом`() {
        assertEquals("Бег 2:00 · Шаг 1:30 · ×6", workoutDetailsText(Workout(120, 90, 6), "Бег", "Шаг"))
    }

    @Test
    fun `параметры тренировки из одного повтора без шага`() {
        assertEquals("Бег 30:00 · ×1", workoutDetailsText(Workout(1800, 0, 1), "Бег", "Шаг"))
    }
}
