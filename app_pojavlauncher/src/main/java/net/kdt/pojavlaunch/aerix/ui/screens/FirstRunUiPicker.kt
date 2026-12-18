/*
 * First-run UI picker for the solid dashboard looks.
 *
 * Shown once on the very first app open of a fresh install — the home page already picks a
 * dashboard skin ("old"/"hero"), but this is the first touch of the solid black/silver looks, so
 * it opens on its own instead of discovering the theme inside Settings. Picking confirms the
 * theme and marks the prompt answered; the theme stays changeable in Settings.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package net.kdt.pojavlaunch.aerix.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.bridge.AerixPreferences
import net.kdt.pojavlaunch.aerix.bridge.AerixUiTheme
import net.kdt.pojavlaunch.aerix.components.liquidGlass
import net.kdt.pojavlaunch.aerix.theme.AerixMetrics
import net.kdt.pojavlaunch.aerix.theme.AerixRadii
import net.kdt.pojavlaunch.aerix.theme.AerixSpacing
import net.kdt.pojavlaunch.aerix.theme.AerixSolidTheme
import net.kdt.pojavlaunch.aerix.theme.AerixSurface
import net.kdt.pojavlaunch.aerix.theme.AerixThemeManager

/** Preview swatch: canvas + one silver bar + one panel, in the theme's own colors. */
@Composable
private fun ThemePreview(theme: AerixUiTheme, selected: Boolean) {
    val palette = AerixSolidTheme.forTheme(theme)
    // DEFAULT previews the original glass look, not whichever solid theme is active.
    val canvas = palette?.canvas ?: Color(0xFF07131D)
    val panel = palette?.panelRaised ?: Color(0x80515858)
    val silver = palette?.silver ?: Color(0xFFC1B5FF)
    val text = palette?.textPrimary ?: Color(0xFFF1F6FA)
    Box(
        modifier = Modifier
            .size(width = 96.dp, height = 78.dp)
            .clip(RoundedCornerShape(AerixRadii.controlSmall))
            .background(canvas)
            .border(BorderStroke(AerixSpacing.hairline, if (selected) AerixSurface.accent else AerixSurface.borderSoft), RoundedCornerShape(AerixRadii.controlSmall))
            .padding(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .height(30.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AerixRadii.tiny))
                    .background(panel)
            )
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(silver)
            )
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(7.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(text)
            )
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(text.copy(alpha = 0.45f))
            )
        }
    }
}

@Composable
internal fun FirstRunUiPickerHost() {
    if (AerixPreferences.uiPromptShown) return
    if (net.kdt.pojavlaunch.aerix.ui.AerixIntroState.active) return

    var selected by remember { mutableStateOf<AerixUiTheme>(AerixUiTheme.PREMIUM) }

    val accent = AerixThemeManager.currentAccent()

    fun confirm() {
        AerixPreferences.saveUiTheme(selected)
        AerixPreferences.saveUiPromptShown(true)
    }

    val panelShape = RoundedCornerShape(AerixRadii.panel)
    Dialog(
        onDismissRequest = { confirm() },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = panelShape,
            color = AerixSurface.panel,
            contentColor = AerixSurface.textPrimary,
            border = BorderStroke(AerixSpacing.hairline, AerixSurface.borderSoft),
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth(0.90f)
                .liquidGlass(
                    shape = panelShape,
                    tint = AerixSurface.panelGlassTint,
                    strength = 1f,
                    elevation = AerixMetrics.glassFloatingElevation
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.aerix_ui_picker_title),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AerixSurface.textPrimary
                    )
                    Text(
                        text = stringResource(R.string.aerix_ui_picker_subtitle),
                        fontSize = 12.sp,
                        color = AerixSurface.textSecondary
                    )
                }

                AerixUiTheme.values().forEach { theme ->
                    val active = theme == selected
                    val title = when (theme) {
                        AerixUiTheme.DEFAULT -> stringResource(R.string.aerix_ui_theme_default)
                        AerixUiTheme.PREMIUM -> stringResource(R.string.aerix_ui_theme_premium)
                        AerixUiTheme.BRO -> stringResource(R.string.aerix_ui_theme_bro)
                    }
                    val subtitle = when (theme) {
                        AerixUiTheme.DEFAULT -> stringResource(R.string.aerix_ui_theme_default_sub)
                        AerixUiTheme.PREMIUM -> stringResource(R.string.aerix_ui_theme_premium_sub)
                        AerixUiTheme.BRO -> stringResource(R.string.aerix_ui_theme_bro_sub)
                    }
                    val focusColor by animateColorAsState(
                        if (active) accent else AerixSurface.panelTrack,
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                        label = "uiOptionFocus"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AerixRadii.card))
                            .background(if (active) focusColor.copy(alpha = 0.14f) else AerixSurface.panelTrack)
                            .border(
                                BorderStroke(
                                    AerixSpacing.hairline,
                                    if (active) accent.copy(alpha = 0.65f) else AerixSurface.borderSoft
                                ),
                                RoundedCornerShape(AerixRadii.card)
                            )
                            .clickable(role = Role.RadioButton) { selected = theme }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ThemePreview(theme = theme, selected = active)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (active) AerixSurface.textPrimary else AerixSurface.textSecondary
                            )
                            Text(
                                text = subtitle,
                                fontSize = 11.5.sp,
                                color = AerixSurface.textMuted
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (active) accent else AerixSurface.panelRaised)
                                .border(
                                    BorderStroke(AerixSpacing.hairline, if (active) accent else AerixSurface.borderSoft),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (active) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(AerixSurface.canvas)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))

                val continueShape = RoundedCornerShape(AerixRadii.pill)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(continueShape)
                        .background(accent)
                        .clickable(role = Role.Button) { confirm() }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.aerix_ui_picker_continue),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AerixSurface.onAccent
                    )
                }
            }
        }
    }
}
