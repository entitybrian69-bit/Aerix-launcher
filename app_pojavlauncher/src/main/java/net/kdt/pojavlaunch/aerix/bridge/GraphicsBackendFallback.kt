/*
 * Aerix Launcher UI layer for PojavLauncher.
 * One automatic retry when the graphics backend could not open a window.
 *
 * The game runs in its own process, and some devices refuse to create the OpenGL context the
 * OpenLTW renderer asks for: GLFW fails with "EGL: Failed to find support for OpenGL ES 2 or
 * later" (65542), Minecraft's backend probe dies with eglCreateContext reporting EGL_SUCCESS,
 * or the "No supported graphics backend was found" dialog appears. The player sees a dialog and
 * a dead launch - on hardware that runs the same build fine with the plain compatibility
 * renderer.
 *
 * The :game process recognises those signatures in the launch log after the JVM ends, writes a
 * one-shot flag, and restarts the launcher with the relaunch-game extra. The launcher process
 * consumes the flag before the relaunch fires: the global renderer preference moves to GL4ES,
 * any per-instance OpenLTW override is dropped, and the game starts again on the renderer that
 * does not need LTW's EGL layer. The flag is only ever written when the failing renderer was
 * OpenLTW, so a second failure cannot loop - the retry is exactly one per launch.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package net.kdt.pojavlaunch.aerix.bridge

import android.content.Context
import android.util.Log
import net.kdt.pojavlaunch.Logger
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.instances.Instances
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import net.kdt.pojavlaunch.game.renderer.def.Renderers
import net.kdt.pojavlaunch.game.renderer.RendererDefaults
import java.io.File
import java.io.RandomAccessFile

object GraphicsBackendFallback {
    private const val TAG = "GraphicsFallback"
    private const val FLAG_NAME = "aerix_renderer_fallback_pending"
    /**
     * Armed by the consumer, read once by the retry launch itself. The pre-launch compatibility
     * rules would otherwise see a non-LTW renderer on a 1.17+ instance with Sodium and switch
     * straight back to OpenLTW - which is the renderer that just failed, turning one retry into
     * an endless launch loop. The marker lives for exactly one game session: the retry reads and
     * drops it at launch start, so a later manual launch is governed by the normal rules again.
     */
    private const val ACTIVE_NAME = "aerix_renderer_fallback_active"
    /** The failure signatures all sit at the end of a launch that never reached the menu. */
    private const val TAIL_BYTES = 512L * 1024L

    private val SIGNATURES = listOf(
        // GLFW's config walk found no ES-capable EGLConfig (65542).
        "GLFW error 65542: EGL: Failed to find support for OpenGL",
        // Minecraft's own backend probe dialog, seen on 26.x.
        "No supported graphics backend was found",
        // LTW's wrapped eglCreateContext returns EGL_NO_CONTEXT without setting an error.
        "reporting an error of EGL_SUCCESS"
    )

    /** True when the launch log ends in a graphics-backend failure instead of a running game. */
    @JvmStatic
    fun latestLogFailedToOpenWindow(): Boolean {
        val log = File(Tools.DIR_GAME_HOME, "latestlog.txt")
        if (!log.isFile) return false
        val tail = runCatching {
            RandomAccessFile(log, "r").use { raf ->
                val length = raf.length()
                val start = if (length > TAIL_BYTES) length - TAIL_BYTES else 0L
                raf.seek(start)
                val bytes = ByteArray((length - start).toInt())
                raf.readFully(bytes)
                String(bytes, Charsets.UTF_8)
            }
        }.getOrNull() ?: return false
        return SIGNATURES.any { tail.contains(it) }
    }

    /**
     * The renderer the retry starts on: Emesis when this build carries it - it provides the
     * desktop GL 3.2 core profile Sodium needs, the same pairing RendererDefaults uses for the
     * LTW era - and plain GL4ES as the always-present last resort.
     */
    fun fallbackRendererTag(): String =
        if (RendererDefaults.isBundled(Renderers.EMESIS_RENDERER)) Renderers.EMESIS_RENDERER
        else Renderers.GL4ES_RENDERER

    /** Written by the :game process, read by the launcher before the relaunch starts the game. */
    @JvmStatic
    fun writePending() {
        runCatching {
            val flag = File(Tools.DIR_CACHE, FLAG_NAME)
            flag.parentFile?.mkdirs()
            flag.writeText("1")
        }.onFailure { Log.w(TAG, "Could not write the renderer fallback flag", it) }
    }

    /**
     * Consumes a pending fallback: moves the global renderer to GL4ES, drops a per-instance
     * OpenLTW override so the relaunch cannot pick LTW again, and returns true when the caller
     * should tell the player what happened. Runs in the launcher process, before the relaunch
     * reads the preference - the game process that hit the failure is about to die, so this is
     * the only process that can safely own the write.
     */
    @JvmStatic
    fun consumePending(context: Context): Boolean {
        val flag = File(Tools.DIR_CACHE, FLAG_NAME)
        if (!flag.isFile) return false
        runCatching { flag.delete() }
        return try {
            val target = fallbackRendererTag()
            LauncherPreferences.DEFAULT_PREF.edit()
                .putString("renderer", target)
                .apply()
            LauncherPreferences.PREF_RENDERER = target
            runCatching { File(Tools.DIR_CACHE, ACTIVE_NAME).writeText("1") }
            // An instance that pins OpenLTW itself would override the global choice above.
            val instance = Instances.loadSelectedInstance()
            if (instance != null && Renderers.LTW_RENDERER == instance.renderer) {
                instance.renderer = null
                instance.write()
            }
            Logger.appendToLog("Aerix: graphics backend failed under OpenLTW; " +
                "switched to $target for the automatic retry")
            Log.i(TAG, "Applied the one-shot renderer fallback to $target")
            true
        } catch (error: Throwable) {
            Log.w(TAG, "Could not apply the renderer fallback", error)
            false
        }
    }

    /**
     * Read once at game launch start. Returns true when this session is the automatic retry and
     * must keep the fallback renderer the launcher chose - the pre-launch compatibility rules
     * are skipped for it. The marker is consumed here, so the next manual launch is normal.
     */
    @JvmStatic
    fun consumeActiveAtLaunch(): Boolean {
        val marker = File(Tools.DIR_CACHE, ACTIVE_NAME)
        if (!marker.isFile) return false
        runCatching { marker.delete() }
        Logger.appendToLog("Aerix: graphics-backend retry session; keeping the fallback renderer")
        return true
    }
}
