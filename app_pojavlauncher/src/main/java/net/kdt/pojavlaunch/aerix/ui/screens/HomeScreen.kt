/*
 * Aerix Launcher UI layer for PojavLauncher.
 * Ported from mirai-launcher- (Zalith Launcher 2 fork):
 *   MiraiLauncher/src/main/java/com/movtery/zalithlauncher/ui/screens/content/LauncherScreen.kt
 *     (LauncherScreen, ActionMenuCardContent, VersionsContent)
 *   MiraiLauncher/src/main/java/com/movtery/zalithlauncher/ui/screens/content/home/MiraiHomeDashboard.kt
 *     (MiraiHomeDashboard, WideHomeDashboard, CompactHomeDashboard, LiquidHomeHero, ActiveWorldPanel,
 *      TaskSummaryPanel, RecentWorldsPanel, RecentWorldRow, QuickToolsPanel, HomeToolAction)
 * Data comes from PojavInstanceBridge / PojavAccountBridge / PojavTaskBridge; PLAY goes through PojavLaunchBridge.
 * Zalith Launcher 2 Copyright (C) 2025 MovTery <movtery228@qq.com> and contributors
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

package net.kdt.pojavlaunch.aerix.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import net.kdt.pojavlaunch.aerix.bridge.AerixPreferences
import net.kdt.pojavlaunch.aerix.bridge.AerixLauncherUiStyle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.bridge.AerixInstance
import net.kdt.pojavlaunch.aerix.bridge.GameDownloadTarget
import net.kdt.pojavlaunch.aerix.bridge.PojavAccountBridge
import net.kdt.pojavlaunch.aerix.bridge.PojavInstanceBridge
import net.kdt.pojavlaunch.aerix.bridge.PojavLaunchBridge
import net.kdt.pojavlaunch.aerix.bridge.PojavNavigator
import net.kdt.pojavlaunch.aerix.bridge.PojavTaskBridge
import net.kdt.pojavlaunch.aerix.components.AerixImageWell
import net.kdt.pojavlaunch.aerix.components.AerixSkinPreview3D
import net.kdt.pojavlaunch.aerix.components.MetaPill
import net.kdt.pojavlaunch.aerix.components.QuickActionTile
import net.kdt.pojavlaunch.aerix.components.QuietEmptyState
import net.kdt.pojavlaunch.aerix.components.liquidGlass
import net.kdt.pojavlaunch.aerix.theme.AerixMetrics
import net.kdt.pojavlaunch.aerix.theme.AerixRadii
import net.kdt.pojavlaunch.aerix.guide.AerixGuideState
import net.kdt.pojavlaunch.aerix.guide.guideAnchor
import net.kdt.pojavlaunch.aerix.theme.AerixSpacing
import net.kdt.pojavlaunch.aerix.theme.AerixSolidTheme
import net.kdt.pojavlaunch.aerix.theme.AerixSurface
import net.kdt.pojavlaunch.aerix.theme.AerixThemeManager
import net.kdt.pojavlaunch.aerix.ui.AerixNav
import net.kdt.pojavlaunch.aerix.ui.LauncherSection
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

private const val ContentWeight = 7.4f
private const val ActionMenuWeight = 2.6f
private val ActionMenuOuterPadding = 12.dp

/** Degrees of doll rotation per pixel of horizontal drag (mirai LauncherScreen). */
private const val DOLL_DRAG_DEG_PER_PX = 0.45f
private const val DOLL_FLING_FRICTION = 5f
private const val DOLL_FLING_MIN_VELOCITY = 60f
private const val DOLL_FLING_STOP_VELOCITY = 20f

/**
 * "Fabric 1.16.5" - the loader and the version of the game it runs, never the loader's own
 * version. A loader id ("fabric-loader-0.16.10-1.16.5") carries both numbers, and the first one is
 * the loader's, so the Minecraft version has to be picked by shape: see
 * [GameDownloadTarget.minecraftVersionIn].
 */
private fun instanceVersionLabel(versionId: String, vanilla: String): String {
    val mcVersion = GameDownloadTarget.minecraftVersionIn(versionId) ?: versionId
    val loader = loaderLabel(versionId, vanilla)
    return if (loader == vanilla) mcVersion else "$loader $mcVersion"
}

private class HomeActions(
    val play: () -> Unit,
    val playInstance: (AerixInstance) -> Unit,
    val select: (AerixInstance) -> Unit,
    val edit: (AerixInstance) -> Unit,
    val create: () -> Unit,
    val socials: () -> Unit,
    val explore: () -> Unit,
    val library: () -> Unit,
    val files: () -> Unit,
    val controls: () -> Unit,
    val runJar: () -> Unit,
    val shareLogs: () -> Unit,
    val gamepad: () -> Unit,
    val content: () -> Unit,
    val downloads: () -> Unit,
    val fileManager: () -> Unit,
    val logs: () -> Unit,
    val accounts: () -> Unit,
    val aerixAccount: () -> Unit,
    val quickTools: () -> Unit,
    val instanceSelector: () -> Unit
)

@Composable
fun HomeScreen(activity: FragmentActivity, navigate: (LauncherSection) -> Unit) {
    LaunchedEffect(Unit) {
        PojavAccountBridge.ensureLoaded()
    }
    val instances = PojavInstanceBridge.instances
    val selected = PojavInstanceBridge.selected
    val jarLauncher = rememberLauncherForActivityResult(OpenDocumentWithExtension("jar")) { uri ->
        if (uri != null) PojavNavigator.runJar(activity, uri)
    }
    val actions = HomeActions(
        play = { PojavLaunchBridge.play(activity) },
        playInstance = { instance ->
            PojavInstanceBridge.select(instance)
            PojavLaunchBridge.play(activity)
        },
        select = { PojavInstanceBridge.select(it) },
        edit = { PojavInstanceBridge.edit(activity, it) },
        create = { AerixNav.navigate(LauncherSection.CREATE_INSTANCE) },
        socials = { navigate(LauncherSection.SOCIALS) },
        explore = { navigate(LauncherSection.DISCOVER) },
        library = { navigate(LauncherSection.LIBRARY) },
        files = { PojavInstanceBridge.openGameDirectory(activity) },
        controls = { PojavNavigator.openCustomControls(activity) },
        runJar = { if (PojavNavigator.canRunJar(activity)) jarLauncher.launch(null) },
        shareLogs = { PojavNavigator.shareLogs(activity) },
        gamepad = { PojavNavigator.openGamepadMapper(activity) },
        content = {
            selected?.let { PojavInstanceBridge.edit(activity, it) } ?: navigate(LauncherSection.LIBRARY)
        },
        downloads = { navigate(LauncherSection.DISCOVER) },
        fileManager = { navigate(LauncherSection.FILES) },
        logs = { navigate(LauncherSection.LOGS) },
        accounts = { navigate(LauncherSection.ACCOUNTS) },
        aerixAccount = { AerixNav.navigate(LauncherSection.AERIX_ACCOUNT) },
        quickTools = { navigate(LauncherSection.QUICK_TOOLS) },
        instanceSelector = { navigate(LauncherSection.INSTANCE_SELECTOR) }
    )

    // "The old UI" is this dashboard, and it is a different composition rather than the same one
    // with different padding: the utility tiles under YOUR SPACE, the active-world card, tasks and
    // recent worlds below them, and the docked 3D skin card with its own PLAY on the right. The
    // character stage that replaced it is the Clean skin. Reading the preference as Compose state is
    // what makes the switch repaint the home page on the spot, with no restart.
    if (AerixPreferences.uiStyle == AerixLauncherUiStyle.PREMIUM) {
        val accent = AerixThemeManager.currentAccent()
        val taskCount = PojavTaskBridge.taskCount
        val recent = remember(instances, selected) {
            instances.filterNot { it == selected }.take(8).ifEmpty { instances.take(8) }
        }
        Column(modifier = Modifier.fillMaxSize()) {
            // The switch stays on the page in both skins, so choosing the old look is never a trap.
            AerixUiStyleSwitch(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = AerixSpacing.mdPlus, end = AerixSpacing.mdPlus, top = AerixSpacing.xs)
            )
            ClassicHomeDashboard(
                selected = selected,
                instances = instances,
                recent = recent,
                count = instances.size,
                accent = accent,
                taskCount = taskCount,
                actions = actions
            )
        }
    } else {
        HomeCharacterStage(
            selected = selected,
            actions = actions,
            modifier = Modifier
                .fillMaxSize()
                .padding(start = AerixSpacing.mdPlus, end = AerixSpacing.xs, top = AerixSpacing.smPlus, bottom = AerixSpacing.smPlus)
        )
    }
}

/**
 * Home as it was before the character stage became the hero: Mirai's LauncherScreen split, the
 * content dashboard on the left (weight 7.4f) and the docked 3D skin [ActionMenuCard] on the right
 * (weight 2.6f) whenever the window is 500.dp wide or more. Inside the dashboard, landscape and at
 * least 720.dp wide gets [WideHomeDashboard]; anything smaller scrolls as [CompactHomeDashboard].
 */
@Composable
private fun ClassicHomeDashboard(
    selected: AerixInstance?,
    instances: List<AerixInstance>,
    recent: List<AerixInstance>,
    count: Int,
    accent: Color,
    taskCount: Int,
    actions: HomeActions
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val showActionMenu = maxWidth >= 500.dp
        Row(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(if (showActionMenu) ContentWeight else 1f)
                    .fillMaxHeight()
                    .padding(start = AerixSpacing.mdPlus, end = AerixSpacing.smCompact, top = AerixSpacing.smPlus)
            ) {
                if (maxWidth >= 720.dp && maxWidth > maxHeight) {
                    WideHomeDashboard(selected, recent, count, accent, taskCount, actions)
                } else {
                    CompactHomeDashboard(selected, recent, count, accent, taskCount, actions)
                }
            }
            if (showActionMenu) {
                ActionMenuCard(
                    selected = selected,
                    instances = instances,
                    actions = actions,
                    modifier = Modifier
                        .guideAnchor(AerixGuideState.PLAY)
                        .weight(ActionMenuWeight)
                        .fillMaxHeight()
                        .padding(
                            top = ActionMenuOuterPadding,
                            bottom = ActionMenuOuterPadding,
                            end = ActionMenuOuterPadding
                        )
                )
            }
        }
    }
}

/** The Clean skin's home: the 360° character is the hero, with instance selection and Play
 * directly below it. Everything else lives in the utility rails and their destinations. The Premium
 * skin renders [ClassicHomeDashboard] instead - see [HomeScreen]. */
@Composable
private fun HomeCharacterStage(
    selected: AerixInstance?,
    actions: HomeActions,
    modifier: Modifier = Modifier
) {
    val account = PojavAccountBridge.current
    val accent = AerixThemeManager.currentAccent()
    val vanilla = stringResource(R.string.aerix_home_vanilla)
    var dollAzimuth by remember(account?.username) { mutableFloatStateOf(28f) }
    val flingScope = rememberCoroutineScope()
    val velocityTracker = remember(account?.username) { VelocityTracker() }
    var flingJob by remember(account?.username) { mutableStateOf<Job?>(null) }
    val versionLabel = remember(selected, vanilla) {
        selected?.let { instanceVersionLabel(it.versionId, vanilla) } ?: "Choose a Minecraft instance"
    }
    // Premium UI is the older, heavier skin - wide glass stage, pill buttons, generous padding.
    // Clean UI is the newer flat one: the same controls, tighter rows, smaller stage. Reading the
    // preference as Compose state is what makes the switch take effect on the spot.
    val clean = AerixPreferences.uiStyle == AerixLauncherUiStyle.CLEAN
    val stageGap by animateDpAsState(if (clean) AerixSpacing.xs else AerixSpacing.sm, label = "stageGap")
    val stagePadding by animateDpAsState(if (clean) AerixSpacing.xs else AerixSpacing.smPlus, label = "stagePadding")
    val buttonHeight by animateDpAsState(if (clean) 40.dp else 46.dp, label = "playHeight")
    val buttonRadius by animateDpAsState(if (clean) 14.dp else 999.dp, label = "playRadius")
    val panelAlpha by animateFloatAsState(if (clean) 0.55f else 0.8f, label = "panelAlpha")

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(stageGap)
    ) {
        AerixUiStyleSwitch(
            modifier = Modifier.fillMaxWidth().padding(horizontal = stagePadding, vertical = AerixSpacing.xxs)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = stagePadding, vertical = AerixSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(if (clean) "CHARACTER" else "YOUR CHARACTER", color = AerixSurface.textSecondary,
                    fontSize = if (clean) 9.sp else 10.sp,
                    fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
                Text(account?.username ?: "Aerix", color = AerixSurface.textPrimary,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Surface(
                onClick = actions.accounts,
                shape = RoundedCornerShape(999.dp),
                color = if (account == null) accent.copy(alpha = 0.16f) else AerixSurface.panel.copy(alpha = 0.8f),
                border = BorderStroke(AerixSpacing.hairline, if (account == null) accent.copy(alpha = 0.7f) else AerixSurface.borderSoft)
            ) {
                Text(
                    if (account == null) "ADD MINECRAFT ACCOUNT" else "DRAG TO ROTATE",
                    color = if (account == null) accent else AerixSurface.textSecondary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = AerixSpacing.smPlus)
                .clipToBounds()
                .let { if (AerixSolidTheme.isSolid()) it else it.drawWithCache {
                    val glow = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.18f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.58f),
                        radius = size.minDimension * 0.54f
                    )
                    onDrawBehind { drawRect(glow) }
                } }
                .pointerInput(account?.username) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            flingJob?.cancel()
                            flingJob = null
                            velocityTracker.resetTracking()
                        },
                        onDragEnd = {
                            val releaseVelocity = -velocityTracker.calculateVelocity().x * DOLL_DRAG_DEG_PER_PX
                            flingJob?.cancel()
                            if (abs(releaseVelocity) < DOLL_FLING_MIN_VELOCITY) {
                                flingJob = null
                                return@detectHorizontalDragGestures
                            }
                            flingJob = flingScope.launch {
                                var velocity = releaseVelocity
                                var lastFrame = withFrameNanos { it }
                                while (abs(velocity) > DOLL_FLING_STOP_VELOCITY) {
                                    ensureActive()
                                    val now = withFrameNanos { it }
                                    val dt = ((now - lastFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
                                    lastFrame = now
                                    dollAzimuth = (dollAzimuth + velocity * dt).mod(360f)
                                    velocity *= exp(-DOLL_FLING_FRICTION * dt)
                                }
                                flingJob = null
                            }
                        },
                        onDragCancel = { flingJob?.cancel(); flingJob = null },
                        onHorizontalDrag = { change, dragAmount ->
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            dollAzimuth = (dollAzimuth - dragAmount * DOLL_DRAG_DEG_PER_PX).mod(360f)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            AerixSkinPreview3D(
                account = account,
                azimuth = dollAzimuth.roundToInt(),
                interactionEnabled = false,
                useClientCape = true,
                showOfficialCape = true,
                animationName = "NewIdle",
                cameraDistance = 48,
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = stagePadding),
            shape = RoundedCornerShape(AerixRadii.cardSmall),
            color = AerixSurface.panel.copy(alpha = panelAlpha),
            border = BorderStroke(AerixSpacing.hairline, AerixSurface.borderSoft),
            onClick = actions.instanceSelector
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = AerixSpacing.smPlus, vertical = AerixSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(painterResource(R.drawable.aerix_ic_videogame_asset_outlined), contentDescription = null,
                    tint = accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(AerixSpacing.xs))
                Text(selected?.name ?: "Select instance", color = AerixSurface.textPrimary,
                    fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(AerixSpacing.xs))
                Text(versionLabel, color = accent, fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = stagePadding).height(buttonHeight)
                .guideAnchor(AerixGuideState.PLAY),
            shape = RoundedCornerShape(buttonRadius),
            color = accent,
            contentColor = AerixSurface.onAccent,
            onClick = if (selected != null) actions.play else actions.instanceSelector
        ) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center) {
                Text("PLAY", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold,
                    color = AerixSurface.onAccent)
                Spacer(Modifier.width(AerixSpacing.xs))
                Icon(painterResource(R.drawable.aerix_ic_play_arrow_filled), contentDescription = "Play",
                    tint = AerixSurface.onAccent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * The docked right-hand card of [ClassicHomeDashboard]: the 3D rotatable skin stage, an instance
 * menu and the PLAY button. [HomeCharacterStage] is the other skin's take on the same controls.
 */
@Composable
private fun ActionMenuCard(
    selected: AerixInstance?,
    instances: List<AerixInstance>,
    actions: HomeActions,
    modifier: Modifier = Modifier
) {
    val account = PojavAccountBridge.current
    val accent = AerixThemeManager.currentAccent()
    val vanilla = stringResource(R.string.aerix_home_vanilla)
    var dollAzimuth by remember(account?.username) { mutableFloatStateOf(28f) }
    val flingScope = rememberCoroutineScope()
    val dollVelocityTracker = remember(account?.username) { VelocityTracker() }
    var dollFlingJob by remember(account?.username) { mutableStateOf<Job?>(null) }
    var showInstanceMenu by remember { mutableStateOf(false) }

    // The loader and the version of the game: "Fabric 1.16.5". The loader's own version
    // ("0.16.10") is not what the player picked and does not belong on the card.
    val versionSubtitle = remember(selected, vanilla) {
        when {
            selected == null -> "Select Instance"
            loaderLabel(selected.versionId, vanilla) == vanilla ->
                "Minecraft ${GameDownloadTarget.minecraftVersionIn(selected.versionId) ?: selected.versionId}"
            else -> instanceVersionLabel(selected.versionId, vanilla)
        }
    }

    Surface(
        modifier = modifier.liquidGlass(shape = RoundedCornerShape(AerixRadii.card), strength = 0.75f),
        shape = RoundedCornerShape(AerixRadii.card),
        color = AerixSurface.panel,
        border = BorderStroke(AerixSpacing.hairline, AerixSurface.borderSoft)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 3D Skin & Cape Stage on Dark Pedestal (Mirai LauncherScreen ActionMenuCardContent)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = AerixSpacing.smCompact, start = AerixSpacing.sm, end = AerixSpacing.sm)
                    .clip(RoundedCornerShape(AerixRadii.control))
                    .pointerInput(actions) {
                        detectTapGestures(onTap = { actions.accounts() })
                    }
                    .pointerInput(account?.username) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                dollFlingJob?.cancel()
                                dollFlingJob = null
                                dollVelocityTracker.resetTracking()
                            },
                            onDragEnd = {
                                val releaseVelocity = -dollVelocityTracker.calculateVelocity().x * DOLL_DRAG_DEG_PER_PX
                                dollFlingJob?.cancel()
                                if (abs(releaseVelocity) < DOLL_FLING_MIN_VELOCITY) {
                                    dollFlingJob = null
                                    return@detectHorizontalDragGestures
                                }
                                dollFlingJob = flingScope.launch {
                                    var velocity = releaseVelocity
                                    var lastFrame = withFrameNanos { it }
                                    while (abs(velocity) > DOLL_FLING_STOP_VELOCITY) {
                                        ensureActive()
                                        val now = withFrameNanos { it }
                                        val dt = ((now - lastFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
                                        lastFrame = now
                                        dollAzimuth = (dollAzimuth + velocity * dt).mod(360f)
                                        velocity *= exp(-DOLL_FLING_FRICTION * dt)
                                    }
                                    dollFlingJob = null
                                }
                            },
                            onDragCancel = {
                                dollFlingJob?.cancel()
                                dollFlingJob = null
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                dollVelocityTracker.addPosition(change.uptimeMillis, change.position)
                                dollAzimuth = (dollAzimuth - dragAmount * DOLL_DRAG_DEG_PER_PX).mod(360f)
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                AerixSkinPreview3D(
                    account = account,
                    azimuth = dollAzimuth.roundToInt(),
                    interactionEnabled = false,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = AerixSpacing.mdPlus)
                )

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = (-4).dp),
                    shape = RoundedCornerShape(AerixRadii.compact),
                    color = AerixSurface.canvas,
                    border = BorderStroke(AerixSpacing.hairline, accent.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = account?.username ?: "+ Add Account",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (account != null) Color.White else accent,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = AerixSpacing.smPlus, vertical = AerixSpacing.tiny)
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AerixSpacing.sm)
            ) {
                // Compact 2-line Instance Selector Pill (Mirai VersionsContent)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AerixSpacing.smPlus)
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(AerixRadii.cardSmall),
                        color = AerixSurface.panel,
                        border = BorderStroke(AerixSpacing.hairline, AerixSurface.borderSoft),
                        onClick = {
                            if (instances.isNotEmpty()) showInstanceMenu = true else actions.library()
                        }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AerixSpacing.smPlus, vertical = AerixSpacing.smTight),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(AerixSpacing.xxs)
                        ) {
                            Text(
                                text = selected?.name ?: stringResource(R.string.aerix_home_no_active_world),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = versionSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showInstanceMenu,
                        onDismissRequest = { showInstanceMenu = false }
                    ) {
                        instances.forEach { instance ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(AerixSpacing.sm)
                                    ) {
                                        AerixImageWell(
                                            image = instance.icon,
                                            fallback = R.drawable.aerix_ic_videogame_asset_outlined,
                                            size = 24.dp,
                                            radius = AerixRadii.tiny
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(instance.name, fontWeight = FontWeight.Bold, maxLines = 1)
                                            Text(instance.versionId, style = MaterialTheme.typography.labelSmall, color = AerixSurface.textSecondary, maxLines = 1)
                                        }
                                    }
                                },
                                onClick = {
                                    actions.select(instance)
                                    showInstanceMenu = false
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Manage All Instances...",
                                    color = accent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            onClick = {
                                showInstanceMenu = false
                                actions.library()
                            }
                        )
                    }
                }

                // Vibrant Pill PLAY Button (Mirai VersionsContent)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AerixSpacing.smPlus)
                        .padding(bottom = AerixSpacing.smPlus)
                        .height(42.dp),
                    shape = RoundedCornerShape(AerixRadii.panel),
                    color = accent,
                    contentColor = AerixSurface.onAccent,
                    onClick = if (selected != null) actions.play else actions.create
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "PLAY",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = AerixSurface.onAccent
                        )
                        Spacer(Modifier.width(AerixSpacing.xs))
                        Icon(
                            painter = painterResource(R.drawable.aerix_ic_play_arrow_filled),
                            contentDescription = stringResource(R.string.aerix_home_play),
                            tint = AerixSurface.onAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WideHomeDashboard(
    selected: AerixInstance?,
    recent: List<AerixInstance>,
    count: Int,
    accent: Color,
    taskCount: Int,
    actions: HomeActions
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = AerixSpacing.smPlus),
        verticalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)
    ) {
        SameVersionNudgeStrip(selected = selected, accent = accent, onOpenSocials = actions.socials)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.57f),
            horizontalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)
        ) {
            // The hero banner is gone: the active world now opens the page, and everything that
            // used to sit below it moves up into the space it took.
            ActiveWorldPanel(selected, accent, actions, Modifier.weight(1.55f).fillMaxHeight())
            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)
            ) {
                TaskSummaryPanel(taskCount, accent, Modifier.height(74.dp))
                QuickToolsPanel(accent, actions, Modifier.weight(1f), scrollable = true)
            }
        }
        QuickTiles(count, accent, actions, Modifier.fillMaxWidth().height(78.dp), scrollable = false)
        AerixAccountHomeCard(accent, actions.aerixAccount)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.43f),
            horizontalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)
        ) {
            RecentWorldsPanel(recent, selected, accent, actions, Modifier.weight(1f).fillMaxHeight(), lazy = true)
        }
    }
}

@Composable
private fun CompactHomeDashboard(
    selected: AerixInstance?,
    recent: List<AerixInstance>,
    count: Int,
    accent: Color,
    taskCount: Int,
    actions: HomeActions
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = AerixSpacing.xxl),
        verticalArrangement = Arrangement.spacedBy(AerixSpacing.md)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(AerixSpacing.sm)) {
                SameVersionNudgeStrip(selected = selected, accent = accent, onOpenSocials = actions.socials)
                HomeSectionLabel(stringResource(R.string.aerix_home_your_space), null)
                QuickTiles(count, accent, actions, Modifier.fillMaxWidth(), scrollable = true)
            }
        }
        // On a phone the side action panel is collapsed, so the play step points at the world card here.
        item {
            ActiveWorldPanel(
                selected, accent, actions,
                Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .guideAnchor(AerixGuideState.PLAY)
            )
        }
        item { TaskSummaryPanel(taskCount, accent, Modifier.fillMaxWidth().height(74.dp)) }
        item { RecentWorldsPanel(recent, selected, accent, actions, Modifier.fillMaxWidth(), lazy = false) }
        item { QuickToolsPanel(accent, actions, Modifier.fillMaxWidth(), scrollable = false) }
        item { AerixAccountHomeCard(accent, actions.aerixAccount) }
    }
}

@Composable
private fun AerixAccountHomeCard(accent: Color, onClick: () -> Unit) {
    val signedIn = net.kdt.pojavlaunch.aerix.social.SocialBackend.signedIn
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(AerixRadii.card),
        color = AerixSurface.panelRaised,
        border = BorderStroke(AerixSpacing.hairline, accent.copy(alpha = 0.5f))
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.aerix_ic_person_outlined), contentDescription = null,
                tint = accent, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(if (signedIn) "Aerix account" else "Sign in to Aerix account",
                    color = AerixSurface.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("Minecraft name, skin & cape", color = AerixSurface.textSecondary, fontSize = 10.sp)
            }
            Text("›", color = accent, fontSize = 22.sp)
        }
    }
}

@Composable
private fun QuickTiles(count: Int, accent: Color, actions: HomeActions, modifier: Modifier, scrollable: Boolean) {
    val rowModifier = if (scrollable) modifier.horizontalScroll(rememberScrollState()) else modifier
    // The Socials tile tells you who is around without opening anything.
    val socialContext = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        net.kdt.pojavlaunch.aerix.social.SocialBackend.attach(socialContext)
        if (net.kdt.pojavlaunch.aerix.social.SocialBackend.signedIn) {
            net.kdt.pojavlaunch.aerix.social.SocialBackend.refreshFriends()
            net.kdt.pojavlaunch.aerix.social.SocialBackend.refreshParties()
            net.kdt.pojavlaunch.aerix.social.SocialBackend.refreshPartyInvites()
            net.kdt.pojavlaunch.aerix.social.SocialBackend.unreadCount()
        }
    }
    val playableNow = net.kdt.pojavlaunch.aerix.social.SocialBackend.friends.count { it.online && !it.pendingIncoming && !it.pendingOutgoing }
    val waiting = net.kdt.pojavlaunch.aerix.social.SocialBackend.totalActionableBadge
    val socialSubtitle = when {
        playableNow > 0 && waiting > 0 -> "$playableNow online · $waiting waiting"
        playableNow > 0 -> "$playableNow online now"
        waiting > 0 -> "$waiting unread / invite${if (waiting == 1) "" else "s"}"
        else -> stringResource(R.string.aerix_home_quick_socials_sub)
    }
    Row(modifier = rowModifier, horizontalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)) {
        val tiles = listOf(
            // The card that used to open the instance creator now opens Socials: creating an
            // instance lives on the rail's + button and in the library, where it is not competing
            // with the one thing the launcher can do that no other launcher can.
            Triple(R.drawable.aerix_ic_people, stringResource(R.string.aerix_home_quick_socials) to socialSubtitle, accent to actions.socials),
            Triple(R.drawable.aerix_ic_search, stringResource(R.string.aerix_home_quick_explore) to stringResource(R.string.aerix_home_quick_explore_sub), AerixSurface.glassBlue to actions.explore),
            Triple(R.drawable.aerix_ic_dashboard_filled, stringResource(R.string.aerix_home_quick_library) to stringResource(R.string.aerix_home_quick_library_sub, count), AerixSurface.glassViolet to actions.library),
            Triple(R.drawable.aerix_ic_folder_outlined, stringResource(R.string.aerix_home_quick_files) to stringResource(R.string.aerix_home_quick_files_sub), AerixSurface.glassRose to actions.fileManager)
        )
        tiles.forEach { (icon, texts, style) ->
            QuickActionTile(
                iconRes = icon,
                title = texts.first,
                subtitle = texts.second,
                accent = style.first,
                onClick = style.second,
                modifier = if (scrollable) Modifier.width(198.dp).height(78.dp) else Modifier.weight(1f).fillMaxHeight()
            )
        }
    }
}

@Composable
private fun HomeSectionLabel(title: String, subtitle: String?, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(text = title.uppercase(), color = AerixSurface.textPrimary, fontSize = 11.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.ExtraBold)
        if (subtitle != null) {
            Text(text = subtitle, color = AerixSurface.textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ActiveWorldPanel(selected: AerixInstance?, accent: Color, actions: HomeActions, modifier: Modifier) {
    val shape = RoundedCornerShape(AerixRadii.panel)
    val vanilla = stringResource(R.string.aerix_home_vanilla)
    Surface(
        modifier = modifier.liquidGlass(shape = shape, tint = accent, strength = 0.82f, elevation = AerixMetrics.glassSubtleElevation),
        shape = shape,
        color = Color.Transparent,
        contentColor = AerixSurface.textPrimary,
        border = BorderStroke(1.dp, AerixSurface.borderSoft)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(AerixSpacing.mdPlus),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            HomeSectionLabel(stringResource(R.string.aerix_home_active_world), stringResource(R.string.aerix_home_active_sub))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)
            ) {
                AerixImageWell(image = selected?.icon, fallback = R.drawable.aerix_ic_videogame_asset_outlined, size = 58.dp, radius = AerixRadii.card)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AerixSpacing.xs)) {
                    Text(
                        text = selected?.name ?: stringResource(R.string.aerix_home_no_active_world),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = selected?.let {
                            val mcVersion = GameDownloadTarget.minecraftVersionIn(it.versionId) ?: it.versionId
                            "${loaderLabel(it.versionId, vanilla)}  ·  ${stringResource(R.string.aerix_home_minecraft, mcVersion)}"
                        }
                            ?: stringResource(R.string.aerix_home_create_first),
                        color = AerixSurface.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AerixSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .liquidGlass(shape = CircleShape, tint = accent, strength = 0.9f, elevation = AerixMetrics.glassSubtleElevation),
                    shape = CircleShape,
                    color = accent,
                    contentColor = AerixSurface.onAccent,
                    onClick = if (selected != null) actions.play else actions.create
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = AerixSpacing.md),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(if (selected != null) R.drawable.aerix_ic_play_arrow_filled else R.drawable.aerix_ic_add),
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(AerixSpacing.xs))
                        Text(
                            text = stringResource(if (selected != null) R.string.aerix_home_play else R.string.aerix_home_create),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
                IconButton(
                    onClick = { selected?.let { actions.edit(it) } },
                    enabled = selected != null,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(AerixSurface.panelTrack)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.aerix_ic_settings_filled),
                        contentDescription = stringResource(R.string.aerix_home_instance_settings),
                        tint = if (selected != null) AerixSurface.textPrimary else AerixSurface.textMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskSummaryPanel(taskCount: Int, accent: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(AerixRadii.panelSmall)
    Surface(
        modifier = modifier.liquidGlass(
            shape = shape,
            tint = if (taskCount > 0) accent else AerixSurface.glassBlue,
            strength = 0.5f,
            elevation = AerixMetrics.glassSubtleElevation
        ),
        shape = shape,
        color = Color.Transparent,
        contentColor = AerixSurface.textPrimary,
        border = BorderStroke(1.dp, AerixSurface.borderSoft)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = AerixSpacing.mdPlus),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(AerixRadii.control))
                    .background((if (taskCount > 0) accent else AerixSurface.glassBlue).copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.aerix_ic_schedule_outlined),
                    contentDescription = null,
                    tint = if (taskCount > 0) accent else AerixSurface.glassBlue,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(R.string.aerix_home_tasks), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AerixSurface.textPrimary)
                Text(
                    text = if (taskCount > 0) stringResource(R.string.aerix_home_tasks_running, taskCount) else stringResource(R.string.aerix_home_tasks_idle),
                    fontSize = 11.sp,
                    color = AerixSurface.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun RecentWorldsPanel(
    recent: List<AerixInstance>,
    selected: AerixInstance?,
    accent: Color,
    actions: HomeActions,
    modifier: Modifier,
    lazy: Boolean
) {
    val shape = RoundedCornerShape(AerixRadii.panel)
    Surface(
        modifier = modifier.liquidGlass(shape = shape, strength = 0.6f, elevation = AerixMetrics.glassSubtleElevation),
        shape = shape,
        color = AerixSurface.panel,
        contentColor = AerixSurface.textPrimary,
        border = BorderStroke(1.dp, AerixSurface.borderSoft)
    ) {
        Column(modifier = Modifier.padding(AerixSpacing.mdPlus), verticalArrangement = Arrangement.spacedBy(AerixSpacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HomeSectionLabel(stringResource(R.string.aerix_home_recent), stringResource(R.string.aerix_home_recent_sub), Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.aerix_home_view_all).uppercase(),
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = actions.library)
                        .padding(horizontal = AerixSpacing.sm, vertical = AerixSpacing.xs)
                )
            }
            if (recent.isEmpty()) {
                QuietEmptyState(R.drawable.aerix_ic_videogame_asset_outlined, stringResource(R.string.aerix_library_empty), Modifier.fillMaxWidth())
            } else if (lazy) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(AerixSpacing.xs)) {
                    items(recent) { instance ->
                        RecentWorldRow(instance, instance == selected, accent, actions)
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(AerixSpacing.xs)) {
                    recent.forEach { instance -> RecentWorldRow(instance, instance == selected, accent, actions) }
                }
            }
        }
    }
}

@Composable
private fun RecentWorldRow(instance: AerixInstance, isSelected: Boolean, accent: Color, actions: HomeActions) {
    val shape = RoundedCornerShape(AerixRadii.control)
    val vanilla = stringResource(R.string.aerix_home_vanilla)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isSelected) accent.copy(alpha = 0.14f) else AerixSurface.panelRaised.copy(alpha = 0.17f))
            .clickable(role = Role.Button) { actions.select(instance) }
            .padding(horizontal = AerixSpacing.sm, vertical = AerixSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)
    ) {
        AerixImageWell(image = instance.icon, fallback = R.drawable.aerix_ic_videogame_asset_outlined, size = 36.dp, radius = AerixRadii.controlSmall)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = instance.name, color = AerixSurface.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = instanceVersionLabel(instance.versionId, vanilla),
                color = AerixSurface.textSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = { actions.edit(instance) }, modifier = Modifier.size(32.dp)) {
            Icon(
                painter = painterResource(R.drawable.aerix_ic_edit_outlined),
                contentDescription = stringResource(R.string.aerix_home_instance_settings),
                tint = AerixSurface.textSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
        IconButton(onClick = { actions.playInstance(instance) }, modifier = Modifier.size(32.dp).clip(CircleShape).background(accent.copy(alpha = 0.18f))) {
            Icon(
                painter = painterResource(R.drawable.aerix_ic_play_arrow_filled),
                contentDescription = stringResource(R.string.aerix_home_play),
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun QuickToolsPanel(accent: Color, actions: HomeActions, modifier: Modifier, scrollable: Boolean) {
    val shape = RoundedCornerShape(AerixRadii.panel)
    Surface(
        modifier = modifier.liquidGlass(shape = shape, strength = 0.6f, elevation = AerixMetrics.glassSubtleElevation),
        shape = shape,
        color = AerixSurface.panel,
        contentColor = AerixSurface.textPrimary,
        border = BorderStroke(1.dp, AerixSurface.borderSoft)
    ) {
        val padded = Modifier.padding(AerixSpacing.mdPlus)
        Column(
            modifier = if (scrollable) padded.verticalScroll(rememberScrollState()) else padded,
            verticalArrangement = Arrangement.spacedBy(AerixSpacing.xs)
        ) {
            HomeSectionLabel(stringResource(R.string.aerix_home_quick_tools), null)
            HomeToolAction(stringResource(R.string.aerix_download_title), R.drawable.aerix_ic_download, AerixSurface.modrinthBrand, actions.downloads)
            HomeToolAction(stringResource(R.string.aerix_content_title), R.drawable.aerix_ic_extension_outlined, AerixSurface.success, actions.content)
            HomeToolAction(stringResource(R.string.mcl_option_customcontrol), R.drawable.aerix_ic_touch_app_outlined, accent, actions.controls)
            HomeToolAction(stringResource(R.string.main_install_jar_file), R.drawable.aerix_ic_java, AerixSurface.glassBlue, actions.runJar)
            HomeToolAction(stringResource(R.string.aerix_logs_title), R.drawable.aerix_ic_terminal_outlined, AerixSurface.warning, actions.logs)
            HomeToolAction(stringResource(R.string.main_share_logs), R.drawable.aerix_ic_share_filled, AerixSurface.glassViolet, actions.shareLogs)
            HomeToolAction(stringResource(R.string.aerix_files_title), R.drawable.aerix_ic_folder_filled, AerixSurface.glassBlue, actions.fileManager)
            HomeToolAction(stringResource(R.string.mcl_button_open_directory), R.drawable.aerix_ic_folder_outlined, AerixSurface.glassRose, actions.files)
            HomeToolAction(stringResource(R.string.preference_remap_controller_title), R.drawable.aerix_ic_sports_esports_outlined, AerixSurface.auroraCyan, actions.gamepad)
        }
    }
}

@Composable
private fun HomeToolAction(label: String, iconRes: Int, accent: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AerixRadii.control))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = AerixSpacing.xs, vertical = AerixSpacing.smCompact),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(AerixRadii.compact))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(painter = painterResource(iconRes), contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
        }
        Text(text = label, color = AerixSurface.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SameVersionNudgeStrip(
    selected: AerixInstance?,
    accent: Color,
    onOpenSocials: () -> Unit
) {
    val myVer = remember(selected?.versionId) {
        net.kdt.pojavlaunch.aerix.social.SocialBackend.extractMcVersion(selected?.versionId)
    } ?: return
    val matching = net.kdt.pojavlaunch.aerix.social.SocialBackend.friends.filter { f ->
        !f.pendingIncoming && !f.pendingOutgoing && f.online && f.mcVersion.equals(myVer, ignoreCase = true)
    }
    if (matching.isEmpty()) return
    val names = matching.take(2).joinToString(", ") { it.effectiveName }
    val shape = RoundedCornerShape(AerixRadii.control)
    Surface(
        shape = shape,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(AerixSpacing.hairline, accent.copy(alpha = 0.48f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpenSocials)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AerixSpacing.md, vertical = AerixSpacing.xsPlus),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AerixSpacing.sm)
        ) {
            Icon(
                painter = painterResource(R.drawable.aerix_ic_people),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "$names ${if (matching.size == 1) "is" else "are"} also on $myVer — tap to party up or join!",
                color = AerixSurface.textPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                painter = painterResource(R.drawable.aerix_ic_chevron_right),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}


/**
 * The dashboard's own switch between the two launcher skins.
 *
 * It sits at the very top because that is where a player looks for "make this look like the other
 * one", and it is a pair of pills with a sliding highlight rather than a checkbox: pressing a name
 * and watching the page move into its new position is the whole point of the choice, and a
 * confirmation dialog or a restart would take that away.
 */
@Composable
private fun AerixUiStyleSwitch(modifier: Modifier = Modifier) {
    val selected = AerixPreferences.uiStyle
    val accent = AerixThemeManager.currentAccent()
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(AerixSurface.panel.copy(alpha = 0.45f))
            .border(AerixSpacing.hairline, AerixSurface.borderSoft, RoundedCornerShape(999.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AerixLauncherUiStyle.values().forEach { style ->
            val active = style == selected
            // Animated on alpha rather than on the color itself: this Compose build has no colour
            // animator here, and a fading fill reads the same while sliding into place.
            val pillAlpha by animateFloatAsState(
                if (active) 1f else 0f,
                animationSpec = tween(260, easing = FastOutSlowInEasing),
                label = "uiStylePill"
            )
            Text(
                text = style.label,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accent.copy(alpha = 0.28f * pillAlpha))
                    .clickable { AerixPreferences.saveUiStyle(style) }
                    .padding(vertical = 7.dp),
                color = if (active) AerixSurface.textPrimary else AerixSurface.textSecondary,
                fontSize = 11.sp,
                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}
