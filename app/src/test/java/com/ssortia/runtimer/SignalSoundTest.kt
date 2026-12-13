package com.ssortia.runtimer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalSoundTest {
    @Test
    fun `звук отсчёта укладывается в секунду до следующего сигнала`() {
        assertTrue(soundDurationMs(Signal.COUNTDOWN) < 1_000)
    }

    @Test
    fun `смена отрезка использует звук финального сигнала`() {
        assertEquals(soundDurationMs(Signal.FINISH), soundDurationMs(Signal.INTERVAL))
    }

    @Test
    fun `длительность сигнала равна длительности его звука`() {
        assertEquals(950, soundDurationMs(Signal.COUNTDOWN))
        assertEquals(1220, soundDurationMs(Signal.START))
        assertEquals(1240, soundDurationMs(Signal.INTERVAL))
        assertEquals(370, soundDurationMs(Signal.SPLIT))
        assertEquals(1240, soundDurationMs(Signal.FINISH))
    }

    @Test
    fun `длительность с запасом для каждого сигнала`() {
        assertEquals(1250, soundWithTailMs(Signal.COUNTDOWN))
        assertEquals(1520, soundWithTailMs(Signal.START))
        assertEquals(1540, soundWithTailMs(Signal.INTERVAL))
        assertEquals(1540, soundWithTailMs(Signal.FINISH))
    }

    @Test
    fun `музыка приглушается за секунду до сигнала`() {
        assertFalse(shouldDuck(1_001, duckMusic = true))
        assertTrue(shouldDuck(1_000, duckMusic = true))
        assertTrue(shouldDuck(1, duckMusic = true))
        assertTrue(shouldDuck(0, duckMusic = true))
        // В конце отсчёта время до старта может уйти в минус
        assertTrue(shouldDuck(-1, duckMusic = true))
    }

    @Test
    fun `на паузе музыка не приглушается`() {
        assertFalse(shouldDuck(500, duckMusic = true, paused = true))
        assertTrue(shouldDuck(500, duckMusic = true, paused = false))
    }

    @Test
    fun `после продолжения музыка приглушается, если до сигнала не больше секунды`() {
        // Бег 60 с, шаг 30 с, 2 повтора: сигналы на 60 с, 90 с и финал на 150 с
        val workout = Workout(runSec = 60, walkSec = 30, rounds = 2)

        assertFalse(shouldDuckAfterResume(workout, 58_999, duckMusic = true))
        assertTrue(shouldDuckAfterResume(workout, 59_000, duckMusic = true))
        assertTrue(shouldDuckAfterResume(workout, 59_500, duckMusic = true))
        // Шаг кончается сигналом так же, как бег
        assertTrue(shouldDuckAfterResume(workout, 89_500, duckMusic = true))
        assertTrue(shouldDuckAfterResume(workout, 149_500, duckMusic = true))
        assertFalse(shouldDuckAfterResume(workout, 60_000, duckMusic = true))
    }

    @Test
    fun `после конца тренировки музыка не приглушается`() {
        val workout = Workout(runSec = 60, walkSec = 30, rounds = 2)

        assertFalse(shouldDuckAfterResume(workout, 150_000, duckMusic = true))
        assertFalse(shouldDuckAfterResume(workout, 151_000, duckMusic = true))
    }

    @Test
    fun `музыка приглушается перед ближайшей допустимой промежуточной отметкой`() {
        val workout = Workout(runSec = 120, walkSec = 60, rounds = 2)
        assertEquals(2_000L, msToNextWorkoutSignal(workout, 58_000, 60))
        assertEquals(1_000L, msToNextWorkoutSignal(workout, 59_000, 60))
        assertTrue(shouldDuckAfterResume(workout, 59_000, duckMusic = true, splitIntervalSec = 60))
        // На отметке 60 с до следующей допустимой отметки уже далеко, музыка не приглушается.
        assertEquals(60_000L, msToNextWorkoutSignal(workout, 60_000, 60))
        assertFalse(shouldDuckAfterResume(workout, 60_000, duckMusic = true, splitIntervalSec = 60))
    }

    @Test
    fun `на шаге музыка приглушается перед границей без промежуточных отметок`() {
        val workout = Workout(runSec = 120, walkSec = 90, rounds = 2)
        assertEquals(45_000L, msToNextWorkoutSignal(workout, 165_000, 15))
        assertFalse(shouldDuckAfterResume(workout, 165_000, duckMusic = true, splitIntervalSec = 15))
    }

    @Test
    fun `музыка приглушается перед двумя сигналами финального отсчёта`() {
        val workout = Workout(runSec = 120, walkSec = 0, rounds = 1)
        assertEquals(1_000L, msToNextWorkoutSignal(workout, 117_000, 0))
        assertEquals(0L, msToNextWorkoutSignal(workout, 118_000, 0))
        assertTrue(shouldDuckAfterResume(workout, 117_000, duckMusic = true))
        assertTrue(shouldDuckAfterResume(workout, 118_500, duckMusic = true))
    }

    @Test
    fun `при выключенной настройке музыка заранее не приглушается`() {
        assertFalse(shouldDuck(0, duckMusic = false))
        assertFalse(shouldDuck(-1, duckMusic = false))
    }

    @Test
    fun `при выключенной настройке музыка не приглушается и после продолжения`() {
        val workout = Workout(runSec = 60, walkSec = 30, rounds = 2)

        // В этих точках при включённой настройке музыка приглушилась бы
        assertFalse(shouldDuckAfterResume(workout, 59_000, duckMusic = false))
        assertFalse(shouldDuckAfterResume(workout, 59_500, duckMusic = false))
        assertFalse(shouldDuckAfterResume(workout, 89_500, duckMusic = false))
        assertFalse(shouldDuckAfterResume(workout, 149_500, duckMusic = false))
    }
}
