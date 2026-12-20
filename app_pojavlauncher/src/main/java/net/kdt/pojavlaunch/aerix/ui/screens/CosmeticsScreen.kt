/*
 * Aerix Launcher UI layer for PojavLauncher.
 * Dashboard Cosmetics page: every slot of the cosmetics universe is equipped here, outside the
 * game. Each choice writes the same AerixClientStore preference the in-game Client menu uses and
 * then runs the same sync (AerixClientCosmetics.syncCapeAssetsToAllClientInstances), so the
 * launcher and the overlay are two surfaces over one state and the bridge mod hot-reloads the
 * rewritten config/frames by timestamp, even while a game is running.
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

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import net.kdt.pojavlaunch.PojavApplication
import net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics
import net.kdt.pojavlaunch.aerix.client.AerixClientStore
import net.kdt.pojavlaunch.aerix.client.BackKind
import net.kdt.pojavlaunch.aerix.client.HeadKind
import net.kdt.pojavlaunch.aerix.components.PageHeader
import net.kdt.pojavlaunch.aerix.theme.AerixRadii
import net.kdt.pojavlaunch.aerix.theme.AerixSpacing
import net.kdt.pojavlaunch.aerix.theme.AerixSurface

/** One tile on the Cosmetics page. Colors drive the gradient well; a null [topHex] uses the panel. */
private data class CosmeticItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val topHex: Long? = null,
    val bottomHex: Long? = null,
    /** Small right-hand label (WING, TAIL, HAT, HALO, …); null for plain capes. */
    val badge: String? = null,
    /** Capped items (owner-only capes) cannot be equipped by other accounts. */
    val locked: Boolean = false
)

@Composable
fun CosmeticsScreen(activity: FragmentActivity) {
    AerixClientStore.init(activity)
    val context = activity.applicationContext

    // One equip path for every slot: store value -> persist -> sync all Aerix instances on the
    // background executor, exactly like the profile page's cape buttons (SocialProfileScreen).
    fun equip(block: () -> Unit) {
        block()
        AerixClientStore.persist()
        PojavApplication.sExecutorService.execute {
            synchronized(AerixClientCosmetics) {
                AerixClientCosmetics.syncCapeAssetsToAllClientInstances(context)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AerixSpacing.lg, vertical = AerixSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(AerixSpacing.md)
    ) {
        PageHeader(
            title = "Cosmetics",
            subtitle = "Equip anything from the universe - it applies to every Aerix Client instance and animates in-game."
        )

        // ── BACK: capes + wings + tails share the one back slot ────────────
        CosmeticSection(
            title = "Back - capes, wings & tails",
            hint = "Worn behind the player; the four animated capes keep their live frames.",
            selectedId = AerixClientStore.equippedCapeId,
            onOff = { equip { AerixClientStore.equippedCapeId = AerixClientStore.CAPE_NONE } },
            items = AerixClientCosmetics.backItems.map { cape ->
                CosmeticItem(
                    id = cape.id,
                    title = cape.title,
                    subtitle = cape.subtitle,
                    topHex = cape.topHex,
                    bottomHex = cape.bottomHex,
                    badge = when (cape.backKind) {
                        BackKind.CAPE -> null
                        BackKind.WING -> "WING"
                        BackKind.TAIL -> "TAIL"
                    },
                    locked = !AerixClientCosmetics.canEquipCape(cape)
                )
            },
            onEquip = { id -> equip { AerixClientStore.equippedCapeId = id } }
        )

        CosmeticSection(
            title = "Head - hats & halos",
            hint = "Painted onto the skin's hat layer and animated frame by frame.",
            selectedId = AerixClientStore.equippedHeadId,
            onOff = { equip { AerixClientStore.equippedHeadId = AerixClientStore.CAPE_NONE } },
            items = AerixClientCosmetics.heads.map { head ->
                CosmeticItem(
                    id = head.id,
                    title = head.title,
                    subtitle = head.subtitle,
                    topHex = head.topHex,
                    bottomHex = head.bottomHex,
                    badge = when (head.kind) {
                        HeadKind.HAT -> "HAT"
                        HeadKind.HALO -> "HALO"
                    }
                )
            },
            onEquip = { id -> equip { AerixClientStore.equippedHeadId = id } }
        )

        CosmeticSection(
            title = "Pets",
            hint = "A vanilla item orbits beside you for as long as it is equipped.",
            selectedId = AerixClientStore.equippedPetId,
            onOff = { equip { AerixClientStore.equippedPetId = AerixClientStore.CAPE_NONE } },
            items = AerixClientCosmetics.pets.map { pet ->
                CosmeticItem(id = pet.id, title = pet.title, subtitle = pet.subtitle)
            },
            onEquip = { id -> equip { AerixClientStore.equippedPetId = id } }
        )

        CosmeticSection(
            title = "Trails",
            hint = "Coloured dust (or hearts) sprinkled along your path while you move.",
            selectedId = AerixClientStore.equippedTrailId,
            onOff = { equip { AerixClientStore.equippedTrailId = AerixClientStore.CAPE_NONE } },
            items = AerixClientCosmetics.trails.map { trail ->
                CosmeticItem(
                    id = trail.id,
                    title = trail.title,
                    subtitle = trail.subtitle,
                    topHex = trail.colorHex,
                    bottomHex = 0xFF141519L
                )
            },
            onEquip = { id -> equip { AerixClientStore.equippedTrailId = id } }
        )

        CosmeticSection(
            title = "Emotes",
            hint = "Bound to the play button on the in-game emotes tab.",
            selectedId = AerixClientStore.equippedEmoteId,
            onOff = { equip { AerixClientStore.equippedEmoteId = AerixClientStore.CAPE_NONE } },
            items = AerixClientCosmetics.emotes.map { emote ->
                CosmeticItem(id = emote.id, title = emote.title, subtitle = emote.subtitle)
            },
            onEquip = { id -> equip { AerixClientStore.equippedEmoteId = id } }
        )

        CosmeticSection(
            title = "Fist styles",
            hint = "Dresses every attack burst; the style demos when you trigger it in-game.",
            selectedId = AerixClientStore.equippedFistId,
            onOff = { equip { AerixClientStore.equippedFistId = AerixClientStore.CAPE_NONE } },
            items = AerixClientCosmetics.fists.map { fist ->
                CosmeticItem(
                    id = fist.id,
                    title = fist.title,
                    subtitle = fist.subtitle,
                    topHex = fist.burstHex,
                    bottomHex = 0xFF141519L
                )
            },
            onEquip = { id -> equip { AerixClientStore.equippedFistId = id } }
        )

        Text(
            text = "Equipping from here, from the profile page or from the in-game Client menu all " +
                "write the same choice - pick any surface, they stay in step.",
            fontSize = 11.sp,
            color = AerixSurface.textSecondary,
            modifier = Modifier.padding(bottom = AerixSpacing.lg)
        )
    }
}

@Composable
private fun CosmeticSection(
    title: String,
    hint: String,
    selectedId: String,
    onOff: () -> Unit,
    items: List<CosmeticItem>,
    onEquip: (String) -> Unit
) {
    val anyEquipped = selectedId != AerixClientStore.CAPE_NONE
    Column(verticalArrangement = Arrangement.spacedBy(AerixSpacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = AerixSurface.textPrimary
            )
            Spacer(Modifier.width(AerixSpacing.xs))
            if (anyEquipped) {
                Text(
                    text = "OFF",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = AerixSurface.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(AerixRadii.control))
                        .clickable { onOff() }
                        .padding(horizontal = AerixSpacing.sm, vertical = 2.dp)
                )
            }
        }
        Text(text = hint, fontSize = 11.sp, color = AerixSurface.textSecondary, maxLines = 2)
        items.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AerixSpacing.sm)
            ) {
                rowItems.forEach { item ->
                    CosmeticCard(
                        item = item,
                        selected = item.id == selectedId,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            // Tapping the equipped item takes it off; tapping another equips it.
                            if (item.id == selectedId) onOff() else onEquip(item.id)
                        }
                    )
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CosmeticCard(
    item: CosmeticItem,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(AerixRadii.card)
    val wellTop = Color(item.topHex ?: 0xFF2C3038L)
    val wellBottom = Color(item.bottomHex ?: 0xFF1C1E24L)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) AerixSurface.panelRaised else AerixSurface.panel)
            .clickable(enabled = !item.locked, onClick = onClick)
            .padding(AerixSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AerixSpacing.sm)
    ) {
        CosmeticWell(top = wellTop, bottom = wellBottom, shape = shape)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AerixSurface.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (selected) {
                    Text(
                        text = " ✓",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = AerixSurface.textPrimary
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.badge != null) {
                    Text(
                        text = item.badge,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.6.sp,
                        color = AerixSurface.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(AerixRadii.control))
                            .background(AerixSurface.panelRaised)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = if (item.locked) "locked - owner account only" else item.subtitle,
                    fontSize = 10.sp,
                    color = AerixSurface.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** The gradient colour well that gives each cosmetic its own identity at a glance. */
@Composable
private fun CosmeticWell(top: Color, bottom: Color, shape: RoundedCornerShape) {
    Spacer(
        modifier = Modifier
            .size(30.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(top, bottom)))
    )
}
