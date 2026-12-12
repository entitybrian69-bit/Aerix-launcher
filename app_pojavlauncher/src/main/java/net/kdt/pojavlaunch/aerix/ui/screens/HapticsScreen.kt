package net.kdt.pojavlaunch.aerix.ui.screens

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.client.AerixHapticsStore
import net.kdt.pojavlaunch.aerix.client.HapticsSoundCatalog
import net.kdt.pojavlaunch.aerix.components.CardPosition
import net.kdt.pojavlaunch.aerix.components.MiraiSettingsCard
import net.kdt.pojavlaunch.aerix.components.MiraiSwitchSettingsCard
import net.kdt.pojavlaunch.aerix.components.MiraiTitleAndSummary
import net.kdt.pojavlaunch.aerix.components.SettingsCardColumn
import net.kdt.pojavlaunch.aerix.theme.AerixSpacing
import java.io.File

/**
 * The "Haptics" settings tab: map every game action to one of 21 mini sounds (or None),
 * with per-action pitch/volume, an optional random variant, quick presets, preview
 * playback, and user-imported .ogg files.
 */
@Composable
fun HapticsTabContent(activity: FragmentActivity) {
    AerixHapticsStore.init(activity)

    var audioStatus by remember { mutableStateOf("Ready \u2014 tap the test card to hear a sound") }
    val preview = remember { HapticsPreviewPlayer(activity) { audioStatus = it } }
    DisposableEffect(Unit) {
        onDispose { preview.release() }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = activity.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "imported.ogg"
                if (bytes != null) {
                    AerixHapticsStore.importCustom(activity, bytes, name)
                    AerixHapticsStore.markCustom()
                    AerixHapticsStore.save(activity)
                }
            }
        }
    }

    val enabled = AerixHapticsStore.enabled
    val presetId = AerixHapticsStore.presetId
    val assignments = AerixHapticsStore.assignments
    val customNames = AerixHapticsStore.customSoundNames

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = AerixSpacing.xs, vertical = AerixSpacing.xxs),
        contentPadding = PaddingValues(bottom = AerixSpacing.xxl),
        verticalArrangement = Arrangement.spacedBy(AerixSpacing.md)
    ) {
        // Audio self-test: proves the playback chain end to end and explains failures.
        item {
            MiraiSettingsCard(position = CardPosition.Single, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { preview.play("s12") }
                            .padding(all = AerixSpacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.aerix_ic_play_arrow_filled),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.9f)
                        )
                        MiraiTitleAndSummary(
                            title = "Play test sound",
                            summary = audioStatus,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                AerixHapticsStore.enabled = true
                                AerixHapticsStore.applyPreset(
                                    HapticsSoundCatalog.PRESETS.first { it.id == "default" }
                                )
                                AerixHapticsStore.save(activity)
                                audioStatus = "Reset to Aerix Default \u2713 \u2014 now tap Play test sound"
                            }
                            .padding(horizontal = AerixSpacing.lg, vertical = AerixSpacing.md),
                        horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Reset Haptics to defaults",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.75f),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        item {
            SettingsCardColumn(modifier = Modifier.fillMaxWidth()) {
                MiraiSwitchSettingsCard(
                    position = CardPosition.Top,
                    title = stringResource(R.string.aerix_haptics_master_title),
                    summary = stringResource(R.string.aerix_haptics_master_summary),
                    checked = enabled,
                    onCheckedChange = { on ->
                        AerixHapticsStore.enabled = on
                        AerixHapticsStore.save(activity)
                    }
                )
                HapticImportCard(
                    position = CardPosition.Bottom,
                    enabled = enabled,
                    onImport = { importLauncher.launch(arrayOf("audio/ogg", "application/ogg", "audio/*")) }
                )
            }
        }

        item {
            HapticPresetCard(
                enabled = enabled,
                currentPresetId = presetId,
                onApply = { preset ->
                    AerixHapticsStore.applyPreset(preset)
                    AerixHapticsStore.save(activity)
                }
            )
        }

        item {
            Text(
                text = stringResource(R.string.aerix_haptics_actions_section),
                style = MaterialTheme.typography.titleSmall,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.padding(start = AerixSpacing.sm, top = AerixSpacing.xs)
            )
        }

        itemsIndexed(HapticsSoundCatalog.ACTIONS) { index, action ->
            val position = when (index) {
                0 -> CardPosition.Top
                HapticsSoundCatalog.ACTIONS.size - 1 -> CardPosition.Bottom
                else -> CardPosition.Middle
            }
            val assignment = assignments[action.id] ?: HapticsSoundCatalog.HapticAssignment()
            HapticActionCard(
                activity = activity,
                preview = preview,
                action = action,
                assignment = assignment,
                position = position,
                enabled = enabled,
                customNames = customNames
            )
        }

        item {
            Text(
                text = stringResource(R.string.aerix_haptics_next_launch_note),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.padding(horizontal = AerixSpacing.sm)
            )
        }
    }
}

@Composable
private fun HapticImportCard(position: CardPosition, enabled: Boolean, onImport: () -> Unit) {
    MiraiSettingsCard(position = position, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { onImport() }
                .padding(all = AerixSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MiraiTitleAndSummary(
                title = stringResource(R.string.aerix_haptics_import_title),
                summary = stringResource(R.string.aerix_haptics_import_summary),
                modifier = Modifier.weight(1f)
            )
            Icon(
                painter = painterResource(R.drawable.aerix_ic_play_arrow_filled),
                contentDescription = null,
                tint = Color.White.copy(alpha = if (enabled) 0.9f else 0.35f)
            )
        }
    }
}

@Composable
private fun HapticPresetCard(
    enabled: Boolean,
    currentPresetId: String,
    onApply: (HapticsSoundCatalog.HapticPreset) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    MiraiSettingsCard(position = CardPosition.Single, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(all = AerixSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiraiTitleAndSummary(
                    title = stringResource(R.string.aerix_haptics_preset_title),
                    summary = if (currentPresetId == "custom") {
                        stringResource(R.string.aerix_haptics_preset_custom)
                    } else {
                        HapticsSoundCatalog.PRESETS.firstOrNull { it.id == currentPresetId }?.label ?: ""
                    },
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    painter = painterResource(R.drawable.aerix_ic_arrow_drop_down_rounded),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.8f)
                )
            }
            if (expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    for (preset in HapticsSoundCatalog.PRESETS) {
                        val selected = preset.id == currentPresetId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = enabled) { onApply(preset) }
                                .padding(horizontal = AerixSpacing.lg, vertical = AerixSpacing.md),
                            horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (selected) "●" else "○",
                                color = Color.White.copy(alpha = if (selected) 1f else 0.45f)
                            )
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = if (selected) 1f else 0.7f),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HapticActionCard(
    activity: FragmentActivity,
    preview: HapticsPreviewPlayer,
    action: HapticsSoundCatalog.HapticAction,
    assignment: HapticsSoundCatalog.HapticAssignment,
    position: CardPosition,
    enabled: Boolean,
    customNames: List<String>
) {
    var expanded by remember { mutableStateOf(false) }
    var primary by remember(assignment) { mutableStateOf(assignment.primary) }
    var variant by remember(assignment) { mutableStateOf(assignment.variant) }
    var pitch by remember(assignment) { mutableStateOf(assignment.pitch) }
    var volume by remember(assignment) { mutableStateOf(assignment.volume) }

    val summaryText = buildString {
        append(AerixHapticsStore.soundLabel(primary))
        if (variant != null) append(" + ").append(AerixHapticsStore.soundLabel(variant))
        append(" · ").append("%.2f×".format(java.util.Locale.US, pitch))
        append(" · ").append((volume * 100).toInt()).append('%')
    }

    fun commit(newPrimary: String? = primary, newVariant: String? = variant, newPitch: Float = pitch, newVolume: Float = volume) {
        val map = AerixHapticsStore.assignments.toMutableMap()
        map[action.id] = HapticsSoundCatalog.HapticAssignment(newPrimary, newVariant, newPitch, newVolume)
        AerixHapticsStore.assignments = map
        AerixHapticsStore.markCustom()
        AerixHapticsStore.save(activity)
    }

    MiraiSettingsCard(position = position, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(all = AerixSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiraiTitleAndSummary(
                    title = action.label,
                    summary = summaryText,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { preview.play(primary) }, enabled = enabled && primary != null) {
                    Icon(
                        painter = painterResource(R.drawable.aerix_ic_play_arrow_filled),
                        contentDescription = stringResource(R.string.aerix_haptics_preview),
                        tint = Color.White.copy(alpha = if (enabled && primary != null) 0.9f else 0.3f)
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.aerix_ic_arrow_drop_down_rounded),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.8f)
                )
            }

            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = AerixSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(AerixSpacing.xxs)
                ) {
                    SoundPickerList(
                        title = stringResource(R.string.aerix_haptics_sound_title),
                        selectedId = primary,
                        enabled = enabled,
                        customNames = customNames,
                        preview = preview,
                        onSelect = { id ->
                            primary = id
                            commit(newPrimary = id)
                        }
                    )
                    SoundPickerList(
                        title = stringResource(R.string.aerix_haptics_variant_title),
                        selectedId = variant,
                        enabled = enabled,
                        customNames = customNames,
                        preview = preview,
                        onSelect = { id ->
                            variant = id
                            commit(newVariant = id)
                        }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AerixSpacing.lg, vertical = AerixSpacing.xxs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md)
                    ) {
                        Text(
                            text = stringResource(R.string.aerix_haptics_pitch),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.weight(0.28f)
                        )
                        Slider(
                            value = pitch,
                            onValueChange = { v ->
                                pitch = v
                                commit(newPitch = v)
                            },
                            valueRange = 0.5f..2.0f,
                            modifier = Modifier.weight(0.52f)
                        )
                        Text(
                            text = "%.2f×".format(java.util.Locale.US, pitch),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.weight(0.2f)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AerixSpacing.lg, vertical = AerixSpacing.xxs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md)
                    ) {
                        Text(
                            text = stringResource(R.string.aerix_haptics_volume),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.weight(0.28f)
                        )
                        Slider(
                            value = volume,
                            onValueChange = { v ->
                                volume = v
                                commit(newVolume = v)
                            },
                            valueRange = 0f..1f,
                            modifier = Modifier.weight(0.52f)
                        )
                        Text(
                            text = "${(volume * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.weight(0.2f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundPickerList(
    title: String,
    selectedId: String?,
    enabled: Boolean,
    customNames: List<String>,
    preview: HapticsPreviewPlayer,
    onSelect: (String?) -> Unit
) {
    val entries = remember(customNames) {
        buildList<Pair<String?, String>> {
            add(Pair<String?, String>(null, "None (no sound)"))
            for (s in HapticsSoundCatalog.SOUNDS) add(Pair<String?, String>(s.id, s.label))
            for (name in customNames) {
                add(Pair<String?, String>(AerixHapticsStore.customSoundId(name), name.substringBeforeLast('.')))
            }
        }
    }
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = Color.White.copy(alpha = 0.65f),
        modifier = Modifier.padding(start = AerixSpacing.lg, top = AerixSpacing.xs, bottom = 2.dp)
    )
    for (entry in entries) {
        val id = entry.first
        val label = entry.second
        val selected = id == selectedId
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { onSelect(id) }
                .padding(horizontal = AerixSpacing.lg, vertical = AerixSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (selected) "●" else "○",
                color = Color.White.copy(alpha = if (selected) 1f else 0.4f),
                modifier = Modifier.weight(0.06f)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = if (selected) 1f else 0.68f),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(0.74f)
            )
            if (id != null) {
                IconButton(
                    onClick = { preview.play(id) },
                    enabled = enabled,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.aerix_ic_play_arrow_filled),
                        contentDescription = stringResource(R.string.aerix_haptics_preview),
                        tint = Color.White.copy(alpha = if (enabled) 0.65f else 0.25f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.weight(0.1f))
            }
        }
    }
}

/**
 * One-shot preview playback via MediaPlayer (the most standard Android path), on the
 * game/media volume stream. Every play reports a human-readable status line so the
 * Haptics tab shows exactly what happened instead of failing silently.
 */
private class HapticsPreviewPlayer(
    private val context: Context,
    private val onStatus: (String) -> Unit
) {
    private var current: MediaPlayer? = null

    fun play(id: String?) {
        if (id == null) return
        runCatching {
            val file = resolveFile(id)
            if (file == null) {
                onStatus("Could not stage the sound file for $id")
                return
            }
            current?.release()
            val player = MediaPlayer()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            player.setDataSource(file.absolutePath)
            player.setOnPreparedListener { mp ->
                mp.start()
                onStatus("Playing $id \u2713 \u2014 if you hear nothing, raise the media volume")
            }
            player.setOnErrorListener { _, what, extra ->
                onStatus("Playback FAILED for $id (error $what/$extra)")
                true
            }
            player.setOnCompletionListener { mp -> mp.release() }
            player.prepareAsync()
            current = player
        }.onFailure {
            onStatus("Playback FAILED: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /** Everything goes through a plain file: the most reliable MediaPlayer source. */
    private fun resolveFile(id: String): File? {
        return if (id.startsWith(HapticsSoundCatalog.CUSTOM_PREFIX)) {
            val file = File(
                AerixHapticsStore.customDir(context),
                HapticsSoundCatalog.sanitizeSoundName(id.removePrefix(HapticsSoundCatalog.CUSTOM_PREFIX)) + ".ogg"
            )
            file.takeIf { it.isFile && it.length() > 0L }
        } else {
            val staged = File(context.cacheDir, "haptics_preview_$id.ogg")
            if (!staged.exists() || staged.length() == 0L) {
                runCatching {
                    context.assets.open("aerix/haptics/$id.ogg").use { input ->
                        staged.writeBytes(input.readBytes())
                    }
                }.onFailure { return null }
            }
            staged
        }
    }

    fun release() {
        runCatching { current?.release() }
        current = null
    }
}
