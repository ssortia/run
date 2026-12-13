package com.ssortia.runtimer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class WorkoutStateTest {
    private val run = Position(index = 0, isRun = true, round = 1, remainingMs = 10_000)
    private val walk = Position(index = 1, isRun = false, round = 1, remainingMs = 10_000)

    // 10 с бега, 10 с шага, 2 повтора: всего 30 с и 3 отрезка
    private val workout = Workout(runSec = 10, walkSec = 10, rounds = 2)

    @Test
    fun `старт не даёт сигнала`() {
        assertNull(signalFor(null, run))
    }

    @Test
    fun `внутри отрезка сигнала нет`() {
        assertNull(signalFor(1, walk))
    }

    @Test
    fun `смена отрезка даёт обычный сигнал`() {
        assertEquals(Signal.INTERVAL, signalFor(0, walk))
    }

    @Test
    fun `промежуточная отметка даёт SPLIT только внутри бега`() {
        val longWorkout = Workout(runSec = 120, walkSec = 120, rounds = 2)
        val previousRun = tickAt(longWorkout, 59_750, 0, splitIntervalSec = 60).state.position.remainingMs
        assertEquals(Signal.SPLIT, tickAt(longWorkout, 60_000, 0, previousRemainingMs = previousRun, splitIntervalSec = 60).signal)
        val previousWalk = tickAt(longWorkout, 179_750, 1, splitIntervalSec = 60).state.position.remainingMs
        assertNull(tickAt(longWorkout, 180_000, 1, previousRemainingMs = previousWalk, splitIntervalSec = 60).signal)
    }

    @Test
    fun `один опоздавший тик выдаёт максимум один SPLIT, а граница важнее`() {
        val longWorkout = Workout(runSec = 300, walkSec = 120, rounds = 2)
        val previous = tickAt(longWorkout, 10_000, 0, splitIntervalSec = 60).state.position.remainingMs
        assertEquals(Signal.SPLIT, tickAt(longWorkout, 185_000, 0, previousRemainingMs = previous, splitIntervalSec = 60).signal)
        assertEquals(Signal.INTERVAL, tickAt(longWorkout, 300_000, 0, previousRemainingMs = 60_000, splitIntervalSec = 60).signal)
    }

    @Test
    fun `нет сигнала на первом шаге на паузе или если до конца меньше трёх секунд`() {
        val longWorkout = Workout(runSec = 120, walkSec = 0, rounds = 1)
        assertNull(tickAt(longWorkout, 60_000, 0, splitIntervalSec = 60).signal)
        assertNull(tickAt(longWorkout, 60_000, 0, previousRemainingMs = 60_250, splitIntervalSec = 60, paused = true).signal)
        assertEquals(Signal.SPLIT, tickAt(longWorkout, 117_000, 0, previousRemainingMs = 60_250, splitIntervalSec = 30).signal)
        assertNull(tickAt(longWorkout, 117_001, 0, previousRemainingMs = 60_250, splitIntervalSec = 30).signal)
        assertNull(tickAt(longWorkout, 60_000, 0, previousRemainingMs = 60_250).signal)
    }

    @Test
    fun `перед финалом звучит отсчёт за две и одну секунду, затем FINISH`() {
        val shortWorkout = Workout(runSec = 10, walkSec = 0, rounds = 1)
        val first = tickAt(shortWorkout, 7_750, 0)
        assertNull(first.signal)
        val twoSeconds = tickAt(
            shortWorkout, 8_000, 0,
            previousRemainingMs = first.state.position.remainingMs,
            previousWorkoutRemainingMs = 2_250,
        )
        assertEquals(Signal.COUNTDOWN, twoSeconds.signal)
        val oneSecond = tickAt(
            shortWorkout, 9_000, 0,
            previousRemainingMs = twoSeconds.state.position.remainingMs,
            previousWorkoutRemainingMs = 2_000,
        )
        assertEquals(Signal.COUNTDOWN, oneSecond.signal)
        val finish = tickAt(shortWorkout, 10_000, 0, previousWorkoutRemainingMs = 1_000)
        assertEquals(Signal.FINISH, finish.signal)
    }

    @Test
    fun `финальный отсчёт не догоняется после паузы`() {
        val shortWorkout = Workout(runSec = 10, walkSec = 0, rounds = 1)
        val paused = tickAt(shortWorkout, 8_000, 0, paused = true, previousWorkoutRemainingMs = 2_250)
        assertNull(paused.signal)
        val resumed = tickAt(shortWorkout, 8_001, 0, previousWorkoutRemainingMs = 2_000)
        assertNull(resumed.signal)
    }

    @Test
    fun `конец тренировки даёт финальный сигнал`() {
        assertEquals(Signal.FINISH, signalFor(1, null))
    }

    @Test
    fun `конец тренировки на первом шаге даёт финальный сигнал`() {
        assertEquals(Signal.FINISH, signalFor(null, null))
    }

    @Test
    fun `пропущенный отрезок даёт обычный сигнал`() {
        assertEquals(Signal.INTERVAL, signalFor(0, run.copy(index = 2, round = 2)))
    }

    @Test
    fun `время показывает минуты и секунды с ведущим нулём`() {
        assertEquals("2:00", formatTime(120_000))
        assertEquals("1:05", formatTime(65_000))
        assertEquals("99:59", formatTime(5_999_000))
    }

    @Test
    fun `минуты больше 99 показываются полностью`() {
        assertEquals("100:00", formatTime(6_000_000))
        assertEquals("396:00", formatTime(23_760_000))
    }

    @Test
    fun `цифры времени не зависят от языка системы`() {
        val saved = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("ar-u-nu-arab"))
        try {
            assertEquals("2:00", formatTime(120_000))
            assertEquals("1:00:00", formatTotal(3_600_000))
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test
    fun `итог меньше часа показывается как минуты и секунды`() {
        assertEquals("26:00", formatTotal(1_560_000))
        assertEquals("59:59", formatTotal(3_599_000))
        assertEquals("0:00", formatTotal(0))
    }

    @Test
    fun `итог от часа показывается с часами`() {
        assertEquals("1:00:00", formatTotal(3_600_000))
        assertEquals("1:00:00", formatTotal(3_599_001))
        assertEquals("6:36:00", formatTotal(23_760_000))
    }

    @Test
    fun `итог максимальной тренировки читается`() {
        assertEquals("328:16:43", formatTotal(WorkoutSettings(99, 59, 99, 59, 99).toWorkout().totalMs))
    }

    @Test
    fun `секунды округляются вверх`() {
        assertEquals("2:00", formatTime(119_001))
        assertEquals("1:59", formatTime(119_000))
        assertEquals("0:02", formatTime(1_250))
    }

    @Test
    fun `вблизи нуля время не обнуляется раньше конца`() {
        assertEquals("0:01", formatTime(1_000))
        assertEquals("0:01", formatTime(1))
        assertEquals("0:00", formatTime(0))
        assertEquals("0:00", formatTime(-1))
    }

    @Test
    fun `отсчёт показывает целые секунды`() {
        assertEquals(5L, wholeSeconds(5_000))
    }

    @Test
    fun `секунды отсчёта округляются вверх`() {
        assertEquals(5L, wholeSeconds(4_001))
        assertEquals(4L, wholeSeconds(4_000))
    }

    @Test
    fun `в конце отсчёта остаётся единица, а не ноль`() {
        assertEquals(1L, wholeSeconds(1))
    }

    // Отсчёт с произвольным началом: значения elapsedRealtime не обязаны начинаться с нуля
    private fun countdownTick(
        remainingMs: Long,
        previousRemainingMs: Long? = null,
        soundFailed: Boolean = false,
        soundMuted: Boolean = false,
    ) = countdownTickAt(
        startedAt = 100_000 + remainingMs,
        now = 100_000,
        previousRemainingMs = previousRemainingMs,
        soundFailed = soundFailed,
        soundMuted = soundMuted,
    )

    @Test
    fun `сигнал отсчёта звучит, когда остаток пересёк 2 и 1 секунду`() {
        assertEquals(Signal.COUNTDOWN, countdownTick(remainingMs = 2_000, previousRemainingMs = 2_250)?.signal)
        assertEquals(Signal.COUNTDOWN, countdownTick(remainingMs = 1_990, previousRemainingMs = 2_240)?.signal)
        assertEquals(Signal.COUNTDOWN, countdownTick(remainingMs = 1_000, previousRemainingMs = 1_250)?.signal)
        assertEquals(Signal.COUNTDOWN, countdownTick(remainingMs = 995, previousRemainingMs = 1_001)?.signal)
    }

    @Test
    fun `между границами сигнала отсчёта нет`() {
        assertNull(countdownTick(remainingMs = 2_250, previousRemainingMs = 2_500)?.signal)
        assertNull(countdownTick(remainingMs = 1_750, previousRemainingMs = 2_000)?.signal)
        assertNull(countdownTick(remainingMs = 250, previousRemainingMs = 500)?.signal)
        assertNull(countdownTick(remainingMs = 5_000, previousRemainingMs = 5_250)?.signal)
    }

    @Test
    fun `граница даёт сигнал один раз`() {
        // Шаг ровно на границе подал сигнал, следующий шаг ниже неё сигнала не даёт
        assertNull(countdownTick(remainingMs = 1_750, previousRemainingMs = 2_000)?.signal)
        assertNull(countdownTick(remainingMs = 750, previousRemainingMs = 1_000)?.signal)
    }

    @Test
    fun `запоздавший шаг через обе границы даёт один сигнал`() {
        assertEquals(Signal.COUNTDOWN, countdownTick(remainingMs = 500, previousRemainingMs = 3_000)?.signal)
    }

    @Test
    fun `на первом шаге сигнала отсчёта задним числом нет`() {
        assertNull(countdownTick(remainingMs = 2_000)?.signal)
        assertNull(countdownTick(remainingMs = 900)?.signal)
    }

    @Test
    fun `шаг отсчёта передаёт свой остаток следующему`() {
        assertEquals(2_345L, countdownTick(remainingMs = 2_345)?.remainingMs)
    }

    @Test
    fun `ожидание не перескакивает границу сигнала отсчёта`() {
        assertEquals(100L, countdownTick(remainingMs = 2_100)?.waitMs)
        assertEquals(1L, countdownTick(remainingMs = 1_001)?.waitMs)
        assertEquals(TICK_MS, countdownTick(remainingMs = 2_000)?.waitMs)
        assertEquals(TICK_MS, countdownTick(remainingMs = 3_000)?.waitMs)
    }

    @Test
    fun `время до ближайшего сигнала отсчёта`() {
        assertEquals(3_000L, msToNextCountdownSignal(5_000))
        assertEquals(500L, msToNextCountdownSignal(2_500))
        assertEquals(0L, msToNextCountdownSignal(2_000))
        assertEquals(999L, msToNextCountdownSignal(1_999))
        assertEquals(0L, msToNextCountdownSignal(1_000))
        assertEquals(400L, msToNextCountdownSignal(400))
    }

    @Test
    fun `отсчёт заканчивается, когда остаток дошёл до нуля`() {
        assertNull(countdownTick(remainingMs = 0))
    }

    @Test
    fun `при задержке 0 отсчёта нет`() {
        val now = 100_000L

        assertNull(countdownTickAt(startedAt = now + 0, now = now, previousRemainingMs = null))
    }

    @Test
    fun `опоздавший шаг тоже заканчивает отсчёт`() {
        assertNull(countdownTick(remainingMs = -1))
    }

    @Test
    fun `ожидание не длиннее остатка`() {
        assertEquals(1L, countdownTick(remainingMs = 1)?.waitMs)
        assertEquals(249L, countdownTick(remainingMs = 249)?.waitMs)
    }

    @Test
    fun `ожидание не длиннее шага цикла`() {
        assertEquals(TICK_MS, countdownTick(remainingMs = 250)?.waitMs)
        assertEquals(TICK_MS, countdownTick(remainingMs = 251)?.waitMs)
    }

    @Test
    fun `шаг отсчёта публикует секунды с округлением вверх`() {
        assertEquals(1L, countdownTick(remainingMs = 1)?.state?.seconds)
        assertEquals(4L, countdownTick(remainingMs = 4_000)?.state?.seconds)
        assertEquals(5L, countdownTick(remainingMs = 4_001)?.state?.seconds)
    }

    @Test
    fun `внутри одной секунды состояние отсчёта не меняется`() {
        assertEquals(countdownTick(remainingMs = 4_750)?.state, countdownTick(remainingMs = 4_001)?.state)
    }

    @Test
    fun `сбой звука доходит до состояния отсчёта`() {
        assertTrue(countdownTick(remainingMs = 1_000, soundFailed = true)!!.state.soundFailed)
        assertFalse(countdownTick(remainingMs = 1_000)!!.state.soundFailed)
    }

    @Test
    fun `нулевая громкость доходит до состояния отсчёта`() {
        assertTrue(countdownTick(remainingMs = 1_000, soundMuted = true)!!.state.soundMuted)
        assertFalse(countdownTick(remainingMs = 1_000)!!.state.soundMuted)
        assertFalse(countdownTick(remainingMs = 1_000, soundFailed = true)!!.state.soundMuted)
    }

    @Test
    fun `общая длительность равна сумме всех отрезков`() {
        assertEquals(30_000L, workout.totalMs)
        assertEquals(40_000L, Workout(10, 5, 3).totalMs)
        assertEquals(3_000L, Workout(3, 2, 1).totalMs)
        assertEquals(1_560_000L, WorkoutSettings(2, 0, 2, 0, 7).toWorkout().totalMs)
    }

    @Test
    fun `прогресс растёт от нуля до единицы`() {
        assertEquals(0f, workout.progressAt(0), 0f)
        assertEquals(1f / 3, workout.progressAt(10_000), 1e-6f)
        assertEquals(2f / 3, workout.progressAt(20_000), 1e-6f)
        assertEquals(1f, workout.progressAt(30_000), 0f)
    }

    @Test
    fun `прогресс вблизи нуля положительный и мал`() {
        assertEquals(1f / 30_000, workout.progressAt(1), 1e-7f)
    }

    @Test
    fun `прогресс не выходит за границы`() {
        assertEquals(0f, workout.progressAt(-1), 0f)
        assertEquals(1f, workout.progressAt(30_001), 0f)
        assertEquals(1f, workout.progressAt(Long.MAX_VALUE), 0f)
    }

    /** Гоняет цикл как сервис: шаги берутся по кругу, пока [tickAt] не сообщит о конце. */
    private fun simulate(workout: Workout, vararg stepsMs: Long): List<WorkoutTick> {
        val ticks = mutableListOf<WorkoutTick>()
        var previousIndex: Int? = null
        var previousRemaining: Long? = null
        var previousWorkoutRemaining: Long? = null
        var elapsed = 0L
        var step = 0

        while (true) {
            val tick = tickAt(
                workout,
                elapsed,
                previousIndex,
                previousRemainingMs = previousRemaining,
                previousWorkoutRemainingMs = previousWorkoutRemaining,
            )
            ticks += tick
            if (tick.finished) return ticks
            previousIndex = tick.state.position.index
            previousRemaining = tick.state.position.remainingMs
            previousWorkoutRemaining = workout.totalMs - elapsed
            elapsed += stepsMs[step++ % stepsMs.size]
        }
    }

    private val intervalAndFinalCountdowns = listOf(
        Signal.INTERVAL, Signal.INTERVAL, Signal.COUNTDOWN, Signal.COUNTDOWN, Signal.FINISH,
    )

    @Test
    fun `цикл с шагом 250 мс даёт сигналы смены, финальный отсчёт и финал`() {
        assertEquals(intervalAndFinalCountdowns, simulate(workout, 250).mapNotNull { it.signal })
    }

    @Test
    fun `шаги не попадают на границы отрезков, а сигналы те же`() {
        assertEquals(intervalAndFinalCountdowns, simulate(workout, 253).mapNotNull { it.signal })
    }

    @Test
    fun `неровные шаги дают те же сигналы`() {
        val ticks = simulate(workout, 137, 251, 499, 73, 1_210)

        assertEquals(intervalAndFinalCountdowns, ticks.mapNotNull { it.signal })
    }

    @Test
    fun `шаг через целый отрезок даёт один обычный сигнал`() {
        // Отрезки по 1 с: 0 -> 2500 попадает сразу в третий отрезок, 2750 -> 5250 за конец
        val ticks = simulate(Workout(runSec = 1, walkSec = 1, rounds = 2), 2_500, 250)

        assertEquals(2, ticks[1].state.position.index)
        assertEquals(Signal.INTERVAL, ticks[1].signal)
        assertEquals(listOf(Signal.INTERVAL, Signal.FINISH), ticks.mapNotNull { it.signal })
    }

    @Test
    fun `зависание через конец тренировки даёт только один финальный сигнал`() {
        val ticks = simulate(workout, 250, 60_000)

        assertEquals(listOf(Signal.FINISH), ticks.mapNotNull { it.signal })
        assertEquals(1, ticks.count { it.finished })
        assertTrue(ticks.last().finished)
    }

    @Test
    fun `шаг внутри тренировки публикует позицию и прогресс`() {
        val tick = tickAt(workout, 12_500, previousIndex = 0)

        assertEquals(
            WorkoutState.Active(
                position = Position(index = 1, isRun = false, round = 1, remainingMs = 7_500),
                rounds = 2,
                progress = 12_500f / 30_000,
            ),
            tick.state,
        )
        assertEquals(Signal.INTERVAL, tick.signal)
        assertFalse(tick.finished)
    }

    @Test
    fun `финал показывает последний отрезок с нулевым остатком`() {
        // Предыдущий шаг цикла пришёлся на отрезок шага: запоздавший финал всё равно показывает последний бег
        val tick = tickAt(workout, 45_000, previousIndex = 1)

        assertEquals(
            WorkoutState.Active(
                position = Position(index = 2, isRun = true, round = 2, remainingMs = 0),
                rounds = 2,
                progress = 1f,
            ),
            tick.state,
        )
        assertEquals(Signal.FINISH, tick.signal)
        assertTrue(tick.finished)
    }

    @Test
    fun `при одном повторе звучит только финальный сигнал и показан бег с нулём`() {
        val ticks = simulate(Workout(runSec = 3, walkSec = 2, rounds = 1), 250)

        assertEquals(listOf(Signal.COUNTDOWN, Signal.COUNTDOWN, Signal.FINISH), ticks.mapNotNull { it.signal })
        assertEquals(
            Position(index = 0, isRun = true, round = 1, remainingMs = 0),
            ticks.last().state.position,
        )
        assertEquals(0.5f, ticks[6].state.progress, 0f)
        assertEquals(1f, ticks.last().state.progress, 0f)
    }

    @Test
    fun `один повтор без шага даёт только финальный сигнал`() {
        val ticks = simulate(Workout(runSec = 3, walkSec = 0, rounds = 1), 250)

        assertEquals(listOf(Signal.COUNTDOWN, Signal.COUNTDOWN, Signal.FINISH), ticks.mapNotNull { it.signal })
        assertTrue(ticks.all { it.state.position.isRun })
        assertEquals(
            Position(index = 0, isRun = true, round = 1, remainingMs = 0),
            ticks.last().state.position,
        )
    }

    @Test
    fun `первый шаг уже после конца тренировки сразу завершает её`() {
        val tick = tickAt(workout, 50_000, previousIndex = null)

        assertEquals(2, tick.state.position.index)
        assertEquals(Signal.FINISH, tick.signal)
        assertTrue(tick.finished)
    }

    @Test
    fun `признак сбоя звука доходит до состояния`() {
        assertFalse(tickAt(workout, 0, null).state.soundFailed)
        assertTrue(tickAt(workout, 0, null, soundFailed = true).state.soundFailed)
        assertTrue(tickAt(workout, 30_000, 2, soundFailed = true).state.soundFailed)
    }

    @Test
    fun `нулевая громкость доходит до состояния`() {
        assertFalse(tickAt(workout, 0, null).state.soundMuted)
        assertFalse(tickAt(workout, 0, null, soundFailed = true).state.soundMuted)
        assertTrue(tickAt(workout, 0, null, soundMuted = true).state.soundMuted)
        assertTrue(tickAt(workout, 30_000, 2, soundMuted = true).state.soundMuted)
    }

    @Test
    fun `смена громкости между шагами не даёт лишнего сигнала`() {
        val muted = tickAt(workout, 2_000, previousIndex = 0, soundMuted = true)
        val unmuted = tickAt(workout, 2_250, previousIndex = 0, soundMuted = false)

        assertTrue(muted.state.soundMuted)
        assertFalse(unmuted.state.soundMuted)
        assertNull(muted.signal)
        assertNull(unmuted.signal)
    }

    @Test
    fun `нулевая громкость не отменяет сигналы`() {
        // Сигнал подаётся всё равно: громкость могут прибавить в любой момент
        assertEquals(Signal.INTERVAL, tickAt(workout, 10_000, previousIndex = 0, soundMuted = true).signal)
        assertEquals(Signal.FINISH, tickAt(workout, 30_000, previousIndex = 2, soundMuted = true).signal)
    }

    @Test
    fun `признак паузы доходит до состояния`() {
        assertFalse(tickAt(workout, 5_000, 0).state.paused)
        assertTrue(tickAt(workout, 5_000, 0, paused = true).state.paused)
        assertTrue(tickAt(workout, 29_999, 2, paused = true).state.paused)
    }

    @Test
    fun `сигнал и конец не зависят от признака паузы`() {
        // Паузу делает замершее время, а не флаг: он нужен только экрану и уведомлению
        for ((elapsed, previous) in listOf(9_900L to 0, 10_100L to 0, 30_000L to 2)) {
            val running = tickAt(workout, elapsed, previous)
            val paused = tickAt(workout, elapsed, previous, paused = true)

            assertEquals("$elapsed", running.signal, paused.signal)
            assertEquals("$elapsed", running.finished, paused.finished)
            assertEquals("$elapsed", running.state.position, paused.state.position)
        }
    }

    /**
     * Повторяет цикл сервиса: шаг каждые [TICK_MS], первый через 100 мс после старта, команды
     * паузы применяются к часам в свой момент между шагами. Возвращает моменты и сигналы.
     */
    private fun simulate(pauseAt: Long, resumeAt: Long): List<Pair<Long, Signal>> {
        val clock = WorkoutClock(workout.totalMs, startedAt = 0)
        val signals = mutableListOf<Pair<Long, Signal>>()
        var previousIndex: Int? = null
        var paused = false
        var resumed = false
        var now = 100L
        while (true) {
            if (!paused && pauseAt <= now) clock.pause(pauseAt).also { paused = true }
            if (!resumed && resumeAt <= now) clock.resume(resumeAt).also { resumed = true }
            val tick = tickAt(workout, clock.elapsedAt(now), previousIndex, paused = clock.isPaused)
            tick.signal?.let { signals += now to it }
            if (tick.finished) return signals
            previousIndex = tick.state.position.index
            now += TICK_MS
        }
    }

    @Test
    fun `цикл с паузой внутри отрезка не подаёт сигналов на паузе`() {
        val signals = simulate(pauseAt = 9_000, resumeAt = 20_000)

        assertEquals(listOf(Signal.INTERVAL, Signal.INTERVAL, Signal.FINISH), signals.map { it.second })
        assertTrue(signals.all { it.first > 20_000 })
        // До границы оставалась 1 с, она прошла через 1 с после продолжения, на ближайшем шаге
        assertEquals(21_100L, signals.first().first)
    }

    @Test
    fun `цикл с паузой сразу после границы подаёт сигнал один раз`() {
        // Граница 10 000 пройдена до паузы, но после последнего шага 9 850
        val signals = simulate(pauseAt = 10_050, resumeAt = 20_000)

        assertEquals(listOf(Signal.INTERVAL, Signal.INTERVAL, Signal.FINISH), signals.map { it.second })
        assertEquals(10_100L, signals[0].first)
        assertTrue(signals.drop(1).all { it.first > 20_000 })
    }

    @Test
    fun `граница, пройденная до паузы, даёт обычный сигнал на паузе`() {
        val tick = tickAt(workout, 10_100, previousIndex = 0, paused = true)

        assertEquals(Signal.INTERVAL, tick.signal)
        assertEquals(1, tick.state.position.index)
        assertTrue(tick.state.paused)
    }
}
