/*
 * Aerix Launcher UI layer for PojavLauncher.
 * Solid black/silver dashboard themes. Applied globally through AerixSurface and the
 * liquid-glass treatment: when one is active the canvas is a matte solid color, the cards
 * are flat graphite panels, the primary accent is silver, and the glass sheen is disabled.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package net.kdt.pojavlaunch.aerix.theme

import androidx.compose.ui.graphics.Color
import net.kdt.pojavlaunch.aerix.bridge.AerixPreferences
import net.kdt.pojavlaunch.aerix.bridge.AerixUiTheme

/**
 * One solid palette for one solid theme. The values mirror the mockups under design/screens/.
 * [accent] is the silver used for primary actions, rings and glows; tiles and secondary
 * strokes use [silver] so there is no hue other than silver on screen apart from functional
 * red/amber states (error, warning).
 */
data class AerixSolidPalette(
    val canvas: Color,
    val panel: Color,
    val panelRaised: Color,
    val panelTrack: Color,
    val panelGlassTint: Color,
    val border: Color,
    val borderSoft: Color,
    val borderHighlight: Color,
    val glassTint: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val silver: Color,
    val onAccent: Color,
    val onAccentContainer: Color,
    val accentContainer: Color,
    val accentGlow: Color
)

object AerixSolidTheme {
    /** null follows the default glass/teal palette; a non-null palette restyles the dashboard. */
    fun current(): AerixSolidPalette? = forTheme(AerixPreferences.uiTheme)

    /** The palette for a given theme, whether it is active or merely previewed. */
    fun forTheme(theme: AerixUiTheme): AerixSolidPalette? = when (theme) {
        AerixUiTheme.DEFAULT -> null
        AerixUiTheme.PREMIUM -> PREMIUM
        AerixUiTheme.BRO -> BRO
    }

    fun isSolid(): Boolean = current() != null

    private val PREMIUM = AerixSolidPalette(
        canvas = Color(0xFF060607),
        panel = Color(0xFF131316),
        panelRaised = Color(0xFF1B1B1F),
        panelTrack = Color(0xFF17171B),
        panelGlassTint = Color(0xFF1C1C20),
        border = Color(0xFFB9BBC2),
        borderSoft = Color(0x55B9BBC2),
        borderHighlight = Color(0xE6E7EB),
        glassTint = Color(0xFF0F0F12),
        textPrimary = Color(0xFFF2F3F6),
        textSecondary = Color(0xFFC1C4CB),
        textMuted = Color(0xFF82868E),
        accent = Color(0xFFD9DCE2),          // crisp silver
        silver = Color(0xFFC9CCD3),
        onAccent = Color(0xFF0A0A0B),
        onAccentContainer = Color(0xFFF2F3F6),
        accentContainer = Color(0x55D9DCE2),
        accentGlow = Color(0x4AD9DCE2)
    )

    private val BRO = AerixSolidPalette(
        canvas = Color(0xFF0B0B0E),
        panel = Color(0xFF17171D),
        panelRaised = Color(0xFF212129),
        panelTrack = Color(0xFF1B1B22),
        panelGlassTint = Color(0xFF25252D),
        border = Color(0xFF9EA3AD),
        borderSoft = Color(0x669EA3AD),
        borderHighlight = Color(0xD3D6DD),
        glassTint = Color(0xFF111117),
        textPrimary = Color(0xFFECEDF0),
        textSecondary = Color(0xFFB6BAC1),
        textMuted = Color(0xFF7D8189),
        accent = Color(0xFFC2C6CD),          // brushed silver
        silver = Color(0xFFAAB0B9),
        onAccent = Color(0xFF0A0A0B),
        onAccentContainer = Color(0xFFECEDF0),
        accentContainer = Color(0x55C2C6CD),
        accentGlow = Color(0x44C2C6CD)
    )
}
