/*
 * Aerix Launcher UI layer for PojavLauncher.
 * One automatic retry when the graphics backend could not open a window at all.
 *
 * The renderer fix in GLESRenderSpec (OpenLTW now receives the game's own desktop context
 * request) and the EGL config repair in egl_config_fix.c remove the two causes the launcher can
 * repair itself. What is left is hardware: a device whose driver cannot give the selected
 * translation renderer the context Minecraft's graphics-backend probe wants - the game logs
 * "No supported graphics backend was found", "Could not create EGL context (... EGL_SUCCESS)",
 * "GLFW error 65542 ..." or, on 26.3+, RenderPearl's "glGetError mismatch", and the player gets a
 * dialog and a dead launch on hardware that runs the same build fine on another renderer.
 *
 * So the :game process recognises those signatures after the JVM ends, writes a one-shot flag, and
 * restarts the launcher with the relaunch-game extra. The launcher process consumes the flag
 * before the relaunch fires: the automatic renderer preference moves to the next renderer this
 * build carries (Emesis - desktop GL 3.2 core, so Sodium keeps working - or GL4ES), a per-instance
 * override of the renderer that just failed is dropped, and a retry session marker is armed.
 * GameRunner reads that marker at launch start and gates BOTH auto-selection blocks, which would
 * otherwise put the failed renderer straight back and turn one retry into an endless loop.
 *
 * The retry happens at most once per session chain: the marker is consumed by the retry launch
 * itself and `isRetrySession` stops a second arming, so a device that cannot run the version on any
 * renderer ends the way it did before - with the game's own dialog - instead of relaunching
 * forever.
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

import android.util.Log
import net.kdt.pojavlaunch.Logger
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.game.renderer.RendererDefaults
import net.kdt.pojavlaunch.game.renderer.def.Renderers
import net.kdt.pojavlaunch.game.renderer.impl.EmesisRenderSpec
import net.kdt.pojavlaunch.instances.Instances
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import java.io.File
import java.io.RandomAccessFile

object GraphicsBackendFallback {
    private const val TAG = "GraphicsFallback"

    /** Written by the :game process; its content is the tag of the renderer that just failed. */
    private const val PENDING_NAME = "aerix_renderer_fallback_pending"

    /**
     * Armed by the consumer, read once by the retry launch itself. The pre-launch compatibility
     * rules would otherwise see a non-OpenLTW renderer on a 1.17+ instance with Sodium and switch
     * straight back to the renderer that failed, turning one retry into an endless launch loop.
     * The marker lives for exactly one game session: the retry consumes it at launch start, so a
     * later manual launch is governed by the normal rules again.
     */
    private const val ACTIVE_NAME = "aerix_renderer_fallback_active"

    /** The failure signatures all sit at the end of a launch that never reached the menu. */
    private const val TAIL_BYTES = 512L * 1024L

    /**
     * "Sound engine started" is the boot milestone the launcher's own progress overlay already
     * reads as "the game is up". A log tail that contains it belongs to a session that did open a
     * window, so whatever happened later is not this dialog and must not trigger a relaunch.
     */
    private const val GAME_REACHED_MENU = "Sound engine started"

    private val SIGNATURES = listOf(
        // GLFW's config walk found no ES-capable EGLConfig (65542).
        "GLFW error 65542: EGL: Failed to find support for OpenGL",
        // Minecraft's own graphics-backend probe, 26.x and newer.
        "No supported graphics backend was found",
        // An EGL provider that refused the context without setting an EGL error (OpenLTW), which
        // SDL reports as "Could not create EGL context (call to eglCreateContext failed,
        // reporting an error of EGL_SUCCESS)".
        "reporting an error of EGL_SUCCESS",
        "Could not create EGL context",
        // RenderPearl's OpenGL backend on 26.3+: the context exists, but the GL the translator
        // serves is not what the backend requires ("BackendCreationException: glGetError
        // mismatch"). The backend-creation line is used rather than the exception text, because
        // that text can also appear later in a session that is running fine.
        "Failed to create backend OpenGL",
        // Minecraft's own window-creation failure, printed above the dialog.
        "Failed to create window"
    )

    /** True while this process is running the automatic retry itself. */
    @Volatile
    private var retrySession = false

    /** True when the launch in this process is the automatic retry, so it must not arm another. */
    @JvmStatic
    fun isRetrySession(): Boolean = retrySession

    /**
     * True when the launch log ends in a graphics-backend failure instead of a running game.
     *
     * The tail is scanned rather than the whole file: these lines are printed while the window is
     * being created, and a session that got past that point has the menu milestone in the same
     * tail.
     */
    @JvmStatic
    fun latestLogFailedToOpenWindow(): Boolean {
        val log = File(Tools.DIR_GAME_HOME, "latestlog.txt")
        if (!log.isFile) return false
        val tail = runCatching {
            RandomAccessFile(log, "r").use { raf ->
                val length = raf.length()
                val start = if (length > TAIL_BYTES) length - TAIL_BYTES else 0L
                if (length <= 0L) {
                    ""
                } else {
                    raf.seek(start)
                    val bytes = ByteArray((length - start).toInt())
                    raf.readFully(bytes)
                    String(bytes, Charsets.UTF_8)
                }
            }
        }.getOrNull()
        if (tail.isNullOrEmpty()) return false
        if (!SIGNATURES.any { tail.contains(it) }) return false
        return !tail.contains(GAME_REACHED_MENU)
    }

    /**
     * The renderer the retry starts on: the bundled Emesis first - it provides the desktop GL 3.2
     * core profile Sodium needs, the same pairing [RendererDefaults] uses - then plain GL4ES.
     *
     * @param failedTag the renderer that just failed, so it is never chosen again
     * @return the tag to switch to, or null when this build carries no other renderer
     */
    @JvmStatic
    fun fallbackRendererTag(failedTag: String?): String? {
        val candidates = listOf(Renderers.EMESIS_RENDERER, Renderers.GL4ES_RENDERER)
        return candidates.firstOrNull { it != failedTag && isAvailable(it) }
    }

    /** Whether the libraries a renderer needs are packaged in this build. */
    private fun isAvailable(tag: String): Boolean = when (tag) {
        Renderers.EMESIS_RENDERER -> EmesisRenderSpec.available()
        Renderers.GL4ES_RENDERER -> {
            val dir = Tools.NATIVE_LIB_DIR
            dir == null || File(dir, "libgl4es_114.so").isFile
        }
        else -> RendererDefaults.isBundled(tag)
    }

    /** Written by the :game process, read by the launcher before the relaunch starts the game. */
    @JvmStatic
    fun writePending(failedTag: String) {
        runCatching {
            val flag = File(Tools.DIR_CACHE, PENDING_NAME)
            flag.parentFile?.mkdirs()
            flag.writeText(failedTag)
        }.onFailure { Log.w(TAG, "Could not write the renderer fallback flag", it) }
    }

    /**
     * Consumes a pending fallback: moves the automatic renderer preference to a renderer this
     * build carries, pins that renderer on the instance that just failed so no pre-launch rule can
     * pick the failed one again, arms the retry marker and returns true when the caller should
     * tell the player what happened.
     *
     * Runs in the launcher process, before the relaunch reads the preference - the game process
     * that hit the failure is about to die, so this is the only process that can safely own the
     * write.
     */
    @JvmStatic
    fun consumePending(): Boolean {
        val flag = File(Tools.DIR_CACHE, PENDING_NAME)
        if (!flag.isFile) return false
        val failedTag = runCatching { flag.readText().trim() }.getOrNull()
        runCatching { flag.delete() }
        val target = fallbackRendererTag(failedTag?.takeIf { it.isNotEmpty() }) ?: return false
        return try {
            LauncherPreferences.DEFAULT_PREF.edit()
                .putString("renderer", target)
                .apply()
            LauncherPreferences.PREF_RENDERER = target
            runCatching { File(Tools.DIR_CACHE, ACTIVE_NAME).writeText("1") }
            // The global preference alone is not enough: the version rule replaces an automatic
            // renderer at every launch, so a 1.17+ instance would walk straight back into OpenLTW
            // and show the same dialog on the next start. Pinning the renderer on the instance
            // that just failed makes the choice stick - and it is visible in the instance editor,
            // where Follow Global puts the version rule back under the player's control.
            val instance = Instances.loadSelectedInstance()
            if (instance != null && instance.renderer != target) {
                instance.renderer = target
                instance.maybeWrite()
            }
            Logger.appendToLog("Aerix: graphics backend failed under " + (failedTag ?: "the selected renderer")
                    + "; switched to " + target + " for the automatic retry")
            Log.i(TAG, "Applied the one-shot renderer fallback to " + target)
            true
        } catch (error: Throwable) {
            Log.w(TAG, "Could not apply the renderer fallback", error)
            false
        }
    }

    /**
     * Read once at game launch start. Returns true when this session is the automatic retry and
     * must keep the renderer the launcher chose - the pre-launch compatibility rules are skipped
     * for it. The marker is consumed here, so the next manual launch is normal again.
     */
    @JvmStatic
    fun consumeActiveAtLaunch(): Boolean {
        val marker = File(Tools.DIR_CACHE, ACTIVE_NAME)
        if (!marker.isFile) {
            retrySession = false
            return false
        }
        runCatching { marker.delete() }
        retrySession = true
        Logger.appendToLog("Aerix: graphics-backend retry session; keeping the fallback renderer")
        return true
    }
}
