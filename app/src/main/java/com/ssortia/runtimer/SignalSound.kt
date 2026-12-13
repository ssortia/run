package com.ssortia.runtimer

const val SAMPLE_RATE_HZ = 44_100

// Звук выходит из динамика с задержкой: release() или возврат фокуса без запаса обрежут конец сигнала
const val FINISH_TAIL_MS = 300L

// Система приглушает музыку не сразу после запроса фокуса, а плавно. Поэтому фокус берётся
// заранее, и к моменту сигнала музыка уже тише
const val DUCK_AHEAD_MS = 1_000L

const val DEFAULT_DUCK_MUSIC = true

// Длительности звуков из res/raw: по ним держится фокус и ждёт финал, а сами файлы читаются
// только с Android API. SignalFilesTest сверяет константы с файлами
const val COUNTDOWN_SOUND_MS = 950L
const val START_SOUND_MS = 1220L
const val INTERVAL_SOUND_MS = 370L
const val FINISH_SOUND_MS = 1240L

/** Время до ближайшей отметки-сигнала: промежуточной, границы отрезка или финального отсчёта. */
fun msToNextWorkoutSignal(workout: Workout, elapsedMs: Long, splitIntervalSec: Int): Long? {
    val position = workout.at(elapsedMs) ?: return null
    val remainingWorkoutMs = workout.totalMs - elapsedMs
    val isFinalRun = position.isRun && position.index == (workout.rounds - 1) * 2
    if (isFinalRun && remainingWorkoutMs <= 3_000L) {
        return msToNextCountdownSignal(remainingWorkoutMs)
    }
    if (!position.isRun) return position.remainingMs
    if (splitIntervalSec <= 0) return position.remainingMs
    val durationMs = (if (position.isRun) workout.runSec else workout.walkSec) * 1_000L
    val intervalMs = splitIntervalSec * 1_000L
    val elapsedInSegment = durationMs - position.remainingMs
    val nextSplit = (elapsedInSegment / intervalMs + 1) * intervalMs
    return if (nextSplit <= durationMs - SPLIT_MIN_REMAINING_MS) {
        minOf(position.remainingMs, nextSplit - elapsedInSegment)
    } else position.remainingMs
}

/**
 * Пора ли приглушать музыку: до ближайшего сигнала осталось не больше [DUCK_AHEAD_MS].
 * На паузе время стоит, и музыка должна звучать в полную громкость. При выключенной [duckMusic]
 * всегда `false`; передавайте её именованным аргументом, рядом стоит булев [paused].
 */
fun shouldDuck(msToSignal: Long, duckMusic: Boolean, paused: Boolean = false): Boolean =
    duckMusic && !paused && msToSignal <= DUCK_AHEAD_MS

/**
 * Пора ли приглушать музыку сразу после продолжения: до конца отрезка, а с ним до сигнала,
 * осталось не больше [DUCK_AHEAD_MS]. Цикл сервиса проверил бы это только на следующем шаге.
 * После конца тренировки сигналов больше нет. При выключенной настройке [duckMusic] всегда `false`.
 */
fun shouldDuckAfterResume(
    workout: Workout,
    elapsedMs: Long,
    duckMusic: Boolean,
    splitIntervalSec: Int = DEFAULT_SPLIT_INTERVAL_SEC,
): Boolean =
    msToNextWorkoutSignal(workout, elapsedMs, splitIntervalSec)
        ?.let { shouldDuck(it, duckMusic = duckMusic) } ?: false

/** Длительность звука; `INTERVAL` и `FINISH` используют один WAV. */
fun soundDurationMs(signal: Signal): Long = when (signal) {
    Signal.COUNTDOWN -> COUNTDOWN_SOUND_MS
    Signal.START -> START_SOUND_MS
    Signal.SPLIT -> INTERVAL_SOUND_MS
    Signal.INTERVAL -> FINISH_SOUND_MS
    Signal.FINISH -> FINISH_SOUND_MS
}

/** Длительность сигнала с запасом [FINISH_TAIL_MS]. Столько `Beeper` держит аудиофокус. */
fun soundWithTailMs(signal: Signal): Long = soundDurationMs(signal) + FINISH_TAIL_MS
