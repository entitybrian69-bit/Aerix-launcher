package net.kdt.pojavlaunch.aerix.client

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File

/**
 * Persisted state for the Haptics custom action-sound system (the "Haptics" settings tab).
 * The mapping is consumed at launch by [AerixClientPackGenerator], which writes it into the
 * generated resource pack as `sounds.json`.
 */
object AerixHapticsStore {

    private const val PREFS = "aerix_haptics"
    private const val KEY_STATE = "state"

    /** Master switch. Off = vanilla game sounds, nothing is replaced. */
    var enabled by mutableStateOf(true)

    /** Last applied preset id ("default", "arcade", ... or "custom" once a row is edited). */
    var presetId by mutableStateOf("default")

    /** actionId -> assignment. Unset actions mean None (empty replacement). */
    var assignments by mutableStateOf(HapticsSoundCatalog.defaultAssignments())

    /** File names (with .ogg) of user-imported sounds in the custom folder. */
    var customSoundNames by mutableStateOf<List<String>>(emptyList())

    private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        loaded = true
        val raw = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STATE, null)
        }.getOrNull()
        if (raw == null) {
            // First run: start alive with the Aerix Default mapping so every option
            // has a real sound (None stays available per row).
            applyPreset(HapticsSoundCatalog.PRESETS.first { it.id == "default" })
        } else {
            runCatching {
                val json = JSONObject(raw)
                enabled = json.optBoolean("enabled", true)
                presetId = json.optString("preset", "default")
                val out = HapticsSoundCatalog.defaultAssignments().toMutableMap()
                val a = json.optJSONObject("assignments")
                if (a != null) {
                    for (action in HapticsSoundCatalog.ACTIONS) {
                        val o = a.optJSONObject(action.id) ?: continue
                        out[action.id] = HapticsSoundCatalog.HapticAssignment(
                            primary = if (o.isNull("p")) null else o.optString("p", ""),
                            variant = if (o.isNull("v")) null else o.optString("v", ""),
                            pitch = o.optDouble("pitch", 1.0).toFloat(),
                            volume = o.optDouble("vol", 1.0).toFloat(),
                        )
                    }
                }
                assignments = out
                // Repair the "preset=default but every action None" state the pre-fix
                // build could save — it was a bug signature, not a user choice (an
                // intentional silent setup saves the Silent PvP preset or a custom map).
                if (presetId == "default" && out.values.all { it.primary == null }) {
                    applyPreset(HapticsSoundCatalog.PRESETS.first { it.id == "default" })
                }
            }
        }
        rescanCustom(context)
    }

    fun save(context: Context) {
        val json = JSONObject()
        json.put("enabled", enabled)
        json.put("preset", presetId)
        val a = JSONObject()
        for ((actionId, assignment) in assignments) {
            val o = JSONObject()
            o.put("p", assignment.primary ?: JSONObject.NULL)
            o.put("v", assignment.variant ?: JSONObject.NULL)
            o.put("pitch", assignment.pitch.toDouble())
            o.put("vol", assignment.volume.toDouble())
            a.put(actionId, o)
        }
        json.put("assignments", a)
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_STATE, json.toString())
                .apply()
        }
    }

    /** Stable content hash for the resource-pack rebuild stamp. */
    fun stamp(): String {
        val sb = StringBuilder()
        sb.append("on=").append(enabled).append('|').append("preset=").append(presetId).append('|')
        for (action in HapticsSoundCatalog.ACTIONS) {
            val a = assignments[action.id] ?: HapticsSoundCatalog.HapticAssignment()
            sb.append(action.id).append('=')
                .append(a.primary ?: "-").append(',')
                .append(a.variant ?: "-").append(',')
                .append(a.pitch).append(',')
                .append(a.volume).append(';')
        }
        sb.append("custom=").append(customSoundNames.joinToString(","))
        return sb.toString()
    }

    fun soundLabel(id: String?): String {
        if (id == null) return "None"
        HapticsSoundCatalog.SOUNDS.firstOrNull { it.id == id }?.let { return it.label }
        if (id.startsWith(HapticsSoundCatalog.CUSTOM_PREFIX)) {
            return id.removePrefix(HapticsSoundCatalog.CUSTOM_PREFIX).substringBeforeLast('.')
        }
        return id
    }

    fun applyPreset(preset: HapticsSoundCatalog.HapticPreset) {
        val out = HapticsSoundCatalog.defaultAssignments().toMutableMap()
        out.putAll(preset.assignments)
        assignments = out
        presetId = preset.id
    }

    /** Marks the mapping as hand-tuned after a row edit. */
    fun markCustom() {
        presetId = "custom"
    }

    /* ── user-imported sounds ── */

    fun customDir(context: Context): File = File(context.filesDir, "aerix/haptics_custom").apply { mkdirs() }

    fun rescanCustom(context: Context) {
        val dir = customDir(context)
        customSoundNames = dir.listFiles { f -> f.isFile && f.name.endsWith(".ogg", ignoreCase = true) }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()
    }

    fun customSoundId(fileName: String): String =
        HapticsSoundCatalog.CUSTOM_PREFIX + fileName

    /** Copies a picked .ogg into the custom folder; returns the sound id on success. */
    fun importCustom(context: Context, bytes: ByteArray, displayName: String): String? {
        runCatching {
            val safe = HapticsSoundCatalog.sanitizeSoundName(displayName) + ".ogg"
            File(customDir(context), safe).writeBytes(bytes)
            rescanCustom(context)
            return customSoundId(safe)
        }
        return null
    }
}
