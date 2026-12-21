/*
 * Aerix Launcher UI layer for PojavLauncher.
 * Wallpapers page: the Minecraft gallery from wallsflow.com/tags/minecraft,
 * motionbgs.com/tag:minecraft and moewalls.com/tag/minecraft.
 *
 * The old page furniture (control bar, Wallpapers/Animations tabs, preset grids) is gone: this
 * page is the curated source gallery. Every card shows the source's own full-size preview; the
 * tap downloads the source's original animated file (never resized or re-encoded), applies it
 * live through AerixThemeManager - the background reloads on wallpaperRevision, no restart - and
 * lets the preview's vibrant colour become the launcher accent so the wallpaper rethemes the
 * whole dashboard. Download state lives in AerixSourceWallpapers so a theme-driven rebuild of
 * this screen cannot reset an in-flight download.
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

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.kdt.pojavlaunch.aerix.bridge.AerixPreferences
import net.kdt.pojavlaunch.aerix.components.AerixSourceWallpapers
import net.kdt.pojavlaunch.aerix.components.SourceWallpaper
import net.kdt.pojavlaunch.aerix.theme.AerixRadii
import net.kdt.pojavlaunch.aerix.theme.AerixSpacing
import net.kdt.pojavlaunch.aerix.theme.AerixSurface
import net.kdt.pojavlaunch.aerix.theme.AerixThemeManager

/**
 * The active source filter. It lives outside the composable for the same reason the old section
 * flag did: applying a wallpaper changes the theme, which rebuilds the settings screen around
 * this page - a local remember would reset the filter mid-scroll.
 */
private object SourceWallpaperUi {
    var filter by mutableStateOf("all")
}

@Composable
fun WallpapersScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeAccent = AerixThemeManager.currentAccent()
    val items = remember { AerixSourceWallpapers.load(context) }
    val filter = SourceWallpaperUi.filter
    val shown = remember(filter, items) {
        if (filter == "all") items else items.filter { it.source == filter }
    }
    val selectedId = AerixPreferences.selectedWallpaper
    val gridState = rememberLazyGridState()

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)
    ) {
        Text(
            text = "Wallpapers",
            color = AerixSurface.textPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Black
        )
        Text(
            text = "Animated Minecraft wallpapers from WallsFlow, MotionBGs and MoeWalls. " +
                "Tap a card to download the source's own file, apply it without a restart and " +
                "let its colour retheme the launcher.",
            color = AerixSurface.textSecondary,
            fontSize = 11.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AerixSpacing.sm)
        ) {
            AerixSourceWallpapers.FILTERS.forEach { key ->
                val label = AerixSourceWallpapers.FILTER_LABELS[key] ?: key
                val active = filter == key
                Surface(
                    shape = RoundedCornerShape(AerixRadii.compact),
                    color = if (active) activeAccent.copy(alpha = 0.22f) else AerixSurface.panel,
                    border = BorderStroke(
                        AerixSpacing.hairline,
                        if (active) activeAccent else AerixSurface.borderSoft
                    ),
                    onClick = { SourceWallpaperUi.filter = key }
                ) {
                    Text(
                        text = label,
                        color = if (active) activeAccent else AerixSurface.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = AerixSpacing.md, vertical = AerixSpacing.xsPlus)
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = AerixSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus),
            verticalArrangement = Arrangement.spacedBy(AerixSpacing.smPlus)
        ) {
            items(items = shown, key = { it.id }) { item ->
                SourceWallpaperCard(
                    item = item,
                    isSelected = AerixThemeManager.clipId(
                        AerixSourceWallpapers.file(context, item)
                    ) == selectedId,
                    isDownloading = AerixSourceWallpapers.downloadingId == item.id,
                    progress = AerixSourceWallpapers.progress,
                    downloaded = AerixSourceWallpapers.isDownloaded(context, item),
                    onClick = {
                        if (AerixSourceWallpapers.downloadingId != null) return@SourceWallpaperCard
                        if (AerixThemeManager.clipId(AerixSourceWallpapers.file(context, item)) == selectedId) {
                            return@SourceWallpaperCard
                        }
                        scope.launch {
                            val previewNow = AerixSourceWallpapers.preview(item.preview)
                            val error = AerixSourceWallpapers.downloadAndApply(context, item, previewNow)
                            if (error != null) {
                                Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(
                                    context,
                                    "Applied - ${item.title} now themes the launcher",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun SourceWallpaperCard(
    item: SourceWallpaper,
    isSelected: Boolean,
    isDownloading: Boolean,
    progress: Float,
    downloaded: Boolean,
    onClick: () -> Unit
) {
    val activeAccent = AerixThemeManager.currentAccent()
    val shape = RoundedCornerShape(AerixRadii.control)
    val label = AerixSourceWallpapers.FILTER_LABELS[item.source] ?: item.source
    val preview by produceState<Bitmap?>(initialValue = null, key1 = item.preview) {
        value = AerixSourceWallpapers.preview(item.preview)
    }

    Column(
        modifier = Modifier
            .clip(shape)
            .background(AerixSurface.panelRaised)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(AerixSpacing.xs)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        ) {
            val bitmap = preview
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AerixSurface.panelTrack),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = AerixSurface.textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Scrim so badges stay readable on any preview.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                        )
                    )
            )

            if (item.res != null) {
                Badge(
                    text = item.res,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(AerixSpacing.xs)
                )
            }
            Badge(
                text = label,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(AerixSpacing.xs)
            )

            if (isDownloading) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(AerixSpacing.sm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AerixSpacing.xs)
                ) {
                    Text(
                        text = "Downloading… ${(progress * 100).toInt()}%",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = activeAccent,
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                }
            } else if (isSelected) {
                Text(
                    text = "APPLIED ✓",
                    color = activeAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(AerixSpacing.sm)
                )
            }
        }

        Column(
            modifier = Modifier.padding(
                start = AerixSpacing.sm,
                end = AerixSpacing.sm,
                bottom = AerixSpacing.sm
            ),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = item.title,
                color = AerixSurface.textPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val stateLine = when {
                isSelected -> "Live · accent applied"
                isDownloading -> "Downloading the source file…"
                downloaded -> "Downloaded · tap to apply"
                else -> "Tap to download & apply"
            }
            Text(
                text = stateLine,
                color = if (isSelected) activeAccent else AerixSurface.textSecondary,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(AerixRadii.tiny),
        color = Color.Black.copy(alpha = 0.55f)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 8.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}
