package com.ssortia.runtimer

import android.Manifest
import android.app.UiModeManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ssortia.runtimer.ui.RunTimerTheme
import com.ssortia.runtimer.ui.WorkoutScreen
import com.ssortia.runtimer.ui.darkStatusIcons
import com.ssortia.runtimer.ui.isWorkoutFullscreen
import com.ssortia.runtimer.ui.rememberWorkoutSheetState
import com.ssortia.runtimer.ui.sheetCoversStatusBar

private const val TAG = "MainActivity"

// Подложка панели навигации с кнопками, те же значения, что по умолчанию у enableEdgeToEdge.
// Литералы, а не Color.argb(): вызов Android API при загрузке файла уронил бы его unit-тесты
private const val NAV_BAR_LIGHT_SCRIM = 0xE6FFFFFF.toInt()
private const val NAV_BAR_DARK_SCRIM = 0x801B1B1B.toInt()

/** Разрешение на уведомления существует с Android 13, на старых версиях запрашивать нечего. */
fun needsNotificationRequest(sdkInt: Int, granted: Boolean): Boolean =
    sdkInt >= Build.VERSION_CODES.TIRAMISU && !granted

/** Остановка при открытом запросе означает уход пользователя, если это не поворот телефона. */
fun abandonsPermissionRequest(pending: Boolean, changingConfigurations: Boolean): Boolean =
    pending && !changingConfigurations

class MainActivity : ComponentActivity() {
    private val store by lazy { SettingsStore(this) }
    // Один поток на activity: вызов в setContent создавал бы новый Flow при рекомпозиции
    private val runs by lazy { RunHistory.runs(applicationContext) }
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val powerManager by lazy { getSystemService(PowerManager::class.java) }

    // Пробный сигнал ползунка. Громкость задаётся только конструктором, поэтому на каждое
    // отпускание создаётся новый Beeper, а прежний отпускается
    private var previewBeeper: Beeper? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Между сигналами ничего не играет, и без этого кнопки меняли бы громкость звонка.
        // Поток тот же, что в isMediaMuted(): канал сигналов следует громкости медиа
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge()
        setContent {
            val state by WorkoutService.state.collectAsStateWithLifecycle()
            // Пробная дорожка не должна жить всю тренировку, хотя вкладки и ползунок громкости
            // остаются доступны. Отпускается по уходу из Idle, а не по «Старт»: пока сервис не
            // опубликовал отсчёт, ползунок ещё можно отпустить
            val idle = state is WorkoutState.Idle
            LaunchedEffect(idle) {
                if (!idle) releasePreview()
            }
            // Развёрнутость и смещение экрана тренировки поверх вкладок. Хранятся здесь, а не в
            // WorkoutScreen: по ним выбираются системные панели, и источник должен быть один.
            // Экземпляр без сохранённого состояния (например, после выхода «Назад») во время
            // тренировки открывается с развёрнутым экраном, восстановленный — каким его оставили
            val sheet = rememberWorkoutSheetState(initialExpanded = state !is WorkoutState.Idle)
            // Панель навигации внизу закрыта слоем, пока он развёрнут, а строка состояния сверху
            // только когда слой доехал до верха: пока он выезжает, сворачивается или его тянут
            // пальцем, сверху видна вкладка. derivedStateOf: смещение меняется каждый кадр
            val fullscreen = isWorkoutFullscreen(state, sheet.expanded)
            val statusBarPx = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
            val layerUnderStatusBar by remember(sheet, statusBarPx) {
                derivedStateOf { sheetCoversStatusBar(sheet.expanded, sheet.offsetPx, statusBarPx) }
            }
            // Второй запрос при открытом диалоге система отклоняет сразу, и тренировка
            // запустилась бы за диалогом. Флаг переживает поворот вместе с самим запросом
            var permissionPending by rememberSaveable { mutableStateOf(false) }
            // Уход фиксируется в момент ухода: ответ приходит при возвращении, когда activity
            // снова запущена, а отмена выглядит как отказ, поэтому в обработчике их не отличить
            var requestAbandoned by rememberSaveable { mutableStateOf(false) }
            LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
                if (abandonsPermissionRequest(permissionPending, isChangingConfigurations)) {
                    requestAbandoned = true
                }
            }
            // Признак неточный: белый список Doze лишь косвенно говорит о разрешённой работе в фоне.
            // Начальное значение читается сразу, иначе предупреждение мигнуло бы при первом показе.
            // Перечитывается на ON_RESUME: переключатель включают в системных настройках
            // и возвращаются кнопкой «Назад»
            var ignoringBatteryOptimizations by remember {
                mutableStateOf(readIgnoringBatteryOptimizations())
            }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                ignoringBatteryOptimizations = readIgnoringBatteryOptimizations()
            }
            // Вне WorkoutScreen: запрос должен пережить смену экрана и поворот телефона.
            // Результат не важен: без разрешения таймер работает, просто уведомления не видно
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {
                val abandoned = requestAbandoned
                permissionPending = false
                requestAbandoned = false
                // Если пользователь ушёл от запроса, «Старт» нажимается заново
                if (!abandoned) startWorkout()
            }

            // Выбор темы живёт здесь, а не в экране настроек: он применяется ко всему интерфейсу сразу.
            // Признак тёмной темы считается только здесь, экраны берут его из LocalDarkTheme
            var themeMode by remember { mutableStateOf(store.loadThemeMode()) }
            val darkTheme = isDarkTheme(themeMode, isSystemInDarkTheme())
            // Фон окна виден до первого кадра и за клавиатурой. Тема окна знает только о системной
            // теме, поэтому при выбранной вручную фон задаётся явно
            LaunchedEffect(darkTheme) {
                window.setBackgroundDrawableResource(
                    if (darkTheme) R.color.window_background_dark else R.color.window_background_light,
                )
            }

            // Значки следуют за цветом экрана: тёмный фон шага бывает и в светлой теме
            val darkIcons = darkStatusIcons(state, darkTheme, isWorkoutFullscreen(state, layerUnderStatusBar))
            LaunchedEffect(darkIcons, darkTheme, fullscreen) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkIcons) {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    },
                    navigationBarStyle = when {
                        // На вкладках, в том числе во время тренировки, под системной панелью лежит
                        // фон NavigationBar, подложка кнопок сделала бы полосу двухцветной. Стиль
                        // light/dark, а не auto, ещё и выключает принудительный контраст API 29+,
                        // который рисует ту же подложку сам
                        !fullscreen && darkTheme -> SystemBarStyle.dark(Color.TRANSPARENT)
                        !fullscreen -> SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        // На экране отсчёта и тренировки во весь экран фон цветной, а значки панели
                        // следуют за темой, поэтому подложка остаётся: как по умолчанию в
                        // enableEdgeToEdge, но по выбранной теме, а не по системной
                        else -> SystemBarStyle.auto(NAV_BAR_LIGHT_SCRIM, NAV_BAR_DARK_SCRIM) { darkTheme }
                    },
                )
            }

            RunTimerTheme(darkTheme = darkTheme) {
                WorkoutScreen(
                    state = state,
                    sheet = sheet,
                    loadSettings = store::load,
                    loadVolume = store::loadSignalVolume,
                    loadVibration = store::loadVibration,
                    loadDuckMusic = store::loadDuckMusic,
                    loadStartDelay = store::loadStartDelaySec,
                    loadSplitInterval = store::loadSplitIntervalSec,
                    runs = runs,
                    showBackgroundWarning = !ignoringBatteryOptimizations,
                    onStart = { settings ->
                        store.save(settings)
                        when {
                            !needsNotificationRequest(Build.VERSION.SDK_INT, notificationsGranted()) ->
                                startWorkout()

                            !permissionPending -> {
                                permissionPending = true
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    },
                    onVolumeChange = ::saveVolumeAndPreview,
                    onVibrationChange = store::saveVibration,
                    onDuckMusicChange = store::saveDuckMusic,
                    onStartDelayChange = store::saveStartDelaySec,
                    onSplitIntervalChange = store::saveSplitIntervalSec,
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        store.saveThemeMode(mode)
                        themeMode = mode
                        applyApplicationNightMode(mode)
                    },
                    onDeleteRun = { id -> RunHistory.delete(applicationContext, id) },
                    onOpenAppDetails = ::openAppDetails,
                    onStop = { stopService(Intent(this, WorkoutService::class.java)) },
                    onPause = { sendCommand(WorkoutService.pauseIntent(this)) },
                    onResume = { sendCommand(WorkoutService.resumeIntent(this)) },
                )
            }
        }
    }

    override fun onStop() {
        releasePreview()
        super.onStop()
    }

    private fun saveVolumeAndPreview(percent: Int) {
        store.saveSignalVolume(percent)
        releasePreview()
        // Во время тренировки пробный сигнал звучал бы поверх сигналов сервиса и спорил бы с его
        // аудиофокусом, а громкость всё равно применится только к следующей тренировке
        if (WorkoutService.state.value !is WorkoutState.Idle) return
        // На нуле звука нет намеренно: ни пробного сигнала, ни напоминания о громкости медиа
        if (!isSoundOn(percent)) return
        // Иначе пробный сигнал молча не слышен, и ползунок выглядит сломанным
        if (audioManager.isMediaMuted()) {
            Toast.makeText(this, R.string.warning_muted, Toast.LENGTH_SHORT).show()
        }
        // Пробный сигнал остаётся одиночным, как промежуточный сигнал
        val beeper = Beeper(audioManager, resources, percent, store.loadDuckMusic(), setOf(Signal.SPLIT))
        if (!beeper.isReady) Log.w(TAG, "Пробный сигнал не подготовлен")
        beeper.play(Signal.SPLIT)
        previewBeeper = beeper
    }

    /**
     * На API 31+ система запоминает выбор сама и применяет его к окну и заставке ещё до старта
     * процесса, иначе при запуске мелькнул бы фон системной темы. Activity объявляет
     * `configChanges="uiMode"`, поэтому смена режима её не пересоздаёт: пересоздание давало чёрный
     * кадр. Compose перерисуется по новой конфигурации, а фон окна и системные панели задаются по
     * выбранной теме в setContent. На старых версиях такого вызова нет, и тему применяет только Compose.
     */
    private fun applyApplicationNightMode(mode: ThemeMode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        getSystemService(UiModeManager::class.java)?.setApplicationNightMode(mode.toApplicationNightMode())
    }

    private fun releasePreview() {
        previewBeeper?.release()
        previewBeeper = null
    }

    /** Команда паузы или продолжения. Сервис уже на переднем плане, поэтому хватает startService(). */
    private fun sendCommand(intent: Intent) {
        try {
            startService(intent)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Система не приняла команду сервису", e)
        }
    }

    private fun readIgnoringBatteryOptimizations(): Boolean =
        powerManager.isIgnoringBatteryOptimizations(packageName)

    /** Страница приложения в системных настройках: на realme там «Использование батареи». */
    private fun openAppDetails() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            // На урезанной прошивке страницы может не быть
            Log.w(TAG, "Страница приложения в настройках не найдена", e)
        }
    }

    private fun notificationsGranted(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Настройки берутся из хранилища, а не из замыкания: при повороте во время запроса разрешения
     * activity создаётся заново, и ответ приходит уже в новый экземпляр.
     */
    private fun startWorkout() {
        val settings = store.load()
        if (settings.validate() != null) return
        try {
            startForegroundService(
                WorkoutService.startIntent(this, settings.toWorkout()),
            )
        } catch (e: IllegalStateException) {
            // В том числе ForegroundServiceStartNotAllowedException на API 31+: форма остаётся
            // на экране, и «Старт» можно нажать снова
            Log.w(TAG, "Система не разрешила запустить сервис", e)
        }
    }
}
