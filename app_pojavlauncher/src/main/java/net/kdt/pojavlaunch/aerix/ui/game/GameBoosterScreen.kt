/*
 * Aerix Launcher in-game game booster deck.
 *
 * The screen the "Integrated Game Booster" tab opens: the performance ring, the four presets,
 * the five power switches, the live graphs and the big gold button. Every control here drives
 * AerixGameBooster - the Android game-mode API, sustained GPU clocks, the big-core affinity pin,
 * live touch sensitivity and real memory sweeps - so the deck is a control surface, not a poster.
 */
package net.kdt.pojavlaunch.aerix.ui.game

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.booster.AerixGameBooster
import net.kdt.pojavlaunch.aerix.theme.AerixRadii
import net.kdt.pojavlaunch.aerix.theme.AerixSpacing
import net.kdt.pojavlaunch.aerix.theme.AerixSolidTheme
import net.kdt.pojavlaunch.aerix.theme.AerixSurface

/**
 * Identity colours of the deck: molten gold for power, cold cyan for measurement. The solid
 * themes restyle these in the silver accent so the deck matches the rest of the launcher.
 */
private fun boosterGold(): Color = AerixSolidTheme.current()?.accent ?: Color(0xFFFFB24A)
private fun boosterGoldSoft(): Color = AerixSolidTheme.current()?.silver ?: Color(0xFFFFD9A0)
private fun boosterCyan(): Color = AerixSolidTheme.current()?.silver ?: Color(0xFF6FE3FF)
private fun boosterCard(): Color = AerixSolidTheme.current()?.panel ?: Color(0xFF0B1A24)
private fun boosterCardEdge(): Color = AerixSolidTheme.current()?.borderSoft ?: Color(0x59FFD9A0)

/**
 * The booster deck.
 *
 * @param accent theme accent, used for the chips and switches so the deck belongs to the theme
 * @param onBack returns to the main menu page
 */
@Composable
fun GameBoosterScreen(accent: Color, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { AerixGameBooster.ensureLoaded(context) }

    // One sample loop feeds the ring, the numbers and both graphs.
    LaunchedEffect(Unit) {
        while (isActive) {
            AerixGameBooster.sample(context)
            delay(500)
        }
    }

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    // The burst the BOOST button fires: an expanding energy ring drawn over the button. A
    // hand-rolled 700 ms ramp on the frame clock - the ring must follow real frames anyway.
    var burst by remember { mutableFloatStateOf(0f) }
    var burstToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(burstToken) {
        if (burstToken == 0) return@LaunchedEffect
        burst = 0f
        val start = androidx.compose.runtime.withFrameNanos { it }
        while (true) {
            val t = (androidx.compose.runtime.withFrameNanos { it } - start) / 700_000_000f
            burst = t.coerceIn(0f, 1f)
            if (t >= 1f) break
        }
        burst = 0f
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .let { m ->
                // Solid themes go flat: no vertical fade, one canvas colour.
                if (AerixSolidTheme.isSolid()) m.background(AerixSurface.canvas)
                else m.background(
                    Brush.verticalGradient(
                        listOf(AerixSurface.canvas, lerp(AerixSurface.canvas, Color.Black, 0.35f))
                    )
                )
            }
            .padding(horizontal = AerixSpacing.mdPlus, vertical = AerixSpacing.sm)
    ) {
        BoosterHeader(entered = entered, onBack = onBack)
        Spacer(Modifier.height(AerixSpacing.sm))
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val compact = maxHeight < 420.dp
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md)
            ) {
                // The ring: what the machine is doing, right now.
                Box(modifier = Modifier.weight(0.95f).fillMaxHeight()) {
                    BoosterPanel(entered = entered, delayMillis = 60) {
                        FpsGauge(compact = compact)
                    }
                }
                // The presets.
                Box(modifier = Modifier.weight(0.85f).fillMaxHeight()) {
                    BoosterPanel(entered = entered, delayMillis = 140) {
                        ModeGrid(accent = accent, compact = compact)
                    }
                }
                // The switches.
                Box(modifier = Modifier.weight(1.05f).fillMaxHeight()) {
                    BoosterPanel(entered = entered, delayMillis = 220) {
                        BoosterSwitches(accent = accent, compact = compact)
                    }
                }
            }
        }
        Spacer(Modifier.height(AerixSpacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AerixSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MiniGraph(
                title = stringResource(R.string.aerix_booster_graph_fps),
                valueText = "${AerixGameBooster.fps}",
                samples = AerixGameBooster.fpsHistory,
                color = boosterCyan(),
                max = 240f,
                entered = entered,
                modifier = Modifier.weight(1f)
            )
            MiniGraph(
                title = stringResource(R.string.aerix_booster_graph_temp),
                valueText = if (AerixGameBooster.temperatureC.isNaN()) "--°C"
                    else "%.0f°C".format(AerixGameBooster.temperatureC),
                samples = AerixGameBooster.tempHistory,
                color = boosterGold(),
                max = 60f,
                entered = entered,
                modifier = Modifier.weight(1f)
            )
            FrameTimeGraph(
                entered = entered,
                modifier = Modifier.weight(1f)
            )
            BoostButton(
                burst = burst,
                onBoost = { burstToken++; AerixGameBooster.boostNow(context) },
                modifier = Modifier.weight(1.2f)
            )
        }
    }
}

// ---------------------------------------------------------------- header

@Composable
private fun BoosterHeader(entered: Boolean, onBack: () -> Unit) {
    AnimatedVisibility(
        visible = entered,
        enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { -it / 6 }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(boosterGold().copy(alpha = 0.14f))
                    .border(1.dp, boosterGold().copy(alpha = 0.45f), CircleShape)
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.aerix_ic_arrow_back),
                    contentDescription = null,
                    tint = boosterGold(),
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(AerixSpacing.sm))
            Column {
                Text(
                    text = stringResource(R.string.aerix_booster_title),
                    color = AerixSurface.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.aerix_booster_subtitle),
                    color = AerixSurface.textMuted,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.weight(1f))
            // The status pill repeats what the last action actually did.
            Text(
                text = AerixGameBooster.lastAction,
                color = boosterGoldSoft(),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(AerixRadii.control))
                    .background(boosterGold().copy(alpha = 0.12f))
                    .border(1.dp, boosterGold().copy(alpha = 0.35f), RoundedCornerShape(AerixRadii.control))
                    .padding(horizontal = AerixSpacing.smPlus, vertical = 6.dp)
            )
        }
    }
}

/** A glass panel with a staggered entrance, wrapping one section of the deck. */
@Composable
private fun BoosterPanel(entered: Boolean, delayMillis: Int, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = entered,
        enter = fadeIn(tween(320, delayMillis = delayMillis)) +
            scaleIn(tween(380, delayMillis = delayMillis), initialScale = 0.94f) +
            slideInVertically(tween(380, delayMillis = delayMillis)) { it / 10 }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(AerixRadii.panel))
                .let { m ->
                    // Solid themes go flat: one panel colour, no card gradient.
                    if (AerixSolidTheme.isSolid()) m.background(boosterCard())
                    else m.background(
                        Brush.verticalGradient(
                            listOf(boosterCard(), lerp(boosterCard(), Color.Black, 0.25f))
                        )
                    )
                }
                .border(1.dp, boosterCardEdge(), RoundedCornerShape(AerixRadii.panel))
                .padding(AerixSpacing.smPlus),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

// ---------------------------------------------------------------- the ring

/**
 * The performance ring: the live frame rate in the middle, a progress arc toward 240 FPS, and a
 * slow-turning energy arc around it. This is the piece that makes the deck feel alive.
 */
@Composable
private fun FpsGauge(compact: Boolean) {
    val fps = AerixGameBooster.fps
    val boosting = AerixGameBooster.mode >= AerixGameBooster.Mode.PERFORMANCE
    val pulse = rememberInfiniteTransition(label = "gauge")
    val glow by pulse.animateFloat(
        0.55f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "glow"
    )
    val rotation by pulse.animateFloat(
        0f, 360f, infiniteRepeatable(tween(9000), RepeatMode.Restart), label = "rot"
    )
    val progress by animateFloatAsState(
        targetValue = (fps / 240f).coerceIn(0.02f, 1f),
        animationSpec = tween(450),
        label = "progress"
    )
    val ringSize = if (compact) 150.dp else 190.dp
    Box(modifier = Modifier.size(ringSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = this.size.minDimension * 0.045f, cap = StrokeCap.Round)
            val radius = this.size.minDimension / 2f - stroke.width
            val topLeft = androidx.compose.ui.geometry.Offset(
                this.size.width / 2f - radius, this.size.height / 2f - radius
            )
            val arcSize = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f)
            // Track.
            drawArc(
                color = Color.White.copy(alpha = 0.10f),
                startAngle = 0f, sweepAngle = 360f, useCenter = false,
                topLeft = topLeft, size = arcSize, style = stroke
            )
            // FPS progress, cyan into gold (the solid themes sweep in silver tones instead).
            drawArc(
                brush = Brush.sweepGradient(listOf(boosterCyan(), boosterGold())),
                startAngle = -90f, sweepAngle = 360f * progress, useCenter = false,
                topLeft = topLeft, size = arcSize, style = stroke
            )
            // The turning energy arc, clipped to a quarter, glowing.
            rotate(degrees = rotation) {
                drawArc(
                    color = boosterGold().copy(alpha = 0.55f * glow),
                    startAngle = 20f, sweepAngle = 70f, useCenter = false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(width = stroke.width * 2.2f, cap = StrokeCap.Round)
                )
            }
            // Inner tick ring.
            for (i in 0 until 24) {
                val angle = Math.toRadians((i * 15f).toDouble())
                val outer = radius * 0.86f
                val inner = if (i % 6 == 0) radius * 0.78f else radius * 0.82f
                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                drawLine(
                    color = Color.White.copy(alpha = if (i % 6 == 0) 0.35f else 0.15f),
                    start = androidx.compose.ui.geometry.Offset(
                        cx + (Math.cos(angle) * inner).toFloat(),
                        cy + (Math.sin(angle) * inner).toFloat()
                    ),
                    end = androidx.compose.ui.geometry.Offset(
                        cx + (Math.cos(angle) * outer).toFloat(),
                        cy + (Math.sin(angle) * outer).toFloat()
                    ),
                    strokeWidth = stroke.width * 0.8f
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$fps",
                color = Color.White,
                fontSize = if (compact) 38.sp else 48.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                text = stringResource(R.string.aerix_booster_graph_fps),
                color = boosterCyan(),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (boosting) stringResource(R.string.aerix_booster_boosting)
                    else stringResource(R.string.aerix_booster_standing_by),
                color = boosterGoldSoft(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// ---------------------------------------------------------------- presets

/** The four presets in the mockup's 2×2 grid: Eco, Balanced, Performance, Turbo. */
@Composable
private fun ModeGrid(accent: Color, compact: Boolean) {
    val modes = AerixGameBooster.Mode.entries
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(AerixSpacing.sm)) {
        modes.chunked(2).forEach { rowModes ->
            Row(horizontalArrangement = Arrangement.spacedBy(AerixSpacing.sm)) {
                rowModes.forEach { mode ->
                    val selected = AerixGameBooster.mode == mode
                    val scale by animateFloatAsState(
                        if (selected) 1.04f else 1f, tween(220), label = "chip"
                    )
                    val icon = when (mode) {
                        AerixGameBooster.Mode.ECO -> R.drawable.aerix_ic_eco_leaf
                        AerixGameBooster.Mode.BALANCED -> R.drawable.aerix_ic_balance
                        AerixGameBooster.Mode.PERFORMANCE -> R.drawable.ic_px_zap
                        AerixGameBooster.Mode.TURBO -> R.drawable.aerix_ic_flame
                    }
                    val edge = if (selected) boosterGold() else Color.White.copy(alpha = 0.14f)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(if (compact) 46.dp else 54.dp)
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                            .clip(RoundedCornerShape(AerixRadii.control))
                            .background(
                                if (selected) boosterGold().copy(alpha = 0.18f)
                                else Color.White.copy(alpha = 0.05f)
                            )
                            .border(1.dp, edge, RoundedCornerShape(AerixRadii.control))
                            .clickable { AerixGameBooster.applyMode(context, mode) }
                            .padding(horizontal = AerixSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(icon),
                            contentDescription = null,
                            tint = if (selected) boosterGold() else AerixSurface.textSecondary,
                            modifier = Modifier.size(if (compact) 16.dp else 19.dp)
                        )
                        Spacer(Modifier.width(AerixSpacing.xs))
                        Text(
                            text = mode.label,
                            color = if (selected) boosterGoldSoft() else AerixSurface.textPrimary,
                            fontSize = if (compact) 11.sp else 12.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
                if (rowModes.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ---------------------------------------------------------------- switches

/** The five power switches from the mockup, each wired to a real action. */
@Composable
private fun BoosterSwitches(accent: Color, compact: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(AerixSpacing.xs)) {
        BoosterSwitchCard(
            iconRes = R.drawable.aerix_ic_cpu,
            title = stringResource(R.string.aerix_booster_cpu),
            state = if (AerixGameBooster.cpuBoost) stringResource(R.string.aerix_booster_on)
                else stringResource(R.string.aerix_booster_off),
            checked = AerixGameBooster.cpuBoost,
            accent = accent,
            compact = compact,
            onToggle = { AerixGameBooster.setCpuBoost(context, it) }
        )
        BoosterSwitchCard(
            iconRes = R.drawable.aerix_ic_gpu,
            title = stringResource(R.string.aerix_booster_gpu),
            state = if (AerixGameBooster.gpuBoost) stringResource(R.string.aerix_booster_on)
                else stringResource(R.string.aerix_booster_off),
            checked = AerixGameBooster.gpuBoost,
            accent = accent,
            compact = compact,
            onToggle = { AerixGameBooster.setGpuBoost(context, it) }
        )
        BoosterSwitchCard(
            iconRes = R.drawable.ic_px_ram,
            title = stringResource(R.string.aerix_booster_ram),
            state = stringResource(
                R.string.aerix_booster_free_memory, AerixGameBooster.freeMemoryMb
            ),
            checked = AerixGameBooster.ramCleaner,
            accent = accent,
            compact = compact,
            onToggle = { AerixGameBooster.setRamCleaner(context, it) }
        )
        BoosterSwitchCard(
            iconRes = R.drawable.aerix_ic_fan,
            title = stringResource(R.string.aerix_booster_fan),
            state = AerixGameBooster.thermalLabel,
            checked = AerixGameBooster.coolingFan,
            accent = accent,
            compact = compact,
            onToggle = { AerixGameBooster.setCoolingFan(context, it) }
        )
        BoosterSwitchCard(
            iconRes = R.drawable.aerix_ic_touch_app_outlined,
            title = stringResource(R.string.aerix_booster_touch),
            state = if (AerixGameBooster.touchBoost)
                stringResource(R.string.aerix_booster_touch_value, AerixGameBooster.TOUCH_BOOST_PERCENT)
                else stringResource(R.string.aerix_booster_off),
            checked = AerixGameBooster.touchBoost,
            accent = accent,
            compact = compact,
            onToggle = { AerixGameBooster.setTouchBoost(context, it) }
        )
    }
}

@Composable
private fun BoosterSwitchCard(
    iconRes: Int,
    title: String,
    state: String,
    checked: Boolean,
    accent: Color,
    compact: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val shape = RoundedCornerShape(AerixRadii.control)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 46.dp else 52.dp)
            .clip(shape)
            .background(if (checked) boosterGold().copy(alpha = 0.10f) else Color.White.copy(alpha = 0.04f))
            .border(1.dp, if (checked) boosterGold().copy(alpha = 0.38f) else Color.White.copy(alpha = 0.10f), shape)
            .clickable(role = Role.Switch) { onToggle(!checked) }
            .padding(horizontal = AerixSpacing.smPlus),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 26.dp else 30.dp)
                .clip(RoundedCornerShape(AerixRadii.compact))
                .background(if (checked) boosterGold().copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (checked) boosterGold() else AerixSurface.textSecondary,
                modifier = Modifier.size(if (compact) 15.dp else 17.dp)
            )
        }
        Spacer(Modifier.width(AerixSpacing.sm))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = AerixSurface.textPrimary,
                fontSize = if (compact) 11.sp else 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = state,
                color = if (checked) boosterGoldSoft() else AerixSurface.textMuted,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AerixSurface.onAccent,
                checkedTrackColor = boosterGold(),
                uncheckedThumbColor = AerixSurface.textSecondary,
                uncheckedTrackColor = AerixSurface.panelTrack,
                uncheckedBorderColor = AerixSurface.borderSoft
            )
        )
    }
}

// ---------------------------------------------------------------- graphs

/** A sixty-sample sparkline: the stutter and the heat, visible while the deck is open. */
@Composable
private fun MiniGraph(
    title: String,
    valueText: String,
    samples: FloatArray,
    color: Color,
    max: Float,
    entered: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(AerixRadii.control)
    AnimatedVisibility(
        visible = entered,
        enter = fadeIn(tween(360, delayMillis = 300)) + slideInVertically(tween(420, delayMillis = 300)) { it / 8 },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .height(84.dp)
                .clip(shape)
                .background(boosterCard())
                .border(1.dp, boosterCardEdge(), shape)
                .padding(horizontal = AerixSpacing.sm, vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = color,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = valueText,
                    color = AerixSurface.textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                // The 42° thermal guard line on the temperature graph.
                if (max == 60f) {
                    val y = h * (1f - 42f / max)
                    drawLine(
                        color = boosterGold().copy(alpha = 0.35f),
                        start = androidx.compose.ui.geometry.Offset(0f, y),
                        end = androidx.compose.ui.geometry.Offset(w, y),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                    )
                }
                val path = androidx.compose.ui.graphics.Path()
                var started = false
                for (i in samples.indices) {
                    val v = samples[i]
                    if (v.isNaN()) continue
                    val x = w * i / (samples.size - 1f)
                    val y = h * (1f - (v / max).coerceIn(0f, 1f))
                    if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
                }
                if (started) {
                    drawPath(path, color = color.copy(alpha = 0.85f), style = Stroke(width = 3.5f, cap = StrokeCap.Round))
                }
            }
        }
    }
}

/**
 * The frame-time histogram from the native counter: how many frames landed in each millisecond
 * bucket this session. The dashed line is the 60 fps budget - everything left of it is smooth.
 */
@Composable
private fun FrameTimeGraph(
    entered: Boolean,
    modifier: Modifier = Modifier
) {
    val histogram = remember(AerixGameBooster.tick) {
        net.kdt.pojavlaunch.game.NativeFrameCounter.timingHistogram()
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        net.kdt.pojavlaunch.game.NativeFrameCounter.setTimingEnabled(true)
        onDispose { net.kdt.pojavlaunch.game.NativeFrameCounter.setTimingEnabled(false) }
    }
    val total = histogram?.sum() ?: 0L
    val smooth = if (total > 0 && histogram != null) {
        ((0..16).sumOf { i -> if (i < histogram.size) histogram[i] else 0L }) * 100 / total
    } else -1L
    val shape = RoundedCornerShape(AerixRadii.control)
    AnimatedVisibility(
        visible = entered,
        enter = fadeIn(tween(360, delayMillis = 300)) + slideInVertically(tween(420, delayMillis = 300)) { it / 8 },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .height(84.dp)
                .clip(shape)
                .background(boosterCard())
                .border(1.dp, boosterCardEdge(), shape)
                .padding(horizontal = AerixSpacing.sm, vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.aerix_booster_graph_frametime),
                    color = boosterCyan(),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (smooth < 0) "--" else "$smooth% ≤16ms",
                    color = if (smooth >= 90) AerixSurface.textPrimary else boosterGold(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val h = histogram ?: return@Canvas
                if (h.size < 3) return@Canvas
                val shown = minOf(60, h.size - 1)
                val maxCount = (1..shown).maxOf { h[it].toFloat() }.coerceAtLeast(1f)
                val barWidth = this.size.width / shown
                for (i in 1..shown) {
                    val frac = h[i].toFloat() / maxCount
                    val barH = frac * this.size.height * 0.92f
                    val x = (i - 1) * barWidth
                    drawRect(
                        color = if (i <= 16) boosterCyan().copy(alpha = 0.75f)
                            else if (i <= 33) boosterGold().copy(alpha = 0.55f)
                            else boosterGold().copy(alpha = 0.25f),
                        topLeft = androidx.compose.ui.geometry.Offset(x + barWidth * 0.15f, this.size.height - barH),
                        size = androidx.compose.ui.geometry.Size(barWidth * 0.7f, barH)
                    )
                }
                val x16 = 16f / shown * this.size.width
                drawLine(
                    color = boosterCyan().copy(alpha = 0.35f),
                    start = androidx.compose.ui.geometry.Offset(x16, 0f),
                    end = androidx.compose.ui.geometry.Offset(x16, this.size.height),
                    strokeWidth = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                )
            }
        }
    }
}

// ---------------------------------------------------------------- the button

/** The big gold button, pulsing on standby and firing an energy ring when tapped. */
@Composable
private fun BoostButton(burst: Float, onBoost: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "press")
    val pulse = rememberInfiniteTransition(label = "boost")
    val glow by pulse.animateFloat(
        0.7f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "boostGlow"
    )
    val shape = RoundedCornerShape(AerixRadii.panel)
    Box(
        modifier = modifier.height(84.dp),
        contentAlignment = Alignment.Center
    ) {
        // The burst: two expanding rings, only while the animation runs.
        if (burst > 0f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                for (ring in 0 until 2) {
                    val t = (burst - ring * 0.18f).coerceIn(0f, 1f)
                    if (t <= 0f) continue
                    drawCircle(
                        color = boosterGold().copy(alpha = (1f - t) * 0.7f),
                        radius = this.size.minDimension * (0.35f + t * 1.15f),
                        center = androidx.compose.ui.geometry.Offset(cx, cy),
                        style = Stroke(width = 6f + 10f * (1f - t))
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                .clip(shape)
                .let { m ->
                    // Solid themes go flat: one solid fill, no button gradient.
                    if (AerixSolidTheme.isSolid()) m.background(boosterGold())
                    else m.background(
                        Brush.horizontalGradient(
                            listOf(lerp(boosterGold(), Color(0xFFE08A2E), 0.25f), boosterGold(), boosterGoldSoft())
                        )
                    )
                }
                .border(2.dp, boosterGoldSoft().copy(alpha = glow), shape)
                .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onBoost),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.aerix_ic_flame),
                contentDescription = null,
                tint = if (AerixSolidTheme.isSolid()) AerixSurface.onAccent else Color(0xFF3A2400),
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(AerixSpacing.sm))
            Text(
                text = stringResource(R.string.aerix_booster_boost),
                color = if (AerixSolidTheme.isSolid()) AerixSurface.onAccent else Color(0xFF3A2400),
                fontSize = 22.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}
