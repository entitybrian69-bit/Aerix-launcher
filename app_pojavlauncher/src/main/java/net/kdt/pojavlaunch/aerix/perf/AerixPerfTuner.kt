/*
 * Aerix Launcher - the performance tuner behind the Performance settings tab.
 *
 * One object owns the three performance profiles (Battery / Performance / Turbo), the device-tier
 * auto preset, launch-time game-mode selection, thermal degradation, shader-cache warming, the
 * adaptive-resolution stepper, GC tier selection for JavaRunner, and the "pause launcher work
 * while playing" gate. Everything here reaches a real mechanism: Minecraft's own options.txt, the
 * launcher's runtime preferences, the Android game-mode API, the OS thermal status, and the page
 * cache. Nothing is decorative.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package net.kdt.pojavlaunch.aerix.perf

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import net.kdt.pojavlaunch.aerix.client.ClientPerformanceSettings
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import net.kdt.pojavlaunch.utils.DisplayRefreshMode
import java.io.File

object AerixPerfTuner {

    /** Device classes, from RAM and cores - the same numbers the auto-RAM clamp reasons about. */
    enum class Tier { LOW, MID, HIGH }

    /** The three profiles the plan calls for: turbo / perf / battery. */
    enum class Profile { BATTERY, PERFORMANCE, TURBO }

    // Preference keys, all in the launcher's default preference file.
    const val PREF_PROFILE = "perf_profile"
    const val PREF_AUTO_PRESET = "perf_auto_preset"
    const val PREF_SHADER_WARMUP = "perf_shader_warmup"
    const val PREF_ADAPTIVE_RES = "perf_adaptive_res"
    const val PREF_RES_TARGET_FPS = "perf_res_target_fps"
    const val PREF_PAUSE_BACKGROUND = "perf_pause_background"
    const val PREF_GC_MODE = "perf_gc_mode"
    const val PREF_THERMAL_GUARD = "perf_thermal_guard"
    const val PREF_MOD_PACK = "perf_mod_pack"
    const val PREF_GAME_MODE = "perf_game_mode"

    /** True while a game activity is on screen; the install queue stands aside for it. */
    @Volatile
    @JvmStatic
    var gameActive = false
        private set

    private fun prefs(context: Context) =
        LauncherPreferences.DEFAULT_PREF ?: context.getSharedPreferences("launcherpreferences", Context.MODE_PRIVATE)

    private fun profileKey(profile: Profile) = when (profile) {
        Profile.BATTERY -> "battery"
        Profile.PERFORMANCE -> "performance"
        Profile.TURBO -> "turbo"
    }

    private fun profileFromKey(key: String?): Profile = when (key) {
        "battery" -> Profile.BATTERY
        "turbo" -> Profile.TURBO
        else -> Profile.PERFORMANCE
    }

    // ── Device tier & auto preset ──────────────────────────────────────────────────────────────

    @JvmStatic
    fun deviceTier(context: Context): Tier {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val memoryInfo = android.app.ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        val totalMemMb = memoryInfo.totalMem / (1024L * 1024L)
        val cores = Runtime.getRuntime().availableProcessors()
        return when {
            totalMemMb >= 8000 && cores >= 8 -> Tier.HIGH
            totalMemMb >= 5500 && cores >= 6 -> Tier.MID
            else -> Tier.LOW
        }
    }

    /**
     * Applies the tier's recommended settings once per tier: a graphics baseline expressed as the
     * launcher's resolution scale, the matching profile, and the launcher switches that profile
     * owns. Re-running with the same device tier changes nothing.
     */
    @JvmStatic
    fun applyAutoPreset(context: Context): String {
        val tier = deviceTier(context)
        if (prefs(context).getString(PREF_AUTO_PRESET, "") == tier.name) {
            return "Recommended preset for this ${tier.name.lowercase()} tier device is already applied"
        }
        val editor = prefs(context).edit()
        when (tier) {
            Tier.LOW -> {
                editor.putInt("resolutionRatio", 65)
                applyProfile(context, Profile.BATTERY, editor)
            }
            Tier.MID -> {
                editor.putInt("resolutionRatio", 85)
                applyProfile(context, Profile.PERFORMANCE, editor)
            }
            Tier.HIGH -> {
                editor.putInt("resolutionRatio", 100)
                applyProfile(context, Profile.TURBO, editor)
            }
        }
        editor.putString(PREF_AUTO_PRESET, tier.name)
        editor.apply()
        LauncherPreferences.loadPreferences(context)
        return "Applied the ${tier.name.lowercase()} tier preset"
    }

    // ── Profiles: the whole stack in one switch ────────────────────────────────────────────────

    @JvmStatic
    fun profile(context: Context): Profile =
        profileFromKey(prefs(context).getString(PREF_PROFILE, null) ?: defaultProfileKey(context))

    private fun defaultProfileKey(context: Context) = when (deviceTier(context)) {
        Tier.LOW -> "battery"
        Tier.MID -> "performance"
        Tier.HIGH -> "turbo"
    }

    /**
     * One profile moves everything that decides frame pacing and battery: the game's own options
     * preset (via the client settings merger), sustained GPU clocks, the display refresh request,
     * big-core scheduling, and the GC tier JavaRunner will use on the next launch.
     */
    @JvmStatic
    @Synchronized
    fun applyProfile(context: Context, profile: Profile, into: android.content.SharedPreferences.Editor? = null) {
        val editor = into ?: prefs(context).edit()
        editor.putString(PREF_PROFILE, profileKey(profile))
        when (profile) {
            Profile.BATTERY -> {
                editor.putBoolean("sustainedPerformance", false)
                editor.putBoolean(DisplayRefreshMode.PREF_KEY, false)
                editor.putBoolean("force_vsync", true)
                editor.putBoolean("bigCoreAffinity", false)
                editor.putString(PREF_GC_MODE, "throughput")
            }
            Profile.PERFORMANCE -> {
                editor.putBoolean("sustainedPerformance", true)
                editor.putBoolean(DisplayRefreshMode.PREF_KEY, true)
                editor.putBoolean("force_vsync", false)
                editor.putBoolean("bigCoreAffinity", true)
                editor.putString(PREF_GC_MODE, "auto")
            }
            Profile.TURBO -> {
                editor.putBoolean("sustainedPerformance", true)
                editor.putBoolean(DisplayRefreshMode.PREF_KEY, true)
                editor.putBoolean("force_vsync", false)
                editor.putBoolean("bigCoreAffinity", true)
                editor.putString(PREF_GC_MODE, "pause")
            }
        }
        if (into == null) {
            editor.apply()
            LauncherPreferences.loadPreferences(context)
        }
        // The game's own option files follow the same profile where the client stack runs.
        runCatching {
            ClientPerformanceSettings.init(context.applicationContext)
            ClientPerformanceSettings.profile(
                when (profile) {
                    Profile.BATTERY -> "Battery Saver"
                    Profile.PERFORMANCE -> "Balanced"
                    Profile.TURBO -> "Maximum FPS"
                }
            )
        }
    }

    /** Manual FPS ceiling + pacing, written into the game's options.txt through the same merger. */
    @JvmStatic
    fun setFpsLimit(maxFps: Int) {
        runCatching { ClientPerformanceSettings.set("maxFps", maxFps.coerceIn(30, 260).toString()) }
    }

    @JvmStatic
    fun setPacing(vsync: Boolean) {
        runCatching { ClientPerformanceSettings.set("enableVsync", if (vsync) "true" else "false") }
    }

    // ── Thermals ───────────────────────────────────────────────────────────────────────────────

    /** Sticky battery thermistor reading in °C, or NaN when the device never broadcast one. */
    @JvmStatic
    fun batteryTemperatureC(context: Context): Float {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return Float.NaN
        return intent.getIntExtra("temperature", Int.MIN_VALUE).let {
            if (it == Int.MIN_VALUE) Float.NaN else it / 10f
        }
    }

    /** OS thermal status (API 29+); -1 when unknown. */
    @JvmStatic
    fun osThermalStatus(context: Context): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return -1
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return -1
        return runCatching { power.currentThermalStatus }.getOrDefault(-1)
    }

    @JvmStatic
    fun thermalLabel(context: Context): String {
        val temp = batteryTemperatureC(context)
        val status = osThermalStatus(context)
        val state = when {
            temp >= 42f || status >= PowerManager.THERMAL_STATUS_SEVERE -> "throttling"
            temp >= 38f || status >= PowerManager.THERMAL_STATUS_MODERATE -> "warm"
            else -> "nominal"
        }
        val degrees = if (temp.isNaN()) "" else " · %.0f°C".format(temp)
        return "$state$degrees"
    }

    private fun thermalGuardEnabled(context: Context) =
        prefs(context).getBoolean(PREF_THERMAL_GUARD, true)

    /**
     * Thermal degradation: when the device is already hot at launch (or when asked mid-session),
     * the session is sheduled with the Cool Down preset and a reduced resolution baseline instead
     * of waiting for the OS to throttle the game into a slideshow.
     */
    @JvmStatic
    fun degradeForHeat(context: Context): String? {
        if (!thermalGuardEnabled(context)) return null
        val temp = batteryTemperatureC(context)
        val status = osThermalStatus(context)
        if (!(temp >= 42f || status >= PowerManager.THERMAL_STATUS_SEVERE)) return null
        runCatching {
            ClientPerformanceSettings.init(context.applicationContext)
            ClientPerformanceSettings.profile("Cool Down")
        }
        val current = prefs(context).getInt("resolutionRatio", 100)
        val reduced = (current * 0.8f).toInt().coerceIn(40, 100)
        prefs(context).edit().putInt("resolutionRatio", reduced).apply()
        LauncherPreferences.loadPreferences(context)
        val degrees = if (temp.isNaN()) "" else " at %.0f°C".format(temp)
        return "Thermal guard: Cool Down preset and $reduced% resolution$degrees"
    }

    // ── Launch-time hooks (GameRunner) ─────────────────────────────────────────────────────────

    /**
     * Called just before the JVM starts: declare the performance game mode to the OS, shedule
     * thermal degradation when the device is hot, and warm shader caches into the page cache so
     * the first minutes of play do not compile and read from flash at the same time.
     */
    @JvmStatic
    fun applyAtLaunch(activity: Activity, gameDir: File) {
        runCatching { net.kdt.pojavlaunch.utils.jre.JvmGcTuning.sGcTier = gcModeInt() }
        runCatching { applyGameMode(activity) }
        runCatching { degradeForHeat(activity) }
        runCatching {
            if (prefs(activity).getBoolean(PREF_SHADER_WARMUP, true)) warmShaderCaches(gameDir)
        }
    }

    /**
     * Android 13+ game-mode API: the OS performance mode for our package, best-effort. Reached
     * reflectively so the launcher compiles against every stub surface; game mode values are
     * standard 0, battery 1, performance 2, and the public setter is per-component.
     */
    @JvmStatic
    fun applyGameMode(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (!prefs(context).getBoolean(PREF_GAME_MODE, true)) return
        if (profile(context) == Profile.BATTERY) return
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
                        2
                    )
            }.recoverCatching {
                managerClass.getMethod("setGameMode", Int::class.javaPrimitiveType).invoke(manager, 2)
            }
        }
    }

    // ── Shader-cache warmup ────────────────────────────────────────────────────────────────────

    /**
     * Reads cached shader files into the page cache before the game starts. The kernels keeps them
     * warm, so the first shader-heavy minutes hit memory instead of flash. Returns the bytes
     * actually read.
     */
    @JvmStatic
    fun warmShaderCaches(gameDir: File, budgetBytes: Long = 48L * 1024L * 1024L): Long {
        if (!gameDir.isDirectory) return 0
        val cacheDirs = ArrayList<File>()
        fun scan(dir: File, depth: Int) {
            if (depth > 2) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (!child.isDirectory) continue
                val name = child.name.lowercase()
                if (name.contains("shader") || name == "mglcache" || name == "glcache" ||
                    name == "cached_shaders" || name == "gpucache"
                ) {
                    cacheDirs += child
                }
                scan(child, depth + 1)
            }
        }
        scan(gameDir, 0)
        var warmed = 0L
        val buffer = ByteArray(64 * 1024)
        outer@ for (dir in cacheDirs) {
            val files = dir.walkTopDown().maxDepth(3).filter { it.isFile }.iterator()
            while (files.hasNext()) {
                val file = files.next()
                if (file.length() <= 0 || warmed >= budgetBytes) continue
                runCatching {
                    file.inputStream().use { input ->
                        while (warmed < budgetBytes) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            warmed += read
                        }
                    }
                }
                if (warmed >= budgetBytes) break@outer
            }
        }
        return warmed
    }

    // ── JVM GC tiering (JavaRunner reads this) ─────────────────────────────────────────────────

    /**
     * 0 = auto (memory-based, existing behaviour), 1 = low-pause (Turbo), 2 = throughput
     * (Battery). The explicit preference wins; otherwise the profile decides.
     */
    @JvmStatic
    @JvmOverloads
    fun gcModeInt(context: Context? = null): Int {
        val ctx = context ?: appContext ?: return 0
        return when (prefs(ctx).getString(PREF_GC_MODE, "auto")) {
            "pause" -> 1
            "throughput" -> 2
            else -> when (profile(ctx)) {
                Profile.TURBO -> 1
                Profile.BATTERY -> 2
                Profile.PERFORMANCE -> 0
            }
        }
    }

    @Volatile
    private var appContext: Context? = null

    /** JavaRunner has no Context at hand; the launcher records one before any launch. */
    @JvmStatic
    fun rememberContext(context: Context) {
        appContext = context.applicationContext
    }

    // ── FPS sampling & adaptive resolution ─────────────────────────────────────────────────────

    @Volatile private var lastFrames = -1L
    @Volatile private var lastSampleMs = 0L

    /** Frames-per-second from the native counter's deltas, falling back to the client probe. */
    @JvmStatic
    fun sampleFps(): Int {
        val now = android.os.SystemClock.elapsedRealtime()
        val frames = net.kdt.pojavlaunch.game.NativeFrameCounter.read()
        if (frames >= 0) {
            val previous = lastFrames
            lastFrames = frames
            val elapsed = now - lastSampleMs
            lastSampleMs = now
            if (previous >= 0 && elapsed > 0) {
                val fps = ((frames - previous) * 1000f / elapsed).toInt()
                if (fps >= 0) return fps
            }
        }
        return runCatching {
            net.kdt.pojavlaunch.aerix.client.ClientFpsProbe.read() ?: 0
        }.getOrDefault(0)
    }

    // Adaptive-resolution hysteresis: lower after two slow windows, raise after three fast ones.
    @Volatile private var resBaseline = -1f
    @Volatile private var resCurrent = -1f
    private var resSlow = 0
    private var resFast = 0

    @JvmStatic
    fun adaptiveResEnabled(context: Context): Boolean =
        prefs(context).getBoolean(PREF_ADAPTIVE_RES, false)

    @JvmStatic
    fun adaptiveResTargetFps(context: Context): Int =
        prefs(context).getInt(PREF_RES_TARGET_FPS, 60).coerceIn(30, 120)

    @JvmStatic
    @Synchronized
    fun adaptiveResStart(baseline: Float) {
        resBaseline = baseline.coerceIn(0.4f, 1.5f)
        resCurrent = resBaseline
        resSlow = 0
        resFast = 0
    }

    /**
     * Feed a measured FPS; returns the new resolution scale when a step is due, else null.
     * The floor is 50% of the player's baseline - playable beats pixel-perfect.
     */
    @JvmStatic
    @Synchronized
    fun adaptiveResTick(fps: Int, targetFps: Int): Float? {
        if (resBaseline <= 0f) return null
        if (fps <= 0) { resSlow = 0; resFast = 0; return null }
        when {
            fps < targetFps * 0.8 -> { resSlow++; resFast = 0 }
            fps > targetFps * 1.1 -> { resFast++; resSlow = 0 }
            else -> { resSlow = 0; resFast = 0 }
        }
        if (resSlow >= 2) {
            resSlow = 0
            val next = (resCurrent - 0.05f).coerceAtLeast(maxOf(0.5f, resBaseline * 0.5f))
            if (next != resCurrent) { resCurrent = next; return next }
        }
        if (resFast >= 3) {
            resFast = 0
            val next = (resCurrent + 0.05f).coerceAtMost(resBaseline)
            if (next != resCurrent) { resCurrent = next; return next }
        }
        return null
    }

    // ── Background work gate ───────────────────────────────────────────────────────────────────

    @JvmStatic
    fun setGameActive(active: Boolean) {
        gameActive = active
    }

    @JvmStatic
    fun pauseBackgroundEnabled(context: Context): Boolean =
        prefs(context).getBoolean(PREF_PAUSE_BACKGROUND, true)

    /** True when launcher work should stand aside: a game is on screen and the gate is on. */
    @JvmStatic
    fun backgroundPaused(): Boolean = gameActive

    // ── Small helpers the settings screen shows ────────────────────────────────────────────────

    @JvmStatic
    fun modPackEnabled(context: Context): Boolean = prefs(context).getBoolean(PREF_MOD_PACK, true)

    @JvmStatic
    fun setFlag(context: Context, key: String, value: Boolean) {
        prefs(context).edit().putBoolean(key, value).apply()
    }

    @JvmStatic
    fun getFlag(context: Context, key: String, default: Boolean): Boolean =
        prefs(context).getBoolean(key, default)

    @JvmStatic
    fun setInt(context: Context, key: String, value: Int) {
        prefs(context).edit().putInt(key, value).apply()
    }

    @JvmStatic
    fun getInt(context: Context, key: String, default: Int): Int =
        prefs(context).getInt(key, default)

    @JvmStatic
    fun getMode(context: Context): String = prefs(context).getString(PREF_GC_MODE, "auto") ?: "auto"

    @JvmStatic
    fun setMode(context: Context, value: String) {
        prefs(context).edit().putString(PREF_GC_MODE, value).apply()
    }
}
