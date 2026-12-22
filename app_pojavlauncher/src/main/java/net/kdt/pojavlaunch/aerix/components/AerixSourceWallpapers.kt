/*
 * Aerix Launcher UI layer for PojavLauncher.
 * The Minecraft wallpaper gallery sourced from wallsflow.com/tags/minecraft,
 * motionbgs.com/tag:minecraft and moewalls.com/tag/minecraft.
 *
 * The catalog ships as a curated asset (aerix_source_wallpapers.json): previews are the sources'
 * own full-size preview images, and motionbgs publishes direct 4K/HD mp4 links, so those videos
 * are linked straight from the catalog. wallsflow and moewalls keep the video URL inside their
 * detail page markup, so the launcher fetches the detail page once at download time and extracts
 * the first real video URL from it (og:video, <source>/<video> src, download anchors, player
 * JSON). Nothing is re-encoded or resized: the source's own file is downloaded as-is.
 *
 * Applying a downloaded file is the same live path the imported-clip flow uses - the background
 * reloads on AerixThemeManager.wallpaperRevision, so there is no restart - and the preview's
 * vibrant colour becomes the launcher accent, with the solid UI theme released so the wallpaper
 * and its theme actually take over the dashboard.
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

package net.kdt.pojavlaunch.aerix.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.aerix.bridge.AerixColorTheme
import net.kdt.pojavlaunch.aerix.bridge.AerixPreferences
import net.kdt.pojavlaunch.aerix.bridge.AerixUiTheme
import net.kdt.pojavlaunch.aerix.theme.AerixThemeManager
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One wallpaper of the source gallery. [video] is null when the source hides it behind its page. */
data class SourceWallpaper(
    val id: String,
    val title: String,
    val source: String,
    val res: String?,
    val preview: String,
    val detail: String,
    val video: String?,
    val videoAlt: String?
)

object AerixSourceWallpapers {
    const val ASSET = "aerix_source_wallpapers.json"
    /** Source keys shown as filter chips; "all" keeps every item. */
    val FILTERS = listOf("all", "wallsflow", "motionbgs", "moewalls")
    val FILTER_LABELS = mapOf(
        "all" to "All",
        "wallsflow" to "WallsFlow",
        "motionbgs" to "MotionBGs",
        "moewalls" to "MoeWalls"
    )

    /** Browser UA: the sources' CDNs and detail pages reject the default Dalvik UA. */
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    private var cached: List<SourceWallpaper>? = null

    /** The curated catalog, parsed once from assets. */
    fun load(context: Context): List<SourceWallpaper> {
        cached?.let { return it }
        val parsed = runCatching {
            val root = JSONObject(
                context.assets.open(ASSET).bufferedReader().use { it.readText() }
            )
            val array = root.getJSONArray("wallpapers")
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                SourceWallpaper(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    source = o.getString("source"),
                    res = if (o.has("res")) o.getString("res") else null,
                    preview = o.getString("preview"),
                    detail = o.getString("detail"),
                    video = if (o.has("video")) o.getString("video") else null,
                    videoAlt = if (o.has("videoAlt")) o.getString("videoAlt") else null
                )
            }
        }.getOrDefault(emptyList())
        cached = parsed
        return parsed
    }

    /* ── download state, kept here so it survives the theme-driven screen rebuild ─────────── */
    var downloadingId by mutableStateOf<String?>(null)
    var progress by mutableFloatStateOf(0f)
    var failure by mutableStateOf<String?>(null)

    fun clearFailure() {
        failure = null
    }

    fun file(context: Context, item: SourceWallpaper): File =
        File(AerixThemeManager.clipDir(context), "source_${item.id}.mp4")

    fun isDownloaded(context: Context, item: SourceWallpaper): Boolean =
        file(context, item).let { it.isFile && it.length() > 0L }

    /**
     * Downloads the source's own mp4 (no re-encode, no resize) into the clip folder and applies
     * it with the preview's vibrant colour as the launcher accent. Returns null on success or a
     * human-readable failure reason.
     */
    suspend fun downloadAndApply(
        context: Context,
        item: SourceWallpaper,
        previewBitmap: Bitmap?
    ): String? = withContext(Dispatchers.IO) {
        // Single-flight: two taps (or two cards) must never write the clip folder at once.
        val started = synchronized(this) {
            if (downloadingId != null) false else {
                downloadingId = item.id
                true
            }
        }
        if (!started) return@withContext "Another download is still running"
        progress = 0f
        failure = null
        try {
            val target = file(context, item)
            val urls = listOfNotNull(item.video, item.videoAlt).ifEmpty {
                listOfNotNull(resolveVideoUrl(item))
            }
            var lastError: Exception? = null
            var written = false
            for (candidate in urls) {
                try {
                    streamTo(candidate, target)
                    written = target.length() > 0L
                    if (written) break
                } catch (e: Exception) {
                    lastError = e
                }
            }
            if (!written) {
                target.delete()
                val cause = lastError ?: error("The video URL could not be resolved")
                throw cause
            }

            // The preview already on screen themes the launcher; no second fetch.
            val accent = previewBitmap?.let { AerixThemeManager.extractVibrantAccent(it) }
                ?: AerixThemeManager.extractVibrantAccent(
                    decodePreview(item.preview) ?: return@withContext "Preview image unavailable"
                )

            withContext(Dispatchers.Main) {
                AerixPreferences.saveCustomColor(accent.toArgb())
                AerixPreferences.saveColorTheme(AerixColorTheme.CUSTOM)
                // The solid dashboard themes own the accent and would swallow it; releasing the
                // solid theme is what lets the wallpaper and its colour retheme the whole launcher.
                AerixPreferences.saveUiTheme(AerixUiTheme.DEFAULT)
                if (AerixPreferences.backgroundOpacity >= 95) AerixPreferences.saveBackgroundOpacity(72)
                // Sets the wallpaper id and bumps wallpaperRevision: the background switches live.
                AerixThemeManager.applyClip(target)
            }
            null
        } catch (e: Exception) {
            val reason = e.message ?: e.javaClass.simpleName ?: "Download failed"
            failure = reason
            reason
        } finally {
            downloadingId = null
            progress = 0f
        }
    }

    private fun streamTo(urlString: String, target: File) {
        // clipDir() is a plain File and never creates itself; a fresh install has no aerix_clips
        // folder until the first import, so the folder must exist before the first write.
        target.parentFile?.mkdirs()
        val connection = URL(urlString).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                error("HTTP ${connection.responseCode} from ${URL(urlString).host}")
            }
            val total = connection.contentLength.toLong()
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        written += read
                        if (total > 0) progress = (written.toFloat() / total).coerceIn(0f, 1f)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * wallsflow and moewalls put the video URL inside their detail page. The first real match
     * wins: og:video metadata, the player's <source>/<video>, a download anchor, then the
     * player's own JSON config.
     */
    private fun resolveVideoUrl(item: SourceWallpaper): String? {
        val html = runCatching {
            val connection = URL(item.detail).openConnection() as HttpURLConnection
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            try {
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }.getOrNull() ?: return null

        val patterns = listOf(
            // og:video in either attribute order.
            Regex("(?is)property=[\"']og:video(?::secure_url|:url)?[\"'][^>]*content=[\"']([^\"']+)"),
            Regex("(?is)content=[\"']([^\"']+)[\"'][^>]*property=[\"']og:video(?::secure_url|:url)?[\"']"),
            Regex("(?is)<source[^>]*src=[\"']([^\"']+)"),
            Regex("(?is)<video[^>]*src=[\"']([^\"']+)"),
            Regex("(?is)href=[\"']([^\"']+?\\.(?:mp4|webm)(?:\\?[^\"']*)?)[\"']"),
            Regex("(?is)[\"'](?:file|src|url|videoUrl|mp4)[\"']\\s*:\\s*[\"'](https?://[^\"']+?\\.(?:mp4|webm)[^\"']*)"),
            Regex("(?is)[\"'](?:file|src|url|videoUrl|mp4)[\"']\\s*:\\s*[\"'](//[^\"']+?\\.(?:mp4|webm)[^\"']*)"),
            Regex("(?is)[\"'](?:file|src|url|videoUrl|mp4)[\"']\\s*:\\s*[\"'](/[^\"']+?\\.(?:mp4|webm)[^\"']*)")
        )
        for (pattern in patterns) {
            val match = pattern.find(html) ?: continue
            val raw = match.groupValues[1].trim()
            if (raw.isEmpty() || raw.startsWith("data:")) continue
            val absolute = when {
                raw.startsWith("http://") || raw.startsWith("https://") -> raw
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("/") -> {
                    val parsed = java.net.URI(item.detail)
                    "${parsed.scheme}://${parsed.host}$raw"
                }
                else -> continue
            }
            return absolute
        }
        return null
    }

    /* ── preview images: decoded once, sampled to card size, cached across scrolls ────────── */

    private val previewCache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>): Boolean =
            size > 48
    }

    /** Full-size source preview, sampled down for the card grid. Never re-downloaded once cached. */
    suspend fun preview(url: String): Bitmap? = withContext(Dispatchers.IO) {
        synchronized(previewCache) { previewCache[url] }?.let { return@withContext it }
        val bitmap = decodePreview(url) ?: return@withContext null
        synchronized(previewCache) { previewCache[url] = bitmap }
        bitmap
    }

    private fun decodePreview(url: String): Bitmap? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        try {
            // One fetch, two passes: the sources publish full-size previews (up to 4K), so the
            // bytes are measured first and decoded sampled to roughly twice the card's pixel size.
            // The source resolution itself is never resized - only the on-screen decode shrinks.
            val bytes = connection.inputStream.use { it.readBytes() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 720 || bounds.outHeight / (sample * 2) >= 720) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}
