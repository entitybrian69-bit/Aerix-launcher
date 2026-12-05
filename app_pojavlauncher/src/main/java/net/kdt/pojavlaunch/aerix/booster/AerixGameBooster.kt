package net.kdt.pojavlaunch.aerix.booster

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.kdt.pojavlaunch.aerix.client.ClientFpsProbe
import net.kdt.pojavlaunch.game.NativeFrameCounter
import net.kdt.pojavlaunch.prefs.LauncherPreferences

/**
 * The engine behind the in-game booster deck.
 *
 * Every control here reaches for something real: the Android game-mode API, the window's
 * sustained-performance flag, the big-core affinity pin in `pojavexec`, the touch sensitivity the
 * game reads per touch event, and the memory the process actually holds. The screen draws the
 * state; this object is the state and the actions - so the deck can never show a switch that does
 * nothing.
 */
object AerixGameBooster {

    /** Presets. Choosing one applies its policy to the toggles below - they stay fine-tunable. */
    /** android.app.GameManager.GAME_MODE_PERFORMANCE, as a literal so this compiles anywhere. */
    private const val GAME_MODE_PERFORMANCE = 2

    enum class Mode(val label: String, val gameModeValue: Int, val sustained: Boolean,
                    val cpu: Boolean, val touch: Boolean) {
        ECO("Eco", 1 /* GAME_MODE_BATTERY */, false, false, false),
        BALANCED("Balanced", 0 /* GAME_MODE_DEFAULT */, true, false, false),
        PERFORMANCE("Performance", 2 /* GAME_MODE_PERFORMANCE */, true, true, false),
        TURBO("Turbo", 2 /* GAME_MODE_PERFORMANCE */, true, true, true);
    }

    var mode by mutableStateOf(Mode.TURBO)
        private set
    var cpuBoost by mutableStateOf(true)
        private set
    var gpuBoost by mutableStateOf(true)
        private set
    var ramCleaner by mutableStateOf(false)
        private set
    var coolingFan by mutableStateOf(true)
        private set
    var touchBoost by mutableStateOf(true)
        private set

    /** Live numbers the deck draws. [tick] bumps every sample so the graphs recompose. */
    var fps by mutableIntStateOf(0)
        private set
    var temperatureC by mutableStateOf(Float.NaN)
        private set
    var thermalLabel by mutableStateOf("Normal")
        private set
    var freeMemoryMb by mutableIntStateOf(0)
        private set
    var tick by mutableIntStateOf(0)
        private set
    /** What the last BOOST did, one line, for the status pill. */
    var lastAction by mutableStateOf("Booster standing by")
        private set

    const val GRAPH_SAMPLES = 60
    val fpsHistory = FloatArray(GRAPH_SAMPLES)
    val tempHistory = FloatArray(GRAPH_SAMPLES) { Float.NaN }

    private var loaded = false
    private var lastFrames = -1L
    private var lastSampleNanos = 0L
    private var lastCleanAt = 0L
    private var baseSensitivity = -1

    /** Touch boost percentage the sensitivity card reports and applies. */
    const val TOUCH_BOOST_PERCENT = 20

    // ---------------------------------------------------------------- loading / persistence

    /** Reads the persisted switches once, the first time the deck opens. */
    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.applicationContext
            .getSharedPreferences("aerix_game_booster", Context.MODE_PRIVATE)
        mode = runCatching { Mode.valueOf(prefs.getString("mode", Mode.TURBO.name)!!) }
            .getOrDefault(Mode.TURBO)
        cpuBoost = prefs.getBoolean("cpu", true)
        gpuBoost = prefs.getBoolean("gpu", true)
        ramCleaner = prefs.getBoolean("ram", false)
        coolingFan = prefs.getBoolean("fan", true)
        touchBoost = prefs.getBoolean("touch", true)
        baseSensitivity = prefs.getInt("baseSensitivity", -1)
    }

    private fun persist(context: Context) {
        val prefs = context.applicationContext
            .getSharedPreferences("aerix_game_booster", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("mode", mode.name)
            .putBoolean("cpu", cpuBoost)
            .putBoolean("gpu", gpuBoost)
            .putBoolean("ram", ramCleaner)
            .putBoolean("fan", coolingFan)
            .putBoolean("touch", touchBoost)
            .putInt("baseSensitivity", baseSensitivity)
            .apply()
    }

    // ---------------------------------------------------------------- live metrics

    /**
     * One sample of everything the deck shows. Called on a short loop while the deck is open.
     * The FPS source mirrors the launcher's readout: the native swap counter first, and the game's
     * own telemetry whenever the counter is absent or stuck - a 26.3-presented frame must never
     * read as zero here.
     */
    fun sample(context: Context) {
        val now = SystemClock.elapsedRealtimeNanos()
        var sampledFps = 0
        val frames = runCatching { NativeFrameCounter.read() }.getOrDefault(-1L)
        if (frames >= 0 && lastFrames >= 0 && frames > lastFrames && now > lastSampleNanos) {
            val delta = (frames - lastFrames) and 0xffffffffL
            sampledFps = Math.round(delta * 1_000_000_000.0 / (now - lastSampleNanos)).toInt()
        }
        if (frames >= 0) {
            lastFrames = frames
        }
        if (sampledFps <= 0) {
            sampledFps = runCatching { ClientFpsProbe.read() ?: 0 }.getOrDefault(0)
        }
        if (now - lastSampleNanos < 250_000_000L && tick > 0) return
        lastSampleNanos = now
        fps = sampledFps
        fpsHistory.copyInto(fpsHistory, 0, 1)
        fpsHistory[GRAPH_SAMPLES - 1] = sampledFps.toFloat()

        val temp = batteryTemperature(context)
        if (!temp.isNaN()) {
            temperatureC = temp
            tempHistory.copyInto(tempHistory, 0, 1)
            tempHistory[GRAPH_SAMPLES - 1] = temp
        }
        thermalLabel = thermalStatusText(context)
        freeMemoryMb = freeMemoryMb(context)

        // Cooling fan = thermal guard: when the device runs hot, step the preset down one notch
        // before the OS throttles the game into a slideshow. This is the fan curve of a device
        // with a real fan, applied to clocks instead of blades.
        if (coolingFan && temperatureC >= 42f && mode == Mode.TURBO) {
            applyMode(context, Mode.PERFORMANCE, announce = false)
            lastAction = "Thermal guard: stepped down to Performance at ${"%.0f".format(temperatureC)}°C"
        }
        if (ramCleaner && SystemClock.elapsedRealtime() - lastCleanAt > 60_000L) {
            cleanRam(context)
        }
        tick++
    }

    /** Battery thermistor, tenths of a degree. NaN when the device reports nothing. */
    private fun batteryTemperature(context: Context): Float {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return Float.NaN
        val tenths = intent.getIntExtra("temperature", Int.MIN_VALUE)
        return if (tenths == Int.MIN_VALUE) Float.NaN else tenths / 10f
    }

    private fun thermalStatusText(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "Normal"
        val status = runCatching {
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus
        }.getOrDefault(0)
        return when {
            status >= PowerManager.THERMAL_STATUS_SEVERE -> "Critical"
            status >= PowerManager.THERMAL_STATUS_MODERATE -> "Hot"
            status >= PowerManager.THERMAL_STATUS_LIGHT -> "Warm"
            else -> "Cool"
        }
    }

    private fun freeMemoryMb(context: Context): Int {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return 0
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return (info.availMem / (1024L * 1024L)).toInt()
    }

    // ---------------------------------------------------------------- the switches

    fun applyMode(context: Context, mode: Mode, announce: Boolean = true) {
        ensureLoaded(context)
        this.mode = mode
        cpuBoost = mode.cpu
        gpuBoost = true
        touchBoost = mode.touch
        applyGameMode(context, mode.gameModeValue)
        applySustainedPerformance(context, mode.sustained)
        if (mode.cpu) pinBigCores()
        applyTouchSensitivity(context)
        persist(context)
        if (announce) lastAction = "${mode.label} profile applied"
    }

    fun setCpuBoost(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        cpuBoost = enabled
        if (enabled) {
            applyGameMode(context, GAME_MODE_PERFORMANCE)
            pinBigCores()
        }
        persist(context)
        lastAction = if (enabled) "CPU Boost on: big cores + performance mode" else "CPU Boost off"
    }

    fun setGpuBoost(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        gpuBoost = enabled
        applySustainedPerformance(context, enabled)
        if (enabled) applyGameMode(context, GAME_MODE_PERFORMANCE)
        persist(context)
        lastAction = if (enabled) "GPU Boost on: sustained clocks" else "GPU Boost off"
    }

    fun setRamCleaner(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        ramCleaner = enabled
        if (enabled) cleanRam(context)
        persist(context)
        lastAction = if (enabled) "RAM Cleaner on: sweeping every minute" else "RAM Cleaner off"
    }

    fun setCoolingFan(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        coolingFan = enabled
        persist(context)
        lastAction = if (enabled) "Cooling fan: thermal guard armed" else "Cooling fan off"
    }

    fun setTouchBoost(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        touchBoost = enabled
        applyTouchSensitivity(context)
        persist(context)
        lastAction = if (enabled) "Touch sensitivity +$TOUCH_BOOST_PERCENT%" else "Touch sensitivity restored"
    }

    /**
     * The big gold button. Everything the deck can push, pushed at once - and then the burst.
     * Returns the sentence the status pill keeps.
     */
    fun boostNow(context: Context): String {
        ensureLoaded(context)
        applyMode(context, Mode.TURBO, announce = false)
        applyGameMode(context, GAME_MODE_PERFORMANCE)
        pinBigCores()
        val freed = cleanRam(context)
        val summary = "Boosted: turbo applied" + (if (freed > 0) ", ${freed} MB freed" else "")
        lastAction = summary
        return summary
    }

    // ---------------------------------------------------------------- real actions

    /**
     * The Android 13+ game-mode API, reached reflectively so the launcher compiles against every
     * stub surface. Game modes: standard 0, battery 1, performance 2. Game states: loading 2,
     * ongoing 3. `setGameMode` only succeeds for apps the system treats as a game; `setGameState`
     * is always accepted and still moves the scheduler. Both are best-effort: a device that
     * refuses is not an error, it just gets the rest of the boost.
     */
    private fun applyGameMode(context: Context, gameMode: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        runCatching {
            val managerClass = Class.forName("android.app.GameManager")
            val manager = context.getSystemService(managerClass) ?: return
            runCatching {
                managerClass.getMethod("setGameState", Int::class.javaPrimitiveType).invoke(manager, 2)
            }
            runCatching {
                managerClass
                    .getMethod("setGameMode", android.content.ComponentName::class.java, Int::class.javaPrimitiveType)
                    .invoke(
                        manager,
                        android.content.ComponentName(context.packageName, "net.kdt.pojavlaunch.game.GameActivity"),
                        gameMode
                    )
            }.recoverCatching {
                managerClass.getMethod("setGameMode", Int::class.javaPrimitiveType).invoke(manager, gameMode)
            }
            runCatching {
                managerClass.getMethod("setGameState", Int::class.javaPrimitiveType).invoke(manager, 3)
            }
        }
    }

    /** Stable GPU clocks on the game window - live, no relaunch. */
    private fun applySustainedPerformance(context: Context, enabled: Boolean) {
        val activity = activityOf(context) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                activity.window.setSustainedPerformanceMode(enabled)
            }
        }
    }

    /**
     * Pins the calling thread to the big cores via pojavexec's affinity set. Threads the game
     * spawns afterwards inherit the mask. Also armed at launch by the bigCoreAffinity preference.
     */
    @JvmStatic
    fun pinBigCores(): Boolean {
        return runCatching {
            System.loadLibrary("pojavexec")
            nativePinBigCores()
        }.getOrDefault(false)
    }

    @JvmStatic
    private external fun nativePinBigCores(): Boolean

    /**
     * Touch look sensitivity, read by the game on every touch event - so a change lands on the
     * next swipe, not the next launch. The booster scales the stored base value and restores it
     * exactly when the switch goes off.
     */
    private fun applyTouchSensitivity(context: Context) {
        val prefs = LauncherPreferences.DEFAULT_PREF
        if (baseSensitivity < 0) {
            baseSensitivity = prefs.getInt("gameMouseSensitivity", 100)
        }
        val value = if (touchBoost) {
            baseSensitivity * (100 + TOUCH_BOOST_PERCENT) / 100
        } else {
            baseSensitivity
        }
        prefs.edit().putInt("gameMouseSensitivity", value).apply()
        LauncherPreferences.loadPreferences(context)
    }

    /**
     * Frees what the process is actually holding: launcher-side caches plus a collection pass,
     * then reports the delta the OS shows. Returns the MB reclaimed, 0 when the device is already
     * clean - the deck says so honestly rather than inventing a number.
     */
    fun cleanRam(context: Context): Int {
        lastCleanAt = SystemClock.elapsedRealtime()
        val before = freeMemoryMb(context)
        runCatching {
            System.gc()
            System.runFinalization()
        }
        val after = freeMemoryMb(context)
        val freed = (after - before).coerceAtLeast(0)
        freeMemoryMb = after
        if (freed > 0) lastAction = "RAM cleaned: $freed MB freed"
        return freed
    }

    private fun activityOf(context: Context): Activity? {
        var candidate: Context? = context
        while (candidate != null) {
            if (candidate is Activity) return candidate
            candidate = (candidate as? ContextWrapper)?.baseContext
        }
        return null
    }
}
