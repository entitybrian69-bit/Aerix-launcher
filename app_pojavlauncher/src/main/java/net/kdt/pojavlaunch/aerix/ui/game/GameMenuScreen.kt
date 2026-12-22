/*
 * Aerix Launcher in-game menu.
 *
 * A full screen overlay in the style of the desktop client overlays: the game keeps running behind
 * a darkened scrim while the entries are laid out as large tiles. Every colour is mixed from the
 * accent of the current launcher theme, so the menu looks like the rest of the launcher and
 * changes with it.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package net.kdt.pojavlaunch.aerix.ui.game

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.bridge.AerixAccount
import net.kdt.pojavlaunch.aerix.bridge.AerixPreferences
import net.kdt.pojavlaunch.aerix.components.AerixSkinPreview3D
import net.kdt.pojavlaunch.aerix.components.bringFocusedItemIntoView
import net.kdt.pojavlaunch.aerix.bridge.GameDownloadTarget
import net.kdt.pojavlaunch.aerix.bridge.PojavAccountBridge
import net.kdt.pojavlaunch.aerix.theme.AerixRadii
import net.kdt.pojavlaunch.authenticator.AuthType
import net.kdt.pojavlaunch.aerix.theme.AerixSpacing
import net.kdt.pojavlaunch.aerix.theme.AerixSurface
import net.kdt.pojavlaunch.aerix.theme.AerixThemeManager
import net.kdt.pojavlaunch.aerix.theme.AerixSolidTheme
import net.kdt.pojavlaunch.aerix.loading.AerixLoadingWallpaper

/** The pages of the in-game menu. */
enum class GameMenuPage { MAIN, DOWNLOADS, SOCIALS, WORLD_SHARING, MUSIC, BOOSTER }

/** Everything the menu asks the game activity to do. */
interface GameMenuCallbacks {
    fun onScreenRecorder()
    fun onResumeGame()
    fun onForceCloseGame()
    fun onLogOutput()
    fun onSendCustomKey()
    fun onQuickSettings()
    fun onCustomControls()
    /** Opens the system dialog that gives the launcher access to the instance storage. */
    /**
     * Whether to draw the frame rate readout over the game, and what to do about it.
     *
     * The switch lives here because this menu is where a player already is mid-game and already
     * waits for a toggle. It reads and writes the launcher's own `show_fps` preference - the same
     * value the video options own - so the two can never disagree.
     */
    fun isFpsCounterOn(): Boolean
    fun onToggleFpsCounter(enabled: Boolean)

    /**
     * Opens the panel that presses a key on request.
     *
     * A ghost/hack client opens on a key binding, and a touch layout has no button for most of
     * them - Right Shift being the usual one. Sending the key from the launcher is the only way a
     * player on a phone can reach a client that only listens for a keyboard.
     */
    fun onOpenKeyTap()
    fun onRequestStoragePermission()
    /**
     * Signs the game in as [account].
     *
     * The running game already holds the session it started with, so the only way to become
     * somebody else is to start it again: the host signs out, signs in as the new account and
     * launches the game with it.
     */
    fun onSwitchAccount(account: AerixAccount)
}

/** Colours of the menu, all derived from the accent of the current launcher theme. */
private class GameMenuPalette(val accent: Color, val tiles: List<Color>) {
    val resume: Color get() = accent
    val scrim: Color get() = AerixSurface.canvas.copy(alpha = 0.97f)
}

@Composable
private fun rememberGameMenuPalette(): GameMenuPalette {
    val scheme = MaterialTheme.colorScheme
    val accent = AerixThemeManager.currentAccent()
    return remember(accent, scheme) {
        GameMenuPalette(
            accent = accent,
            tiles = listOf(
                accent,                                    // custom controls
                lerp(accent, scheme.secondary, 0.8f),      // send custom keycode
                lerp(accent, scheme.tertiary, 0.55f),      // quick settings
                lerp(accent, Color.White, 0.2f),           // in-game downloads
                lerp(accent, scheme.secondary, 0.4f),      // log output
                lerp(accent, scheme.error, 0.9f)           // force close game
            )
        )
    }
}

/**
 * The overlay itself.
 *
 * @param revision bumped by the host every time the menu is opened, so it animates in again
 * @param target instance the game runs, used by the downloader page
 * @param versionLine version of the launcher, shown under the title
 * @param onBackHandlerChanged receives the handler of the back button while the menu is on screen
 * @param onCloseRequest closes the menu
 */
@Composable
fun GameMenuScreen(
    callbacks: GameMenuCallbacks,
    revision: Int,
    target: GameDownloadTarget,
    versionLine: String,
    onBackHandlerChanged: ((() -> Unit)?) -> Unit,
    onCloseRequest: () -> Unit
) {
    val context = LocalContext.current
    val palette = rememberGameMenuPalette()
    // Read through the state, not remembered: the accounts are loaded from disk when the menu
    // opens, and the panel has to fill in as soon as they arrive.
    val account = PojavAccountBridge.current
    var page by remember { mutableStateOf(GameMenuPage.MAIN) }
    var choosingInviteRecipient by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    // The switch's own copy of the setting.
    //
    // `callbacks.isFpsCounterOn()` is an ordinary function call on a plain object, so Compose has
    // nothing to observe: flipping the switch changed the game's readout but not the switch, which
    // went on drawing the old position. A player reads a switch that does not move as one that does
    // not work. This is also the only value the row draws, so it cannot disagree with itself.
    var fpsOverlayOn by remember { mutableStateOf(callbacks.isFpsCounterOn()) }
    // Re-read when the menu is opened: the A overlay has its own switch for the same readout, and
    // a value opened hours ago would be a stale answer.
    LaunchedEffect(revision) { fpsOverlayOn = callbacks.isFpsCounterOn() }

    LaunchedEffect(revision) {
        page = GameMenuPage.MAIN
        choosingInviteRecipient = false
        shown = false
        shown = true
    }

    // The back button walks out of the downloader before it closes the menu.
    DisposableEffect(page) {
        onBackHandlerChanged {
            if (page == GameMenuPage.MAIN) onCloseRequest() else page = GameMenuPage.MAIN
        }
        onDispose { onBackHandlerChanged(null) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.scrim)
            .pointerInput(Unit) {
                // Consume background touches without creating a focusable clickable node that
                // could steal IME focus from native EditText / Compose inputs inside sub-pages.
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                    }
                }
            }
    ) {
        when (page) {
            GameMenuPage.SOCIALS -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AerixSpacing.mdPlus, vertical = AerixSpacing.sm)
            ) {
                GameSocialsScreen(
                    accent = palette.accent,
                    chooseInviteRecipient = choosingInviteRecipient,
                    onBack = { page = GameMenuPage.MAIN }
                )
            }
            GameMenuPage.DOWNLOADS -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AerixSpacing.mdPlus, vertical = AerixSpacing.smPlus)
            ) {
                GameDownloadsScreen(
                    target = target,
                    accent = palette.accent,
                    onBack = { page = GameMenuPage.MAIN },
                    onStorageProblem = { callbacks.onRequestStoragePermission() }
                )
            }
            GameMenuPage.WORLD_SHARING -> Box(
                modifier = Modifier.fillMaxSize().padding(horizontal = AerixSpacing.mdPlus, vertical = AerixSpacing.sm)
            ) {
                GameWorldSharingScreen(target = target, accent = palette.accent, onBack = { page = GameMenuPage.MAIN },
                    onResumeGame = callbacks::onResumeGame, onOpenChats = {
                        choosingInviteRecipient = true
                        page = GameMenuPage.SOCIALS
                    })
            }
            GameMenuPage.MUSIC -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AerixSpacing.mdPlus, vertical = AerixSpacing.sm)
            ) {
                net.kdt.pojavlaunch.aerix.music.InGameMusicPanel(
                    accent = palette.accent,
                    modifier = Modifier.fillMaxSize(),
                    onBack = { page = GameMenuPage.MAIN }
                )
            }
            GameMenuPage.BOOSTER -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AerixSpacing.mdPlus, vertical = AerixSpacing.sm)
            ) {
                GameBoosterScreen(
                    accent = palette.accent,
                    onBack = { page = GameMenuPage.MAIN }
                )
            }
            GameMenuPage.MAIN -> AnimatedVisibility(
                visible = shown,
                enter = fadeIn(tween(140)) + scaleIn(tween(180), initialScale = 0.97f),
                exit = fadeOut(tween(100))
            ) {
                GameMenuMainPage(
                    callbacks = callbacks,
                    palette = palette,
                    account = account,
                    versionLine = versionLine,
                    fpsOverlayOn = fpsOverlayOn,
                    onToggleFpsOverlay = { enabled ->
                        fpsOverlayOn = enabled
                        callbacks.onToggleFpsCounter(enabled)
                    },
                    onCloseRequest = onCloseRequest,
                    onOpenDownloads = { page = GameMenuPage.DOWNLOADS },
                    onOpenSocials = { choosingInviteRecipient = false; page = GameMenuPage.SOCIALS },
                    onOpenWorldSharing = { page = GameMenuPage.WORLD_SHARING },
                    onOpenMusic = { page = GameMenuPage.MUSIC },
                    onOpenBooster = { page = GameMenuPage.BOOSTER }
                )
            }
        }
    }
}

@Composable
private fun GameMenuMainPage(
    callbacks: GameMenuCallbacks,
    palette: GameMenuPalette,
    account: AerixAccount?,
    versionLine: String,
    fpsOverlayOn: Boolean,
    onToggleFpsOverlay: (Boolean) -> Unit,
    onCloseRequest: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSocials: () -> Unit,
    onOpenWorldSharing: () -> Unit,
    onOpenMusic: () -> Unit,
    onOpenBooster: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val compact = maxHeight < 480.dp
        val columnWidth = maxWidth.coerceAtMost(1000.dp)
        val rowHeight = if (compact) 46.dp else 52.dp
        Column(
            modifier = Modifier
                .width(columnWidth)
                .fillMaxHeight()
                .padding(horizontal = AerixSpacing.mdPlus, vertical = AerixSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md)
            ) {
                // Left half: the actions, starting with the two that matter most - back to the
                // game, then the log. Everything is a full-width row, tall enough to hit.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(AerixSpacing.xs)
                ) {
                    CompactMenuButton(
                        label = stringResource(R.string.aerix_ingame_menu_resume),
                        iconRes = R.drawable.aerix_ic_play_arrow_filled,
                        color = palette.resume,
                        compact = compact,
                        height = rowHeight,
                        emphasized = true,
                        onClick = callbacks::onResumeGame
                    )
                    // The frame rate readout is the one thing a player flips mid-game and then
                    // looks at immediately, so it sits under Resume rather than at the end of a
                    // scrolling list where the fold hides it.
                    SwitchRow(
                        label = stringResource(R.string.aerix_ingame_menu_fps_counter),
                        iconRes = R.drawable.ic_px_fps,
                        accent = palette.accent,
                        compact = compact,
                        height = rowHeight,
                        checked = fpsOverlayOn,
                        onToggle = onToggleFpsOverlay,
                        description = stringResource(R.string.aerix_ingame_menu_fps_counter_hint)
                    )
                    CompactMenuButton(
                        label = stringResource(R.string.aerix_ingame_menu_logs),
                        iconRes = R.drawable.aerix_ic_terminal_outlined,
                        color = palette.tiles[4],
                        compact = compact,
                        height = rowHeight,
                        onClick = { onCloseRequest(); callbacks.onLogOutput() }
                    )
                    CompactMenuButton(
                        label = stringResource(R.string.aerix_ingame_menu_controls),
                        iconRes = R.drawable.aerix_ic_touch_app_outlined,
                        color = palette.tiles[0],
                        compact = compact,
                        height = rowHeight,
                        onClick = { onCloseRequest(); callbacks.onCustomControls() }
                    )
                    CompactMenuButton(
                        label = stringResource(R.string.aerix_ingame_menu_keycode),
                        iconRes = R.drawable.aerix_ic_keyboard_outlined,
                        color = palette.tiles[1],
                        compact = compact,
                        height = rowHeight,
                        onClick = { onCloseRequest(); callbacks.onSendCustomKey() }
                    )
                    CompactMenuButton(
                        label = stringResource(R.string.aerix_ingame_menu_quick_settings),
                        iconRes = R.drawable.aerix_ic_settings_filled,
                        color = palette.tiles[2],
                        compact = compact,
                        height = rowHeight,
                        onClick = { onCloseRequest(); callbacks.onQuickSettings() }
                    )
                    // The performance deck, right where the player is already flipping switches.
                    CompactMenuButton(
                        label = stringResource(R.string.aerix_ingame_menu_booster),
                        iconRes = R.drawable.ic_px_speed,
                        color = palette.accent,
                        compact = compact,
                        height = rowHeight,
                        onClick = onOpenBooster
                    )
                    CompactMenuButton(
                        label = stringResource(R.string.aerix_home_quick_socials),
                        iconRes = R.drawable.aerix_ic_people,
                        color = palette.tiles[4],
                        compact = compact,
                        height = rowHeight,
                        badgeCount = net.kdt.pojavlaunch.aerix.social.SocialBackend.totalActionableBadge,
                        onClick = onOpenSocials
                    )
                    CompactMenuButton(
                        label = "World Sharing",
                        iconRes = R.drawable.aerix_ic_public,
                        color = palette.tiles[3],
                        compact = compact,
                        height = rowHeight,
                        onClick = onOpenWorldSharing
                    )
                    CompactMenuButton(
                        label = stringResource(R.string.aerix_ingame_menu_downloads),
                        iconRes = R.drawable.aerix_ic_cloud_download,
                        color = palette.tiles[3],
                        compact = compact,
                        height = rowHeight,
                        onClick = onOpenDownloads
                    )
                    CompactMenuButton(
                        label = if (net.kdt.pojavlaunch.recording.RecordingState.isActive()) "Stop recording" else "Screen recorder",
                        iconRes = R.drawable.aerix_ic_record,
                        color = palette.tiles[0],
                        compact = compact,
                        height = rowHeight,
                        onClick = { onCloseRequest(); callbacks.onScreenRecorder() }
                    )
                    CompactMenuButton(
                        label = net.kdt.pojavlaunch.aerix.music.AerixMusicController.playbackState.currentTrack?.let {
                            "Music · ${it.title}"
                        } ?: "Music",
                        iconRes = R.drawable.aerix_ic_music_note,
                        color = palette.tiles[2],
                        compact = compact,
                        height = rowHeight,
                        onClick = onOpenMusic
                    )
                    CompactMenuButton(
                        label = stringResource(R.string.aerix_ingame_menu_force_close),
                        iconRes = R.drawable.aerix_ic_close,
                        color = palette.tiles[5],
                        compact = compact,
                        height = rowHeight,
                        onClick = { onCloseRequest(); callbacks.onForceCloseGame() }
                    )
                    CompactMenuButton(
                        label = stringResource(R.string.aerix_ingame_menu_tap_key),
                        iconRes = R.drawable.aerix_ic_keyboard_outlined,
                        color = palette.tiles[1],
                        compact = compact,
                        height = rowHeight,
                        onClick = { onCloseRequest(); callbacks.onOpenKeyTap() }
                    )
                    LoadingWallpaperRow(accent = palette.accent, compact = compact, height = rowHeight)
                }

                // Right half: the title, then the character the game is running as.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MenuHeader(compact = compact, versionLine = versionLine)
                    Spacer(Modifier.height(AerixSpacing.sm))
                    AccountStage(
                        account = account,
                        accent = palette.accent,
                        compact = compact,
                        callbacks = callbacks,
                        onCloseRequest = onCloseRequest,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(AerixSpacing.sm))
            MenuBottomBar(compact = compact, onClose = onCloseRequest)
        }
    }
}

@Composable
private fun MenuHeader(compact: Boolean, versionLine: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            painter = painterResource(R.drawable.ic_aerix_mark),
            contentDescription = null,
            modifier = Modifier.size(if (compact) 36.dp else 46.dp)
        )
        Spacer(Modifier.height(AerixSpacing.xs))
        Text(
            text = stringResource(R.string.aerix_ingame_menu_title),
            color = AerixSurface.textPrimary,
            fontSize = if (compact) 18.sp else 22.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.aerix_ingame_menu_subtitle, versionLine),
            color = AerixSurface.textMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * The switch for the wallpaper behind the game while it starts.
 *
 * It is here, in the Aerix menu, because that is the one screen the player can open during those
 * first seconds - which means it can be flipped while the game is still booting and the change
 * lands immediately, rather than on the next launch.
 */
/**
 * A switch row in the same shape as the wallpaper one, for settings that are not the wallpaper's.
 *
 * The FPS readout is the launcher's own preference (`show_fps`), not an Aerix-only switch: it is the
 * same value the launcher's video options and the Aerix Client overlay tile drive. Sharing one value
 * is the point - a player who turns it on here must not find it off there.
 */
@Composable
private fun SwitchRow(
    label: String,
    iconRes: Int,
    accent: Color,
    compact: Boolean,
    height: Dp,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    description: String? = null
) {
    val shape = RoundedCornerShape(AerixRadii.controlSmall)
    fun apply(value: Boolean) = onToggle(value)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(accent.copy(alpha = 0.10f))
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .bringFocusedItemIntoView()
            .semantics {
                // A switch row is one line, so there is no room for a hint under it. The sentence
                // goes where it stays reachable instead of becoming text nothing draws.
                if (description != null) stateDescription = description
            }
            .clickable(role = Role.Switch) { apply(!checked) }
            .padding(horizontal = AerixSpacing.smPlus),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 28.dp else 32.dp)
                .clip(RoundedCornerShape(AerixRadii.compact))
                .background(accent.copy(alpha = 0.24f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(if (compact) 16.dp else 18.dp)
            )
        }
        Spacer(Modifier.width(AerixSpacing.sm))
        Text(
            text = label,
            color = AerixSurface.textPrimary,
            fontSize = if (compact) 11.sp else 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Switch(
            modifier = Modifier.bringFocusedItemIntoView(),
            checked = checked,
            onCheckedChange = { apply(it) },
            colors = SwitchDefaults.colors(
                checkedThumbColor = AerixSurface.onAccent,
                checkedTrackColor = accent,
                uncheckedThumbColor = AerixSurface.textSecondary,
                uncheckedTrackColor = AerixSurface.panelTrack,
                uncheckedBorderColor = AerixSurface.borderSoft
            )
        )
    }
}

@Composable
private fun LoadingWallpaperRow(accent: Color, compact: Boolean, height: Dp) {
    val context = LocalContext.current
    val checked = AerixPreferences.loadingWallpaper
    val shape = RoundedCornerShape(AerixRadii.controlSmall)

    fun apply(value: Boolean) {
        AerixPreferences.saveLoadingWallpaper(value)
        AerixLoadingWallpaper.refresh(context)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(accent.copy(alpha = 0.10f))
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .bringFocusedItemIntoView()
            .clickable(role = Role.Switch) { apply(!checked) }
            .padding(horizontal = AerixSpacing.smPlus),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 28.dp else 32.dp)
                .clip(RoundedCornerShape(AerixRadii.compact))
                .background(accent.copy(alpha = 0.24f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.aerix_ic_wallpaper),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(if (compact) 16.dp else 18.dp)
            )
        }
        Spacer(Modifier.width(AerixSpacing.sm))
        Text(
            text = stringResource(R.string.aerix_ingame_menu_loading_wallpaper),
            color = AerixSurface.textPrimary,
            fontSize = if (compact) 11.sp else 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Switch(
            modifier = Modifier.bringFocusedItemIntoView(),
            checked = checked,
            onCheckedChange = { apply(it) },
            colors = SwitchDefaults.colors(
                checkedThumbColor = AerixSurface.onAccent,
                checkedTrackColor = accent,
                uncheckedThumbColor = AerixSurface.textSecondary,
                uncheckedTrackColor = AerixSurface.panelTrack,
                uncheckedBorderColor = AerixSurface.borderSoft
            )
        )
    }
}

@Composable
private fun CompactMenuButton(
    label: String,
    iconRes: Int,
    color: Color,
    compact: Boolean,
    height: Dp,
    onClick: () -> Unit,
    emphasized: Boolean = false,
    badgeCount: Int = 0
) {
    val shape = RoundedCornerShape(AerixRadii.control)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "compactButton")
    val onColor = if (emphasized && color.luminance() > 0.45f) AerixSurface.canvas else AerixSurface.textPrimary
    val background = if (emphasized) color.copy(alpha = 0.92f) else color.copy(alpha = 0.12f)
    val outline = if (emphasized) color else color.copy(alpha = 0.38f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(background)
            .border(1.dp, outline, shape)
            .bringFocusedItemIntoView()
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = AerixSpacing.smPlus),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 28.dp else 32.dp)
                .clip(RoundedCornerShape(AerixRadii.compact))
                .background(
                    if (emphasized) onColor.copy(alpha = 0.14f) else color.copy(alpha = 0.24f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (emphasized) onColor else color,
                modifier = Modifier.size(if (compact) 16.dp else 18.dp)
            )
        }
        Spacer(Modifier.width(AerixSpacing.smPlus))
        Text(
            text = label,
            color = onColor,
            fontSize = if (compact) 12.sp else 13.5.sp,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(AerixSurface.danger)
                    .padding(horizontal = 6.dp, vertical = 1.5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else "$badgeCount",
                    color = AerixSurface.canvas,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun MenuBottomBar(
    compact: Boolean,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(if (compact) 32.dp else 36.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, AerixSurface.borderSoft, CircleShape)
                .clickable(role = Role.Button, onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.aerix_ic_close),
                contentDescription = stringResource(R.string.aerix_ingame_menu_close),
                tint = AerixSurface.textPrimary,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/**
 * The right half of the menu: the character the game is running as.
 *
 * The figure is the player's own skin, the cape and the Wide/Slim model included, and it turns
 * through a full 360° under a horizontal drag - with a little momentum, so a flick keeps it
 * spinning and settles.
 *
 * Under it, the name - tap it to see the other accounts, and to switch to one of them - and under
 * that, the way this account signed in.
 */
@Composable
private fun AccountStage(
    account: AerixAccount?,
    accent: Color,
    compact: Boolean,
    callbacks: GameMenuCallbacks,
    onCloseRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showPicker by remember { mutableStateOf(false) }
    /** The account waiting on the restart confirmation. */
    var pendingSwitch by remember { mutableStateOf<AerixAccount?>(null) }
    var azimuth by remember(account?.username) { mutableFloatStateOf(28f) }
    val scope = rememberCoroutineScope()
    val tracker = remember(account?.username) { VelocityTracker() }
    var flingJob by remember(account?.username) { mutableStateOf<Job?>(null) }
    val shape = RoundedCornerShape(AerixRadii.cardLarge)
    val name = account?.username ?: stringResource(R.string.aerix_ingame_menu_no_account)

    Column(
        modifier = modifier
            .clip(shape)
            .background(AerixSurface.panelTrack.copy(alpha = 0.45f))
            .border(1.dp, AerixSurface.borderSoft, shape)
            .padding(AerixSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(AerixRadii.control))
                .pointerInput(account?.username) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            flingJob?.cancel()
                            flingJob = null
                            tracker.resetTracking()
                        },
                        onDragEnd = {
                            val release = tracker.calculateVelocity().x * GAME_DOLL_DEG_PER_PX
                            flingJob?.cancel()
                            if (abs(release) < GAME_DOLL_FLING_MIN) {
                                flingJob = null
                                return@detectHorizontalDragGestures
                            }
                            flingJob = scope.launch {
                                var velocity = release
                                var lastFrame = withFrameNanos { it }
                                while (abs(velocity) > GAME_DOLL_FLING_STOP) {
                                    val now = withFrameNanos { it }
                                    val dt = ((now - lastFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
                                    lastFrame = now
                                    azimuth = (azimuth + velocity * dt).mod(360f)
                                    velocity *= exp(-GAME_DOLL_FLING_FRICTION * dt)
                                }
                                flingJob = null
                            }
                        },
                        onDragCancel = {
                            flingJob?.cancel()
                            flingJob = null
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            tracker.addPosition(change.uptimeMillis, change.position)
                            azimuth = (azimuth + dragAmount * GAME_DOLL_DEG_PER_PX).mod(360f)
                        }
                    )
                }
        ) {
            // A soft halo behind the figure so it stands off the glass.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .let { m ->
                        // Solid themes go flat: no halo, one wash.
                        if (AerixSolidTheme.isSolid()) m.background(accent.copy(alpha = 0.10f))
                        else m.background(
                            Brush.radialGradient(
                                listOf(accent.copy(alpha = 0.18f), Color.Transparent)
                            )
                        )
                    }
            )
            AerixSkinPreview3D(
                account = account,
                azimuth = azimuth.roundToInt(),
                interactionEnabled = false,
                modifier = Modifier.fillMaxSize()
            )
            Text(
                text = stringResource(R.string.aerix_ingame_menu_rotate_hint),
                color = AerixSurface.textMuted,
                fontSize = 9.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = AerixSpacing.xxs)
            )
        }

        Spacer(Modifier.height(AerixSpacing.xs))

        // The name. Tapping it is how the player asks to be somebody else.
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(AerixRadii.controlSmall))
                .clickable(role = Role.Button) { showPicker = true }
                .padding(horizontal = AerixSpacing.sm, vertical = AerixSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = name,
                color = AerixSurface.textPrimary,
                fontSize = if (compact) 13.sp else 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(AerixSpacing.xs))
            Icon(
                painter = painterResource(R.drawable.aerix_ic_arrow_drop_down_rounded),
                contentDescription = stringResource(R.string.aerix_ingame_menu_switch_account),
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
        }

        // How this account signed in: Microsoft, Ely.by or offline.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            AuthIcon(account?.authType, accent)
            Spacer(Modifier.width(AerixSpacing.xs))
            Text(
                text = authLabel(account?.authType),
                color = AerixSurface.textMuted,
                fontSize = if (compact) 10.sp else 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }

    if (showPicker) {
        AccountPickerDialog(
            accounts = PojavAccountBridge.accounts,
            currentKey = account?.key,
            accent = accent,
            onDismiss = { showPicker = false },
            onPick = { picked ->
                showPicker = false
                // Picking the account that is already signed in changes nothing.
                if (picked.key != account?.key) pendingSwitch = picked
            }
        )
    }

    if (pendingSwitch != null) {
        val picked = pendingSwitch!!
        AlertDialog(
            onDismissRequest = { pendingSwitch = null },
            title = {
                Text(
                    text = stringResource(R.string.aerix_ingame_menu_switch_restart_title),
                    color = AerixSurface.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.aerix_ingame_menu_switch_restart,
                        account?.username ?: "",
                        picked.username
                    ),
                    color = AerixSurface.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingSwitch = null
                    onCloseRequest()
                    callbacks.onSwitchAccount(picked)
                }) {
                    Text(stringResource(R.string.aerix_ingame_menu_switch_restart_confirm), color = accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingSwitch = null }) {
                    Text(
                        text = stringResource(R.string.aerix_ingame_menu_switch_restart_cancel),
                        color = AerixSurface.textSecondary
                    )
                }
            }
        )
    }
}

@Composable
private fun AuthIcon(authType: AuthType?, accent: Color) {
    val iconRes = when (authType) {
        AuthType.MICROSOFT -> R.drawable.ic_auth_ms
        AuthType.ELY_BY -> R.drawable.ic_auth_elyby
        else -> R.drawable.aerix_ic_person_outlined
    }
    // The Microsoft and Ely.by marks keep their own colours; only the generic person
    // glyph is tinted with the accent.
    Icon(
        painter = painterResource(iconRes),
        contentDescription = null,
        tint = if (authType == AuthType.LOCAL || authType == null) accent.copy(alpha = 0.85f)
        else Color.Unspecified,
        modifier = Modifier.size(13.dp)
    )
}

@Composable
private fun authLabel(authType: AuthType?): String = when (authType) {
    AuthType.MICROSOFT -> stringResource(R.string.aerix_accounts_type_microsoft)
    AuthType.ELY_BY -> stringResource(R.string.aerix_accounts_type_elyby)
    AuthType.AERIX -> "Aerix Auth"
    AuthType.LOCAL -> stringResource(R.string.aerix_accounts_type_local)
    null -> stringResource(R.string.aerix_ingame_menu_no_account)
}

/**
 * The accounts already made, so the player can pick who to be next.
 *
 * The game in front of them is already signed in and cannot change its session, so a pick is
 * answered with a restart confirmation: the launcher comes back up as that account and starts the
 * game again.
 */
@Composable
private fun AccountPickerDialog(
    accounts: List<AerixAccount>,
    currentKey: String?,
    accent: Color,
    onDismiss: () -> Unit,
    onPick: (AerixAccount) -> Unit
) {
    val shape = RoundedCornerShape(AerixRadii.control)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.aerix_accounts_title),
                color = AerixSurface.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (accounts.isEmpty()) {
                Text(
                    text = stringResource(R.string.aerix_accounts_empty),
                    color = AerixSurface.textSecondary
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((minOf(accounts.size, 4) * 56).dp) // keep the dialog inside the screen
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(AerixSpacing.xs)
                ) {
                    accounts.forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(shape)
                                .background(
                                    if (entry.key == currentKey) accent.copy(alpha = 0.14f)
                                    else AerixSurface.panelTrack.copy(alpha = 0.45f)
                                )
                                .border(
                                    1.dp,
                                    if (entry.key == currentKey) accent.copy(alpha = 0.45f)
                                    else AerixSurface.borderSoft,
                                    shape
                                )
                                .bringFocusedItemIntoView()
                                .clickable(role = Role.Button) { onPick(entry) }
                                .padding(horizontal = AerixSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val face = entry.face
                            if (face != null) {
                                Image(
                                    bitmap = face,
                                    contentDescription = null,
                                    modifier = Modifier.size(26.dp).clip(CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = entry.username.take(1).uppercase(),
                                        color = accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(Modifier.width(AerixSpacing.sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.username,
                                    color = AerixSurface.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = authLabel(entry.authType),
                                    color = AerixSurface.textMuted,
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                            }
                            if (entry.key == currentKey) {
                                Text(
                                    text = stringResource(R.string.aerix_accounts_current),
                                    color = accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.aerix_account_cancel), color = accent)
            }
        }
    )
}

private const val GAME_DOLL_DEG_PER_PX = 0.45f
private const val GAME_DOLL_FLING_FRICTION = 5f
private const val GAME_DOLL_FLING_MIN = 60f
private const val GAME_DOLL_FLING_STOP = 20f
