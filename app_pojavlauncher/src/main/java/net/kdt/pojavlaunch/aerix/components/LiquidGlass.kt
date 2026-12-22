/*
 * Aerix Launcher UI layer for PojavLauncher.
 * Ported from mirai-launcher- (Zalith Launcher 2 fork):
 *   MiraiLauncher/src/main/java/com/movtery/zalithlauncher/ui/components/LiquidGlass.kt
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

package net.kdt.pojavlaunch.aerix.components

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import net.kdt.pojavlaunch.aerix.theme.AerixMetrics
import net.kdt.pojavlaunch.aerix.theme.AerixSpacing
import net.kdt.pojavlaunch.aerix.theme.AerixSolidTheme
import net.kdt.pojavlaunch.aerix.theme.AerixSurface

/** Glass sheen + rim treatment shared by every Aerix panel, rail and button. */
fun Modifier.liquidGlass(
    shape: Shape,
    tint: Color = AerixSurface.glassTint,
    strength: Float = 1f,
    elevation: Dp = AerixMetrics.glassSurfaceElevation,
    clipContent: Boolean = true
): Modifier {
    // The solid dashboard themes draw flat panels: no sheen, no rim, no shadow, and a
    // deliberate matte fill so surfaces that never named a color still read as cards.
    val solid = AerixSolidTheme.current()
    if (solid != null) return this.background(solid.panel, shape)
    val intensity = strength.coerceIn(0f, 1f)
    val shadowed = this.shadow(
        elevation = elevation * intensity,
        shape = shape,
        clip = false,
        ambientColor = AerixSurface.glassShadow,
        spotColor = AerixSurface.glassShadow
    )
    val glassModifier = if (clipContent) shadowed.clip(shape) else shadowed

    return glassModifier.drawWithCache {
        val width = size.width.coerceAtLeast(1f)
        val height = size.height.coerceAtLeast(1f)
        // A soft, neutral reflection and a delicate rim keep the wallpaper visible. The tint is
        // intentionally restrained so custom accent colours do not paint the entire panel.
        val sheen = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.13f * intensity),
                tint.copy(alpha = 0.045f * intensity),
                Color.White.copy(alpha = 0.018f * intensity),
                Color.Transparent
            ),
            start = Offset.Zero,
            end = Offset(width, height)
        )
        val rim = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.38f * intensity),
                Color.White.copy(alpha = 0.16f * intensity),
                Color.White.copy(alpha = 0.10f * intensity),
                Color.White.copy(alpha = 0.25f * intensity)
            ),
            start = Offset.Zero,
            end = Offset(width, height)
        )
        val outline = shape.createOutline(size, layoutDirection, this)
        val rimWidth = AerixSpacing.hairline.toPx() * intensity

        onDrawWithContent {
            // Draw inside the outline even when clipContent is disabled; otherwise rounded
            // panels would cast a rectangular sheen outside their corners.
            drawOutline(outline = outline, color = Color.Black.copy(alpha = 0.16f * intensity))
            drawOutline(outline = outline, brush = sheen)
            drawContent()
            if (rimWidth > 0f) {
                drawOutline(outline = outline, brush = rim, style = Stroke(width = rimWidth))
            }
        }
    }
}
