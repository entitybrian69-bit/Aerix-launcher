package net.kdt.pojavlaunch.aerix.client

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import net.kdt.pojavlaunch.aerix.social.SocialBackend
import net.kdt.pojavlaunch.instances.Instances
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class CapeAnimStyle {
    EMBERS,
    LASER_SCAN,
    ECLIPSE,
    FLAMES,
    LIGHTNING,
    VORTEX,
    AURORA,
    MATRIX,
    STARFIELD,
    FROST,
    PETALS,
    GOLD_SHEEN,
    SONIC_RINGS,
    ROYAL_CREST,
    CELESTIAL_WINGS,
    PRISM,
    WAVES,
    GLITCH,
    HEARTBEAT
}

/**
 * What a back-slot item actually draws. All three ride the same 12-frame `aerix_cape_frames`
 * pipeline - the frame builder just paints a different picture:
 *  - [CAPE] is the classic gradient cloth with an emblem,
 *  - [WING] is a feathered silhouette (transparent cloth) that flaps frame by frame,
 *  - [TAIL] is a narrow curling strip that swings below the shoulders.
 */
enum class BackKind { CAPE, WING, TAIL }

data class ClientCapeSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val topHex: Long,
    val bottomHex: Long,
    val emblemHex: Long,
    val animStyle: CapeAnimStyle,
    val requiredEmail: String? = null,
    val badgeText: String? = null,
    val backKind: BackKind = BackKind.CAPE
) {
    fun isUnlockedFor(email: String?): Boolean {
        val req = requiredEmail ?: return true
        return email?.trim()?.equals(req, ignoreCase = true) == true
    }
}

/** What a head-slot item draws onto the skin's hat layer: a [HAT] shell or a glowing [HALO]. */
enum class HeadKind { HAT, HALO }

/** A head-slot cosmetic: painted onto the second skin layer so the game itself renders it. */
data class ClientHeadSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val kind: HeadKind,
    /** Generator style key consumed by [AerixClientCosmetics.buildHeadFrameBitmap]. */
    val style: String,
    val topHex: Long,
    val bottomHex: Long,
    val emblemHex: Long
)

/** A pet-slot cosmetic: a client-side item that floats alongside the player. */
data class ClientPetSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    /** Registry name of the item the pet renders as, e.g. `minecraft:totem_of_undying`. */
    val itemIdent: String
)

/** A trail-slot cosmetic: coloured dust (or hearts) sprinkled behind the moving player. */
data class ClientTrailSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val colorHex: Long,
    /** Particle family the game side tries to spawn: `DUST` (always) or `HEART` (best effort). */
    val particle: String,
    val size: Float
)

/** An emote-slot cosmetic: a scripted burst of vanilla actions the bridge plays on demand. */
data class ClientEmoteSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    /** Script key the bridge understands: WAVE, BOW, CHEER, FLEX, JIG or TAUNT. */
    val script: String
)

/** A fist-slot cosmetic: how the bridge dresses up the player's own attack swings. */
data class ClientFistSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    /** Minimum milliseconds between decorated bursts while attacking. */
    val cadenceMs: Int,
    /** Whether each decorated burst also nudges the player forward (a jab lunge). */
    val lunge: Boolean,
    /** RGB burst colour for the hit sparks. */
    val burstHex: Long
)

object AerixClientCosmetics {
    const val OWNER_EMAIL = "entitybrian69@gmail.com"
    const val CO_OWNER_EMAIL = "kushaladhikari982648@gmail.com"

    /** The Animated Capes displayed in the Aerix Client Capes menu; the UI reads this list's size. */
    val capes: List<ClientCapeSpec> = listOf(
        ClientCapeSpec(
            id = "crimson_sovereign",
            title = "Crimson Sovereign",
            subtitle = "Pulsing crimson emblem + rising embers",
            topHex = 0xFFDC1E3AL,
            bottomHex = 0xFF1A0E12L,
            emblemHex = 0xFFFF4D6AL,
            animStyle = CapeAnimStyle.EMBERS,
            badgeText = "DEFAULT"
        ),
        ClientCapeSpec(
            id = "phantom_obsidian",
            title = "Phantom Obsidian",
            subtitle = "Dark gray carbon weave + crimson scan",
            topHex = 0xFF282B34L,
            bottomHex = 0xFF111216L,
            emblemHex = 0xFFDC1E3AL,
            animStyle = CapeAnimStyle.LASER_SCAN
        ),
        ClientCapeSpec(
            id = "blood_moon",
            title = "Blood Moon",
            subtitle = "Crimson lunar eclipse + night mist",
            topHex = 0xFF5A0D1BL,
            bottomHex = 0xFF120B10L,
            emblemHex = 0xFFFF2E4CL,
            animStyle = CapeAnimStyle.ECLIPSE
        ),
        ClientCapeSpec(
            id = "inferno_dragon",
            title = "Inferno Blaze",
            subtitle = "Molten lava veins + rising fire",
            topHex = 0xFFB5192BL,
            bottomHex = 0xFF2B0B0EL,
            emblemHex = 0xFFFF9F1CL,
            animStyle = CapeAnimStyle.FLAMES
        ),
        ClientCapeSpec(
            id = "crimson_storm",
            title = "Crimson Storm",
            subtitle = "Forked red lightning on dark slate",
            topHex = 0xFF22252EL,
            bottomHex = 0xFF0E1015L,
            emblemHex = 0xFFFF3355L,
            animStyle = CapeAnimStyle.LIGHTNING
        ),
        ClientCapeSpec(
            id = "ender_vortex",
            title = "Ender Vortex",
            subtitle = "Swirling void portal + rift sparks",
            topHex = 0xFF3A1C6EL,
            bottomHex = 0xFF0E091AL,
            emblemHex = 0xFFC77DFFL,
            animStyle = CapeAnimStyle.VORTEX
        ),
        ClientCapeSpec(
            id = "aurora_drift",
            title = "Aurora Borealis",
            subtitle = "Flowing northern-lights ribbons",
            topHex = 0xFF154E56L,
            bottomHex = 0xFF121829L,
            emblemHex = 0xFF5CE1E6L,
            animStyle = CapeAnimStyle.AURORA
        ),
        ClientCapeSpec(
            id = "cyber_matrix",
            title = "Cyber Matrix",
            subtitle = "Digital rain over dark steel",
            topHex = 0xFF123524L,
            bottomHex = 0xFF0B1410L,
            emblemHex = 0xFF2CEAA3L,
            animStyle = CapeAnimStyle.MATRIX
        ),
        ClientCapeSpec(
            id = "cosmic_nebula",
            title = "Cosmic Nebula",
            subtitle = "Twinkling stars + shooting comet",
            topHex = 0xFF241B4BL,
            bottomHex = 0xFF0B0A16L,
            emblemHex = 0xFF9BF6FFL,
            animStyle = CapeAnimStyle.STARFIELD
        ),
        ClientCapeSpec(
            id = "glacier_shards",
            title = "Glacier Frost",
            subtitle = "Drifting ice shards + crystal pulse",
            topHex = 0xFF25688AL,
            bottomHex = 0xFF102332L,
            emblemHex = 0xFFD8F8FFL,
            animStyle = CapeAnimStyle.FROST
        ),
        ClientCapeSpec(
            id = "sakura_wind",
            title = "Sakura Tempest",
            subtitle = "Drifting blossom petals at dusk",
            topHex = 0xFF6B2446L,
            bottomHex = 0xFF1B121CL,
            emblemHex = 0xFFFFB3D9L,
            animStyle = CapeAnimStyle.PETALS
        ),
        ClientCapeSpec(
            id = "golden_monarch",
            title = "Golden Monarch",
            subtitle = "Sweeping royal gold sheen",
            topHex = 0xFF7D5310L,
            bottomHex = 0xFF1F160AL,
            emblemHex = 0xFFFFD166L,
            animStyle = CapeAnimStyle.GOLD_SHEEN
        ),
        ClientCapeSpec(
            id = "sculk_pulse",
            title = "Sculk Warden",
            subtitle = "Sonic soul rings in deep dark",
            topHex = 0xFF0B3942L,
            bottomHex = 0xFF071318L,
            emblemHex = 0xFF2EC4B6L,
            animStyle = CapeAnimStyle.SONIC_RINGS
        ),
        ClientCapeSpec(
            id = "prism_rainbow",
            title = "Prism Rift",
            subtitle = "Refracted rainbow bands sweeping across",
            topHex = 0xFF1B1B3BL,
            bottomHex = 0xFF0B0B14L,
            emblemHex = 0xFFFFFFFF,
            animStyle = CapeAnimStyle.PRISM
        ),
        ClientCapeSpec(
            id = "tidal_caller",
            title = "Tidecaller",
            subtitle = "Rolling ocean crests + rising foam",
            topHex = 0xFF0F4C5CL,
            bottomHex = 0xFF071A22L,
            emblemHex = 0xFF7FE3F0L,
            animStyle = CapeAnimStyle.WAVES
        ),
        ClientCapeSpec(
            id = "glitch_protocol",
            title = "Glitch Protocol",
            subtitle = "Torn signal slices + data static",
            topHex = 0xFF2A2A35L,
            bottomHex = 0xFF0D0D12L,
            emblemHex = 0xFFFF3CACL,
            animStyle = CapeAnimStyle.GLITCH
        ),
        ClientCapeSpec(
            id = "vital_pulse",
            title = "Vital Pulse",
            subtitle = "Beating heart + shockwave rings",
            topHex = 0xFF8A1533L,
            bottomHex = 0xFF1A0A12L,
            emblemHex = 0xFFFF6B81L,
            animStyle = CapeAnimStyle.HEARTBEAT
        ),
        ClientCapeSpec(
            id = "owner_crimson",
            title = "Owner Sovereign",
            subtitle = "Exclusive Royal Crimson & Gold Crest",
            topHex = 0xFFDC1E3AL,
            bottomHex = 0xFF3B0611L,
            emblemHex = 0xFFFFD166L,
            animStyle = CapeAnimStyle.ROYAL_CREST,
            requiredEmail = OWNER_EMAIL,
            badgeText = "(OWNER)"
        ),
        ClientCapeSpec(
            id = "coowner_celestial",
            title = "Co-Owner Celestial",
            subtitle = "Exclusive Sky-Blue Starlight Mantle",
            topHex = 0xFF2EB8E6L,
            bottomHex = 0xFF0A283DL,
            emblemHex = 0xFFE6FCFFL,
            animStyle = CapeAnimStyle.CELESTIAL_WINGS,
            requiredEmail = CO_OWNER_EMAIL,
            badgeText = "(CO-OWNER)"
        )
    )

    /**
     * Wing-slot items shown alongside the capes: same back slot, same 12-frame pipeline, but the
     * frame builder paints a feathered silhouette on transparent cloth instead of a gradient.
     */
    val wings: List<ClientCapeSpec> = listOf(
        ClientCapeSpec(
            id = "wings_of_dawn",
            title = "Wings of Dawn",
            subtitle = "Gilded feathers that catch the light",
            topHex = 0xFFFFF6E8L,
            bottomHex = 0xFFD9C79AL,
            emblemHex = 0xFFFFD166L,
            animStyle = CapeAnimStyle.GOLD_SHEEN,
            backKind = BackKind.WING
        ),
        ClientCapeSpec(
            id = "shadow_pinions",
            title = "Shadow Pinions",
            subtitle = "Void-black pinions with an eclipse sheen",
            topHex = 0xFF17121FL,
            bottomHex = 0xFF0B0810L,
            emblemHex = 0xFF9B6BFFL,
            animStyle = CapeAnimStyle.ECLIPSE,
            backKind = BackKind.WING
        ),
        ClientCapeSpec(
            id = "frost_feathers",
            title = "Frost Feathers",
            subtitle = "Ice-plumes shedding a permanent glint",
            topHex = 0xFFDFF3FFL,
            bottomHex = 0xFFA9D4E8L,
            emblemHex = 0xFFFFFFFFL,
            animStyle = CapeAnimStyle.FROST,
            backKind = BackKind.WING
        ),
        ClientCapeSpec(
            id = "ember_talons",
            title = "Ember Talons",
            subtitle = "Molten primaries that flicker like fire",
            topHex = 0xFFE86A2AL,
            bottomHex = 0xFF5C1A08L,
            emblemHex = 0xFFE5B567L,
            animStyle = CapeAnimStyle.FLAMES,
            backKind = BackKind.WING
        ),
        ClientCapeSpec(
            id = "void_rapture",
            title = "Void Rapture",
            subtitle = "Deep-space wings rimmed in aurora",
            topHex = 0xFF241348L,
            bottomHex = 0xFF0C0718L,
            emblemHex = 0xFF3DF5E0L,
            animStyle = CapeAnimStyle.AURORA,
            backKind = BackKind.WING
        ),
        ClientCapeSpec(
            id = "verdant_span",
            title = "Verdant Span",
            subtitle = "Jungle-green plumage, freshly unfurled",
            topHex = 0xFF2E7D4FL,
            bottomHex = 0xFF0E2A1CL,
            emblemHex = 0xFF7FFF3CL,
            animStyle = CapeAnimStyle.PETALS,
            backKind = BackKind.WING
        )
    )

    /** Tail-slot items: a narrow animated strip painted into the same back-frame sheet. */
    val tails: List<ClientCapeSpec> = listOf(
        ClientCapeSpec(
            id = "tail_fox",
            title = "Fox Tail",
            subtitle = "A bushy brush that sways with every step",
            topHex = 0xFFF4923EL,
            bottomHex = 0xFF4A2010L,
            emblemHex = 0xFFFFF2E0L,
            animStyle = CapeAnimStyle.PETALS,
            backKind = BackKind.TAIL
        ),
        ClientCapeSpec(
            id = "tail_nether",
            title = "Nether Whip",
            subtitle = "A smouldering lash straight from the basalt deltas",
            topHex = 0xFFD8384AL,
            bottomHex = 0xFF3A0A10L,
            emblemHex = 0xFFFFF0F0L,
            animStyle = CapeAnimStyle.EMBERS,
            backKind = BackKind.TAIL
        ),
        ClientCapeSpec(
            id = "tail_serpent",
            title = "Serpent Coil",
            subtitle = "A teal coil that ripples like open water",
            topHex = 0xFF2EC4B6L,
            bottomHex = 0xFF0A2E33L,
            emblemHex = 0xFF7FFF3CL,
            animStyle = CapeAnimStyle.WAVES,
            backKind = BackKind.TAIL
        ),
        ClientCapeSpec(
            id = "tail_astro",
            title = "Astro Tail",
            subtitle = "A comet streak speckled with starlight",
            topHex = 0xFF1B1B3BL,
            bottomHex = 0xFF0B0B14L,
            emblemHex = 0xFFFFD166L,
            animStyle = CapeAnimStyle.STARFIELD,
            backKind = BackKind.TAIL
        )
    )

    /** Everything that can occupy the single back slot, in the order the menu shows it. */
    val backItems: List<ClientCapeSpec> get() = capes + wings + tails

    /** Head-slot cosmetics painted onto the skin's hat layer (64×64, shell region only). */
    val heads: List<ClientHeadSpec> = listOf(
        ClientHeadSpec(
            id = "hat_gold_crown", title = "Aureate Crown",
            subtitle = "A jewelled band with a twinkling gem", kind = HeadKind.HAT,
            style = "GOLD_CROWN",
            topHex = 0xFFFFD166L, bottomHex = 0xFFC99A2EL, emblemHex = 0xFFFFF6E8L
        ),
        ClientHeadSpec(
            id = "hat_knit_beanie", title = "Knit Beanie",
            subtitle = "A cosy brimmed cap for cold biomes", kind = HeadKind.HAT,
            style = "KNIT_BEANIE",
            topHex = 0xFFE0596BL, bottomHex = 0xFF9E2A3BL, emblemHex = 0xFFFFF0E0L
        ),
        ClientHeadSpec(
            id = "hat_pulse_cans", title = "Pulse Cans",
            subtitle = "Headphones with a live equaliser", kind = HeadKind.HAT,
            style = "PULSE_HEADPHONES",
            topHex = 0xFF2A2A35L, bottomHex = 0xFF0D0D12L, emblemHex = 0xFF3DF5E0L
        ),
        ClientHeadSpec(
            id = "hat_cat_ears", title = "Cat Ears",
            subtitle = "Twitching ears that never sit still", kind = HeadKind.HAT,
            style = "CAT_EARS",
            topHex = 0xFFFFF3EFL, bottomHex = 0xFFF3A6B8L, emblemHex = 0xFFE0596BL
        ),
        ClientHeadSpec(
            id = "hat_bandana", title = "Crimson Bandana",
            subtitle = "A tied band with a fluttering knot", kind = HeadKind.HAT,
            style = "BANDANA",
            topHex = 0xFFD8384AL, bottomHex = 0xFF7A1220L, emblemHex = 0xFFFFF0F0L
        ),
        ClientHeadSpec(
            id = "hat_ghost_visor", title = "Ghost Visor",
            subtitle = "A scanning visor from a dead ship", kind = HeadKind.HAT,
            style = "GHOST_VISOR",
            topHex = 0xFF2A3448L, bottomHex = 0xFF10151EL, emblemHex = 0xFF3DF5E0L
        ),
        ClientHeadSpec(
            id = "halo_solar", title = "Solar Halo",
            subtitle = "A ring of sunlight pulsing overhead", kind = HeadKind.HALO,
            style = "SOLAR",
            topHex = 0xFFFFD166L, bottomHex = 0xFFE0A93EL, emblemHex = 0xFFFFF9E0L
        ),
        ClientHeadSpec(
            id = "halo_neon", title = "Neon Halo",
            subtitle = "A buzzing cyan ring with a live flicker", kind = HeadKind.HALO,
            style = "NEON",
            topHex = 0xFF3DF5E0L, bottomHex = 0xFF12A89BL, emblemHex = 0xFFFFFFFFL
        ),
        ClientHeadSpec(
            id = "halo_void", title = "Void Halo",
            subtitle = "A purple ring trailed by drifting motes", kind = HeadKind.HALO,
            style = "VOID",
            topHex = 0xFF9B6BFFL, bottomHex = 0xFF5B34C4L, emblemHex = 0xFF3DF5E0L
        ),
        ClientHeadSpec(
            id = "halo_ember", title = "Ember Halo",
            subtitle = "A smouldering ring shedding sparks", kind = HeadKind.HALO,
            style = "EMBER",
            topHex = 0xFFFF6B35L, bottomHex = 0xFFD8384AL, emblemHex = 0xFFFFF0B8L
        )
    )

    /** Pet-slot cosmetics: a client-side item that bobs along beside the player. */
    val pets: List<ClientPetSpec> = listOf(
        ClientPetSpec("pet_totem_spirit", "Totem Spirit", "A totem that refuses to stay still", "minecraft:totem_of_undying"),
        ClientPetSpec("pet_ender_orb", "Ender Orb", "A pearl caught mid-throw, forever", "minecraft:ender_pearl"),
        ClientPetSpec("pet_dragon_skull", "Dragon Skull", "A tiny head that still remembers the End", "minecraft:dragon_head"),
        ClientPetSpec("pet_bone_buddy", "Bone Buddy", "A grinning skull for company", "minecraft:wither_skeleton_skull"),
        ClientPetSpec("pet_allay_echo", "Allay Echo", "A blue echo of the friendliest mob", "minecraft:allay_spawn_egg"),
        ClientPetSpec("pet_crystal_shard", "Crystal Shard", "A humming amethyst fragment", "minecraft:amethyst_shard"),
        ClientPetSpec("pet_gilded_snack", "Gilded Snack", "An apple nobody is allowed to eat", "minecraft:golden_apple"),
        ClientPetSpec("pet_nautilus", "Nautilus Shell", "A spiral from a sunken temple", "minecraft:nautilus_shell")
    )

    /** Trail-slot cosmetics: coloured particles sprinkled along the player's recent path. */
    val trails: List<ClientTrailSpec> = listOf(
        ClientTrailSpec("trail_ember_fade", "Ember Fade", "Orange sparks that cool as they drift", 0xFFFF6B35L, "DUST", 1.2f),
        ClientTrailSpec("trail_frost_wisp", "Frost Wisp", "Pale-blue powder that hangs in the air", 0xFF9BE8FFL, "DUST", 1.0f),
        ClientTrailSpec("trail_soul_ink", "Soul Ink", "Soul-blue motes with a soft glow", 0xFF4FE3FFL, "DUST", 1.1f),
        ClientTrailSpec("trail_venom", "Venom Drip", "Acid-green specks that sizzle", 0xFF7FFF3CL, "DUST", 1.0f),
        ClientTrailSpec("trail_rose_dust", "Rose Dust", "A trail of tiny hearts", 0xFFFF6FA5L, "HEART", 1.0f),
        ClientTrailSpec("trail_void_smoke", "Void Smoke", "Violet smoke swallowed by the dark", 0xFF9B6BFFL, "DUST", 1.4f),
        ClientTrailSpec("trail_gold_rush", "Gold Rush", "A glittering trail of loot shine", 0xFFFFD166L, "DUST", 1.0f),
        ClientTrailSpec("trail_cyan_pulse", "Cyan Pulse", "Electric teal chips of light", 0xFF3DF5E0L, "DUST", 0.9f)
    )

    /** Emote-slot cosmetics: vanilla-action scripts the bridge plays on demand. */
    val emotes: List<ClientEmoteSpec> = listOf(
        ClientEmoteSpec("emote_wave", "Wave", "A friendly four-beat arm wave", "WAVE"),
        ClientEmoteSpec("emote_bow", "Bow", "A slow, respectful bow", "BOW"),
        ClientEmoteSpec("emote_cheer", "Cheer", "Crouch-bounce with a fist pump", "CHEER"),
        ClientEmoteSpec("emote_flex", "Flex", "A rapid flurry of arm swings", "FLEX"),
        ClientEmoteSpec("emote_jig", "Jig", "A sidestep dance of crouch pulses", "JIG"),
        ClientEmoteSpec("emote_taunt", "Taunt", "Two quick ducks and a jab", "TAUNT")
    )

    /** Fist-slot cosmetics: how attack bursts are dressed up by the bridge. */
    val fists: List<ClientFistSpec> = listOf(
        ClientFistSpec("fist_quick_jab", "Quick Jab", "Fast golden sparks, no lunge", 260, false, 0xFFFFE86AL),
            ClientFistSpec("fist_heavy_hook", "Heavy Hook", "Slow orange bursts with a lunge", 700, true, 0xFFFF6B35L),
        ClientFistSpec("fist_flurry", "Flurry", "White crackle at maximum cadence", 150, false, 0xFFFFFFFFL),
        ClientFistSpec("fist_uppercut", "Uppercut", "Green flash with an upward lunge", 550, true, 0xFF7FFF3CL),
        ClientFistSpec("fist_royal_guard", "Royal Guard", "Regal gold sparks on a measured beat", 900, false, 0xFFFFD166L),
        ClientFistSpec("fist_shadow_strike", "Shadow Strike", "Violet bursts that lunge from the dark", 400, true, 0xFF9B6BFFL)
    )

    fun currentEmail(): String? = SocialBackend.email

    fun canEquipCape(spec: ClientCapeSpec): Boolean = spec.isUnlockedFor(currentEmail())

    /**
     * The cape this player actually wears, or null when they have chosen none.
     *
     * It returns null rather than falling back to a cape: an unequipped cape that silently becomes
     * "Crimson Sovereign" is exactly the bug where a player saw a cape nobody had picked. A cape
     * the account cannot equip (a co-owner cape on someone else's account) is likewise treated as
     * unequipped instead of being swapped for a different one.
     */
    fun effectiveCapeSpec(): ClientCapeSpec? {
        if (AerixClientStore.equippedCapeId == AerixClientStore.CAPE_NONE) return null
        val wanted = backItems.firstOrNull { it.id == AerixClientStore.equippedCapeId } ?: return null
        return wanted.takeIf { canEquipCape(it) }
    }

    /** The head-slot item currently worn, or null when the slot is off. All head items are free. */
    fun effectiveHeadSpec(): ClientHeadSpec? {
        if (AerixClientStore.equippedHeadId == AerixClientStore.CAPE_NONE) return null
        return heads.firstOrNull { it.id == AerixClientStore.equippedHeadId }
    }

    /** The pet currently following the player, or null when the slot is off. */
    fun effectivePetSpec(): ClientPetSpec? {
        if (AerixClientStore.equippedPetId == AerixClientStore.CAPE_NONE) return null
        return pets.firstOrNull { it.id == AerixClientStore.equippedPetId }
    }

    /** The trail currently worn, or null when the slot is off. */
    fun effectiveTrailSpec(): ClientTrailSpec? {
        if (AerixClientStore.equippedTrailId == AerixClientStore.CAPE_NONE) return null
        return trails.firstOrNull { it.id == AerixClientStore.equippedTrailId }
    }

    /** The emote bound to the play button, or null when the slot is off. */
    fun effectiveEmoteSpec(): ClientEmoteSpec? {
        if (AerixClientStore.equippedEmoteId == AerixClientStore.CAPE_NONE) return null
        return emotes.firstOrNull { it.id == AerixClientStore.equippedEmoteId }
    }

    /** The fist style dressing the player's attacks, or null when the slot is off. */
    fun effectiveFistSpec(): ClientFistSpec? {
        if (AerixClientStore.equippedFistId == AerixClientStore.CAPE_NONE) return null
        return fists.firstOrNull { it.id == AerixClientStore.equippedFistId }
    }

    /** Whether the player has picked an Aerix cape; a cape the account cannot equip does not count. */
    fun hasEquippedCape(): Boolean = effectiveCapeSpec() != null

    private fun resolveImportedCapeBytes(): ByteArray? = runCatching {
        val account = net.kdt.pojavlaunch.aerix.bridge.PojavAccountBridge.current ?: return@runCatching null
        val file = net.kdt.pojavlaunch.aerix.bridge.PojavAccountBridge.customCapeFile(account.source)
        if (!file.isFile || file.length() <= 0L) return@runCatching null
        val bytes = file.readBytes()
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
        val valid = decoded.width in 22..1024 && decoded.height in 17..1024
        decoded.recycle()
        bytes.takeIf { valid }
    }.getOrNull()

    /**
     * Generates a genuine `64×32` Minecraft Cape + Elytra PNG byte array served by `AerixSkinServer`:
     * - Front/Back/Sides Cape UV: `(0..21, 0..16)` (Front visible face = `1..10, 1..16`)
     * - Elytra Wing UV: `(22..45, 0..21)` so wearing an Elytra renders matching custom wings too!
     */
    fun resolveInGameCapeBytes(context: Context): ByteArray? = runCatching {
        AerixClientStore.init(context)
        if (AerixClientStore.equippedCapeId == "custom") {
            resolveImportedCapeBytes()?.let { return@runCatching it }
        }
        // No Aerix cape equipped means no cape at all - not a generated one. The game falls back to
        // whatever the account itself owns, which is the whole point.
        val spec = effectiveCapeSpec() ?: return@runCatching null

        val bmp = buildAnimatedCapeFrameBitmap(spec, frameIndex = 0, totalFrames = 12)
        ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }.getOrNull()

    /**
     * Writes 12 live-animated `64×32` PNG frames (`frame_00.png`..`frame_11.png`) + `meta.properties`
     * into `<instanceGameDir>/config/aerix_cape_frames/` and syncs `<instanceGameDir>/config/waveycapes.json`
     * so `AerixClientMod` + `WaveyCapes` animate AND wave the cape live in-game!
     */
    /** Last outcome of [syncCapeAssetsToInstance], shown in the Client menu so a silent failure
     *  cannot hide behind a switch that looks enabled. */
    @Volatile
    @JvmStatic
    var lastCapeSyncStatus: String = "Not synced in this session"
        private set

    fun syncCapeAssetsToInstance(context: Context, instanceGameDir: File) {
        runCatching {
            AerixClientStore.init(context)
            val spec = effectiveCapeSpec()
            val importedCape = if (AerixClientStore.equippedCapeId == "custom") resolveImportedCapeBytes() else null
            val configDir = File(instanceGameDir, "config").apply { mkdirs() }
            val framesDir = File(configDir, "aerix_cape_frames").apply { mkdirs() }

            // The other slots ride along with every cape sync: head frames need no re-animating
            // when only a pet changed, but rewriting both is cheaper than tracking dirty slots,
            // and the bridge hot-reloads either file by timestamp anyway.
            val extras = syncHeadAssetsTo(configDir) + " · " + syncSlotConfigTo(configDir)

            // Nothing equipped: clear the frames an earlier choice left behind. Leaving them would
            // keep drawing a cape the player has since taken off, because the bridge mod reads the
            // folder, not the launcher's preferences.
            if (spec == null && importedCape == null) {
                framesDir.listFiles()?.forEach { it.delete() }
                File(configDir, "waveycapes.json").delete()
                lastCapeSyncStatus =
                    "No cape equipped; removed the frames of the previous one · $extras"
                return@runCatching
            }

            val total = 12
            for (i in 0 until total) {
                val outFile = File(framesDir, String.format(java.util.Locale.ROOT, "frame_%02d.png", i))
                if (importedCape != null) {
                    FileOutputStream(outFile).use { it.write(importedCape) }
                } else {
                    val bmp = buildAnimatedCapeFrameBitmap(spec!!, frameIndex = i, totalFrames = total)
                    FileOutputStream(outFile).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 100, fos) }
                }
            }
            val now = System.currentTimeMillis()
            val metaFile = File(framesDir, "meta.properties")
            metaFile.writeText(
                buildString {
                    appendLine("capeId=${if (importedCape != null) "custom" else spec?.id ?: AerixClientStore.CAPE_NONE}")
                    appendLine("frames=$total")
                    appendLine("waving=${AerixClientStore.wavingCapeEnabled}")
                    appendLine("updatedAtMs=$now")
                }
            )
            metaFile.setLastModified(now)

            // Exact WaveyCapes v2 config schema (`dev.tr7zw.waveycapes.versionless.Config`)
            val waveyOn = AerixClientStore.wavingCapeEnabled
            val waveyJson = """
                {
                  "configVersion": 2,
                  "windMode": "${if (waveyOn) "WAVES" else "NONE"}",
                  "capeStyle": "${if (waveyOn) "SMOOTH" else "BLOCKY"}",
                  "capeMovement": "${if (waveyOn) "BASIC_SIMULATION_3D" else "VANILLA"}",
                  "gravity": 24,
                  "heightMultiplier": 7,
                  "straveMultiplier": 3
                }
            """.trimIndent()
            val waveyFile = File(configDir, "waveycapes.json")
            waveyFile.writeText(waveyJson)
            waveyFile.setLastModified(now)
            val bytes = framesDir.listFiles()?.sumOf { it.length() } ?: 0L
            lastCapeSyncStatus = "Wrote $total frames (${bytes} B) for " +
                "${if (importedCape != null) "your imported cape" else spec?.id} into ${framesDir.name}; " +
                "bridge mod: ${AerixClientModBridge.lastStatus} · $extras"
        }.onFailure { error ->
            lastCapeSyncStatus = "Could not write cape frames: ${error.message ?: error.javaClass.simpleName}"
            android.util.Log.w("AerixCapes", "Cape frame sync failed", error)
        }
    }

    fun syncCapeAssetsToAllClientInstances(context: Context) {
        runCatching {
            val all = Instances.loadAllInstances()
            for (inst in all) {
                if (AerixClientInstaller.isManagedInstance(inst)) {
                    inst.gameDirectory?.let { syncCapeAssetsToInstance(context, it) }
                }
            }
        }
    }

    /**
     * Writes the 12 animated `64×64` head-overlay frames (`frame_00.png`..`frame_11.png`) +
     * `meta.properties` into `<config>/aerix_head_frames/`, or clears the folder when the head
     * slot is off. The bridge mod composites these onto the live skin's hat layer.
     */
    private fun syncHeadAssetsTo(configDir: File): String {
        val headSpec = effectiveHeadSpec()
        val headDir = File(configDir, "aerix_head_frames")
        if (headSpec == null) {
            headDir.listFiles()?.forEach { it.delete() }
            return "head: off"
        }
        headDir.mkdirs()
        val total = 12
        for (i in 0 until total) {
            val bmp = buildHeadFrameBitmap(headSpec, frameIndex = i, totalFrames = total)
            FileOutputStream(File(headDir, String.format(java.util.Locale.ROOT, "frame_%02d.png", i)))
                .use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 100, fos) }
        }
        File(headDir, "meta.properties").writeText(
            buildString {
                appendLine("headId=${headSpec.id}")
                appendLine("kind=${headSpec.kind.name}")
                appendLine("style=${headSpec.style}")
                appendLine("frames=$total")
                appendLine("updatedAtMs=${System.currentTimeMillis()}")
            }
        )
        return "head: ${headSpec.title}"
    }

    /**
     * Writes `<config>/aerix_cosmetics.properties` - one line per slot - so the bridge mod knows
     * which pet, trail, emote and fist style to run. Removes the file when every slot is off.
     */
    private fun syncSlotConfigTo(configDir: File): String {
        val back = effectiveCapeSpec()
        val head = effectiveHeadSpec()
        val pet = effectivePetSpec()
        val trail = effectiveTrailSpec()
        val emote = effectiveEmoteSpec()
        val fist = effectiveFistSpec()
        val file = File(configDir, "aerix_cosmetics.properties")
        if (back == null && head == null && pet == null && trail == null && emote == null && fist == null) {
            file.delete()
            return "slots: all off"
        }
        fun rgb(value: Long?): String =
            value?.let { String.format(java.util.Locale.ROOT, "%06X", it and 0xFFFFFFL) } ?: ""
        file.writeText(
            buildString {
                appendLine("back=${back?.id ?: AerixClientStore.CAPE_NONE}")
                appendLine("head=${head?.id ?: AerixClientStore.CAPE_NONE}")
                appendLine("pet=${pet?.id ?: AerixClientStore.CAPE_NONE}")
                appendLine("petItem=${pet?.itemIdent ?: ""}")
                appendLine("trail=${trail?.id ?: AerixClientStore.CAPE_NONE}")
                appendLine("trailColor=${rgb(trail?.colorHex)}")
                appendLine("trailParticle=${trail?.particle ?: ""}")
                appendLine("trailSize=${trail?.size ?: 0f}")
                appendLine("emote=${emote?.id ?: AerixClientStore.CAPE_NONE}")
                appendLine("emoteScript=${emote?.script ?: ""}")
                appendLine("fist=${fist?.id ?: AerixClientStore.CAPE_NONE}")
                appendLine("fistCadence=${fist?.cadenceMs ?: 0}")
                appendLine("fistLunge=${fist?.lunge ?: false}")
                appendLine("fistBurst=${rgb(fist?.burstHex)}")
                appendLine("updatedAtMs=${System.currentTimeMillis()}")
            }
        )
        val active = listOfNotNull(back?.id, head?.id, pet?.id, trail?.id, emote?.id, fist?.id)
        return "slots: ${active.joinToString(", ")}"
    }

    /**
     * One-shot trigger file for the play buttons: `kind` is `emote` (play the equipped emote) or
     * `fist` (demo the equipped fist style). The bridge mod watches the file, not this function.
     */
    fun triggerCosmeticAction(context: Context, instanceGameDir: File, kind: String) {
        runCatching {
            AerixClientStore.init(context)
            val item = when (kind) {
                "fist" -> effectiveFistSpec()?.id
                else -> effectiveEmoteSpec()?.id
            } ?: return@runCatching
            val configDir = File(instanceGameDir, "config").apply { mkdirs() }
            val now = System.currentTimeMillis()
            val trigger = File(configDir, "aerix_emote.trigger")
            trigger.writeText("kind=$kind\nitem=$item\nupdatedAtMs=$now\n")
            trigger.setLastModified(now)
        }
    }

    /**
     * Generates a single animated frame (`0 .. totalFrames-1`) of the `64×32` Cape + Elytra sheet
     * with unmistakable pixel-level motion across both the visible back face (`x=1..10, y=1..16`),
     * inner face (`x=12..21, y=1..16`), and Elytra wing (`x=22..45, y=0..21`).
     */
    fun buildAnimatedCapeFrameBitmap(
        spec: ClientCapeSpec,
        frameIndex: Int,
        totalFrames: Int = 12
    ): Bitmap {
        // Wings and tails are silhouettes on transparent cloth - they never get the gradient
        // fill, or the cape would render as an opaque rectangle instead of a shape.
        when (spec.backKind) {
            BackKind.WING -> return buildWingFrameBitmap(spec, frameIndex, totalFrames)
            BackKind.TAIL -> return buildTailFrameBitmap(spec, frameIndex, totalFrames)
            BackKind.CAPE -> Unit
        }
        val bmp = buildCapeAndElytraBitmap(spec)
        val phase = ((frameIndex % totalFrames.coerceAtLeast(1)).toFloat() / totalFrames.coerceAtLeast(1)) *
            (2f * Math.PI.toFloat())
        val emb = spec.emblemHex.toInt()

        fun glowBlend(base: Int, target: Int, amount: Float): Int {
            val a = amount.coerceIn(0f, 1f)
            val r = (AndroidColor.red(base) + (AndroidColor.red(target) - AndroidColor.red(base)) * a).toInt().coerceIn(0, 255)
            val g = (AndroidColor.green(base) + (AndroidColor.green(target) - AndroidColor.green(base)) * a).toInt().coerceIn(0, 255)
            val b = (AndroidColor.blue(base) + (AndroidColor.blue(target) - AndroidColor.blue(base)) * a).toInt().coerceIn(0, 255)
            return AndroidColor.argb(255, r, g, b)
        }

        // Apply live shader highlight across front/back cape UV (x: 1..10 and 12..21, y: 1..16)
        for (faceOffset in intArrayOf(1, 12)) {
            for (ly in 0..15) {
                val v = ly / 15f
                for (lx in 0..9) {
                    val u = lx / 9f
                    val px = faceOffset + lx
                    val py = 1 + ly
                    val h = sampleAnimatedHighlight(spec.animStyle, u, v, phase)
                    if (h > 0.04f) {
                        val base = bmp.getPixel(px, py)
                        val hiTarget = if (spec.animStyle == CapeAnimStyle.PRISM) {
                            // Full spectrum: hue follows position along the band axis and
                            // marches with the phase, so the sweep actually refracts.
                            val hue = ((((u + v) / 2f) + phase / (2f * Math.PI.toFloat())) % 1f + 1f) % 1f
                            AndroidColor.HSVToColor(floatArrayOf(hue * 360f, 0.85f, 1f))
                        } else if (h > 0.68f) AndroidColor.WHITE else emb
                        bmp.setPixel(px, py, glowBlend(base, hiTarget, (h * 0.92f).coerceAtMost(0.95f)))
                    }
                }
            }
        }

        // Distinct crisp moving pixel particles per frame on visible outer cape face (x=2..9, y=2..15)
        val f = frameIndex % totalFrames.coerceAtLeast(1)
        when (spec.animStyle) {
            CapeAnimStyle.EMBERS, CapeAnimStyle.FLAMES -> {
                for (k in 0..4) {
                    val ex = 2 + ((k * 3 + f) % 8)
                    val ey = 15 - ((f * 2 + k * 3) % 14)
                    bmp.setPixel(ex, ey, if (k % 2 == 0) AndroidColor.WHITE else emb)
                }
            }
            CapeAnimStyle.LASER_SCAN -> {
                val scanY = 2 + ((f * 14) / totalFrames.coerceAtLeast(1)).coerceIn(0, 13)
                for (x in 2..9) {
                    bmp.setPixel(x, scanY, AndroidColor.WHITE)
                    if (scanY > 2) bmp.setPixel(x, scanY - 1, emb)
                }
            }
            CapeAnimStyle.LIGHTNING -> {
                val shift = (f % 3) - 1
                for (ly in 2..15) {
                    val lx = (5 + shift + ((ly + f) % 2)).coerceIn(2, 9)
                    if ((ly + f) % 3 != 0) bmp.setPixel(lx, ly, AndroidColor.WHITE)
                }
            }
            CapeAnimStyle.MATRIX -> {
                for (col in intArrayOf(2, 4, 7, 9)) {
                    val headY = 2 + ((f * 2 + col * 3) % 14)
                    bmp.setPixel(col, headY, AndroidColor.WHITE)
                    if (headY > 2) bmp.setPixel(col, headY - 1, emb)
                }
            }
            CapeAnimStyle.STARFIELD, CapeAnimStyle.FROST, CapeAnimStyle.PETALS,
            CapeAnimStyle.PRISM -> {
                for (k in 0..4) {
                    val sx = 2 + ((k * 5 + f) % 8)
                    val sy = 2 + ((f + k * 4) % 14)
                    bmp.setPixel(sx, sy, if ((f + k) % 2 == 0) AndroidColor.WHITE else emb)
                }
            }
            CapeAnimStyle.WAVES -> {
                // Foam riding the crests, plus bubbles rising off the hem every frame.
                for (k in 0..3) {
                    val fx = 2 + ((k * 3 + f) % 8)
                    val fy = 3 + ((f * 2 + k * 3) % 12)
                    bmp.setPixel(fx, fy, if ((f + k) % 2 == 0) AndroidColor.WHITE else emb)
                }
                for (k in 0..2) {
                    val bx = 3 + ((k * 5 + f) % 6)
                    val by = 15 - ((f * 2 + k * 5) % 14)
                    bmp.setPixel(bx, by, AndroidColor.WHITE)
                }
            }
            CapeAnimStyle.GLITCH -> {
                // Torn horizontal slices that teleport to a new row every frame.
                for (slice in 0..1) {
                    val sy = 3 + ((f * 5 + slice * 7) % 12)
                    val sx = 2 + ((f * 3 + slice * 5) % 6)
                    for (dxs in 0..2) {
                        bmp.setPixel((sx + dxs).coerceAtMost(9), sy,
                            if (slice == 0) AndroidColor.WHITE else emb)
                    }
                }
            }
            CapeAnimStyle.HEARTBEAT -> {
                // Core flash on the thump, with two sparks orbiting the heart.
                if (f % 3 == 0) {
                    bmp.setPixel(5, 7, AndroidColor.WHITE)
                    bmp.setPixel(6, 7, AndroidColor.WHITE)
                }
                val orbit = arrayOf(5 to 3, 8 to 5, 8 to 10, 5 to 13, 3 to 10, 3 to 5)
                val p1 = orbit[f % orbit.size]
                val p2 = orbit[(f + 3) % orbit.size]
                bmp.setPixel(p1.first, p1.second, AndroidColor.WHITE)
                bmp.setPixel(p2.first, p2.second, emb)
            }
            else -> {
                // Travelling border sparkle around the cape frame + pulsing emblem core
                val perim = (f * 3) % 28
                val (bx, by) = when {
                    perim < 8 -> (2 + perim) to 2
                    perim < 20 -> 9 to (2 + (perim - 8))
                    perim < 28 -> (9 - (perim - 20)).coerceAtLeast(2) to 15
                    else -> 2 to 8
                }
                bmp.setPixel(bx.coerceIn(1, 10), by.coerceIn(1, 16), AndroidColor.WHITE)
                if (f % 2 == 0) {
                    bmp.setPixel(5, 8, AndroidColor.WHITE)
                    bmp.setPixel(6, 8, AndroidColor.WHITE)
                }
            }
        }

        // Also animate Elytra wing surface (x: 23..44, y: 1..20)
        for (y in 1..20) {
            val v = y / 20f
            for (x in 23..44) {
                val u = (x - 23) / 21f
                val h = sampleAnimatedHighlight(spec.animStyle, u, v, phase)
                if (h > 0.08f) {
                    bmp.setPixel(x, y, glowBlend(bmp.getPixel(x, y), emb, h * 0.8f))
                }
            }
        }
        return bmp
    }

    fun buildCapeAndElytraBitmap(spec: ClientCapeSpec): Bitmap {
        val bmp = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
        val top = spec.topHex.toInt()
        val bot = spec.bottomHex.toInt()
        val emb = spec.emblemHex.toInt()

        fun blend(c1: Int, c2: Int, t: Float): Int {
            val f = t.coerceIn(0f, 1f)
            val r = (AndroidColor.red(c1) + (AndroidColor.red(c2) - AndroidColor.red(c1)) * f).toInt()
            val g = (AndroidColor.green(c1) + (AndroidColor.green(c2) - AndroidColor.green(c1)) * f).toInt()
            val b = (AndroidColor.blue(c1) + (AndroidColor.blue(c2) - AndroidColor.blue(c1)) * f).toInt()
            return AndroidColor.argb(255, r, g, b)
        }

        // Fill Cape UV box (0..21, 0..16)
        for (y in 0..16) {
            val t = y / 16f
            val rowCol = blend(top, bot, t)
            for (x in 0..21) {
                bmp.setPixel(x, y, rowCol)
            }
        }

        // Border & animated-style motif on primary visible cape face (x: 1..10, y: 1..16)
        for (x in 1..10) {
            bmp.setPixel(x, 1, emb)
            bmp.setPixel(x, 16, emb)
        }
        for (y in 1..16) {
            bmp.setPixel(1, y, emb)
            bmp.setPixel(10, y, emb)
        }

        when (spec.animStyle) {
            CapeAnimStyle.LIGHTNING -> {
                val bolt = listOf(6 to 2, 5 to 4, 4 to 6, 6 to 7, 5 to 9, 4 to 11, 6 to 13, 5 to 15)
                bolt.forEach { (bx, by) -> bmp.setPixel(bx, by, emb) }
            }
            CapeAnimStyle.ECLIPSE, CapeAnimStyle.SONIC_RINGS -> {
                for (y in 5..11) for (x in 3..8) {
                    val d = sqrt(((x - 5.5f) * (x - 5.5f) + (y - 8f) * (y - 8f)).toDouble())
                    if (d in 1.8..3.1) bmp.setPixel(x, y, emb)
                }
            }
            CapeAnimStyle.MATRIX -> {
                for (y in 2..15 step 2) {
                    bmp.setPixel(3, y, emb)
                    bmp.setPixel(6, (y + 1).coerceAtMost(15), emb)
                    bmp.setPixel(8, y, emb)
                }
            }
            CapeAnimStyle.WAVES -> {
                // Two sculpted swells wrapping the emblem like water over a hull.
                for (x in 2..9) {
                    val y1 = 5 + kotlin.math.round(kotlin.math.sin(x * 0.9f) * 1.6f).toInt()
                    val y2 = 9 + kotlin.math.round(kotlin.math.sin(x * 0.9f + 2.1f) * 1.6f).toInt()
                    bmp.setPixel(x, y1.coerceIn(2, 14), emb)
                    bmp.setPixel(x, y2.coerceIn(2, 14), emb)
                }
            }
            CapeAnimStyle.GLITCH -> {
                // Broken signal bars - each row starts and stops at its own offset.
                val bars = arrayOf(
                    intArrayOf(4, 2, 7),
                    intArrayOf(7, 4, 9),
                    intArrayOf(10, 2, 6),
                    intArrayOf(13, 5, 9)
                )
                for (bar in bars) {
                    for (x in bar[1]..bar[2]) bmp.setPixel(x, bar[0], emb)
                }
            }
            CapeAnimStyle.HEARTBEAT -> {
                // A blocky heart with a lit notch, the core the shockwaves explode from.
                val heart = arrayOf(
                    4 to 5, 5 to 5, 7 to 5, 8 to 5,
                    3 to 6, 4 to 6, 5 to 6, 6 to 6, 7 to 6, 8 to 6,
                    3 to 7, 4 to 7, 5 to 7, 6 to 7, 7 to 7, 8 to 7,
                    4 to 8, 5 to 8, 6 to 8, 7 to 8,
                    5 to 9, 6 to 9
                )
                heart.forEach { (hx, hy) -> bmp.setPixel(hx, hy, emb) }
                bmp.setPixel(4, 6, AndroidColor.WHITE)
                bmp.setPixel(5, 6, AndroidColor.WHITE)
            }
            CapeAnimStyle.PRISM -> {
                // Outlined prism with a beam leaving the far face; the animated bands
                // refract across it frame by frame.
                for (y in 4..11) {
                    val half = (((y - 4) / 7f) * 3.5f).toInt()
                    bmp.setPixel((5 - half).coerceIn(2, 9), y, emb)
                    bmp.setPixel((5 + half).coerceIn(2, 9), y, emb)
                }
                for (x in 2..8) bmp.setPixel(x, 11, emb)
                bmp.setPixel(7, 7, AndroidColor.WHITE)
                bmp.setPixel(8, 7, AndroidColor.WHITE)
                bmp.setPixel(9, 7, emb)
            }
            else -> {
                // Iconic Aerix diamond-star emblem in center (x: 4..7, y: 6..11)
                bmp.setPixel(5, 6, emb); bmp.setPixel(6, 6, emb)
                bmp.setPixel(4, 7, emb); bmp.setPixel(5, 7, AndroidColor.WHITE); bmp.setPixel(6, 7, AndroidColor.WHITE); bmp.setPixel(7, 7, emb)
                bmp.setPixel(3, 8, emb); bmp.setPixel(4, 8, AndroidColor.WHITE); bmp.setPixel(5, 8, emb); bmp.setPixel(6, 8, emb); bmp.setPixel(7, 8, AndroidColor.WHITE); bmp.setPixel(8, 8, emb)
                bmp.setPixel(4, 9, emb); bmp.setPixel(5, 9, AndroidColor.WHITE); bmp.setPixel(6, 9, AndroidColor.WHITE); bmp.setPixel(7, 9, emb)
                bmp.setPixel(5, 10, emb); bmp.setPixel(6, 10, emb)
                if (spec.animStyle == CapeAnimStyle.FLAMES || spec.animStyle == CapeAnimStyle.EMBERS) {
                    bmp.setPixel(3, 14, emb); bmp.setPixel(5, 13, emb); bmp.setPixel(8, 14, emb); bmp.setPixel(6, 15, emb)
                }
            }
        }

        // Fill Elytra Wing UV (x: 22..45, y: 0..21) so Elytras match the equipped cape
        for (y in 0..21) {
            val t = y / 21f
            val baseCol = blend(top, bot, t)
            for (x in 22..45) {
                val rim = (x == 22 || x == 45 || y == 0 || y == 21 || abs((x - 22) - y) <= 1)
                bmp.setPixel(x, y, if (rim) emb else baseCol)
            }
        }
        return bmp
    }

    /** Helper computing a live animated color shift / glow intensity at normalized UV `(u, v)` and `phase`. */
    fun sampleAnimatedHighlight(style: CapeAnimStyle, u: Float, v: Float, phase: Float): Float {
        return when (style) {
            CapeAnimStyle.EMBERS -> {
                val spark = sin(u * 9f + phase * 2.2f) * cos((v + phase * 0.45f) * 10f)
                if (spark > 0.62f) (spark - 0.62f) * 2.2f else 0f
            }
            CapeAnimStyle.LASER_SCAN -> {
                val scanY = ((phase / (2f * Math.PI.toFloat())) * 1.4f) % 1.0f
                (1f - (abs(v - scanY) * 7f)).coerceIn(0f, 1f) * 0.85f
            }
            CapeAnimStyle.ECLIPSE -> {
                val dx = u - 0.5f
                val dy = v - 0.45f
                val dist = sqrt(dx * dx + dy * dy)
                val pulse = 0.22f + 0.04f * sin(phase * 1.5f)
                (1f - abs(dist - pulse) * 14f).coerceIn(0f, 1f)
            }
            CapeAnimStyle.FLAMES -> {
                val flameH = 0.55f + 0.22f * sin(u * 8f + phase * 3f)
                if (v > flameH) ((v - flameH) / (1f - flameH)).coerceIn(0f, 1f) * 0.9f else 0f
            }
            CapeAnimStyle.LIGHTNING -> {
                val boltX = 0.5f + 0.16f * sin(v * 12f + phase * 4f)
                val flash = (sin(phase * 3f) + 0.4f).coerceIn(0f, 1f)
                (1f - abs(u - boltX) * 13f).coerceIn(0f, 1f) * flash
            }
            CapeAnimStyle.VORTEX -> {
                val dx = u - 0.5f
                val dy = v - 0.5f
                val r = sqrt(dx * dx + dy * dy)
                val ang = kotlin.math.atan2(dy, dx)
                ((sin(ang * 3f + r * 16f - phase * 2.5f) - 0.45f) * 1.6f).coerceIn(0f, 1f)
            }
            CapeAnimStyle.AURORA -> {
                val band = sin(u * 5f + v * 4f - phase * 1.8f)
                ((band - 0.25f) * 1.1f).coerceIn(0f, 0.85f)
            }
            CapeAnimStyle.MATRIX -> {
                val colDrop = ((v * 3f - phase * 0.8f + (u * 7f).toInt() * 0.37f) % 1f + 1f) % 1f
                if (colDrop < 0.28f) (1f - colDrop / 0.28f) * 0.85f else 0f
            }
            CapeAnimStyle.STARFIELD -> {
                val twinkle = sin(u * 17f + phase * 2f) * cos(v * 19f - phase * 1.5f)
                if (twinkle > 0.68f) (twinkle - 0.68f) * 2.6f else 0f
            }
            CapeAnimStyle.FROST -> {
                val shard = cos((u + v) * 9f - phase * 1.7f)
                ((shard - 0.45f) * 1.5f).coerceIn(0f, 0.9f)
            }
            CapeAnimStyle.PETALS -> {
                val p = sin((u * 8f + phase * 1.3f)) * cos((v * 8f - phase * 1.6f))
                if (p > 0.58f) (p - 0.58f) * 2.0f else 0f
            }
            CapeAnimStyle.GOLD_SHEEN -> {
                val diag = ((u + v) * 0.5f - (phase / (2f * Math.PI.toFloat()))) % 1f
                val norm = (diag + 1f) % 1f
                (1f - abs(norm - 0.5f) * 8f).coerceIn(0f, 0.95f)
            }
            CapeAnimStyle.SONIC_RINGS -> {
                val dx = u - 0.5f
                val dy = v - 0.5f
                val dist = sqrt(dx * dx + dy * dy)
                val ring = ((dist * 3.5f - phase * 0.6f) % 1f + 1f) % 1f
                (1f - abs(ring - 0.5f) * 7f).coerceIn(0f, 0.95f)
            }
            CapeAnimStyle.ROYAL_CREST, CapeAnimStyle.CELESTIAL_WINGS -> {
                val crest = 1f - (abs(u - 0.5f) * 5f + abs(v - 0.45f) * 4f)
                val shimmer = 0.5f + 0.5f * sin(phase * 2.2f - v * 5f)
                (crest.coerceIn(0f, 1f) * 0.75f + shimmer * 0.25f).coerceIn(0f, 1f)
            }
            CapeAnimStyle.PRISM -> {
                // Diagonal bands marching across the cloth; the frame builder colours each
                // band by position so the sweep reads as a moving spectrum, not one hue.
                val band = (u + v) * 1.6f - phase / Math.PI.toFloat()
                val fract = band - Math.floor(band.toDouble()).toFloat()
                (1f - abs(fract - 0.5f) * 3.2f).coerceIn(0f, 1f)
            }
            CapeAnimStyle.WAVES -> {
                // Swells rolling top-to-bottom, bent around the emblem like water on a hull.
                val crest = sin(v * 9f + phase * 2.4f + sin(u * 5f + phase) * 0.9f)
                ((crest - 0.45f) * 1.9f).coerceIn(0f, 1f)
            }
            CapeAnimStyle.GLITCH -> {
                // Two torn scan bands sweeping the cloth, gated per row by static so the
                // slices look like dropped signal rather than a soft gradient.
                val rows = 14f
                val row = v * rows
                val bandPos = ((phase / (2f * Math.PI.toFloat())) * rows * 2f) % rows
                val rowNoise = sin(row * 78.233f + Math.floor(phase * 3.0))
                val inBand = (1f - abs(row - bandPos) * 1.6f).coerceIn(0f, 1f)
                val inBand2 = (1f - abs(row - ((bandPos + rows * 0.5f) % rows)) * 1.6f).coerceIn(0f, 1f)
                val tear = if (rowNoise > 0.15f) 1f else 0.25f
                (maxOf(inBand, inBand2) * tear * (0.45f + 0.55f * ((sin(u * 20f + row) + 1f) / 2f)))
                    .coerceIn(0f, 1f)
            }
            CapeAnimStyle.HEARTBEAT -> {
                // Double thump: two shockwave rings expand from the heart while the core
                // flashes on the beat - a lub-dub you can read from across a lobby.
                val dx = u - 0.5f
                val dy = v - 0.45f
                val dist = sqrt(dx * dx + dy * dy)
                val thump = ((phase / Math.PI.toFloat()) % 1f + 1f) % 1f
                val ring1 = (1f - abs(dist - thump * 0.55f) * 9f).coerceIn(0f, 1f)
                val thump2 = (thump + 0.5f) % 1f
                val ring2 = (1f - abs(dist - thump2 * 0.55f) * 9f).coerceIn(0f, 1f)
                val beat = if (sin(phase * 2f) > 0.55f) 0.55f else 0.15f
                (maxOf(ring1, ring2) * 0.8f +
                    beat * (1f - dist * 1.6f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
            }
        }
    }

    /* ═════════════════════════════════════════════════════════════════════════
     * BACK-ITEM SILHOUETTES: wings and tails painted on transparent cloth so the
     * cape texture the game draws reads as a shape, not a rectangle.
     * ═════════════════════════════════════════════════════════════════════════ */

    /** Linear blend of two ARGB colors; [t]=0 keeps [a], [t]=1 keeps [b]. */
    private fun mixRgb(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val inv = 1f - k
        val ra = ((a ushr 16) and 0xFF); val rb = ((b ushr 16) and 0xFF)
        val ga = ((a ushr 8) and 0xFF); val gb = ((b ushr 8) and 0xFF)
        val ba = (a and 0xFF); val bb = (b and 0xFF)
        val aa = ((a ushr 24) and 0xFF); val ab = ((b ushr 24) and 0xFF)
        val r = (ra * inv + rb * k).toInt().coerceIn(0, 255)
        val g = (ga * inv + gb * k).toInt().coerceIn(0, 255)
        val bl = (ba * inv + bb * k).toInt().coerceIn(0, 255)
        val al = (aa * inv + ab * k).toInt().coerceIn(0, 255)
        return (al shl 24) or (r shl 16) or (g shl 8) or bl
    }

    /** Scales an ARGB color's RGB channels (used for knit ribs and dim glow rows). */
    private fun scaleRgb(c: Int, factor: Float): Int {
        val f = factor.coerceIn(0f, 1f)
        val r = (((c ushr 16) and 0xFF) * f).toInt().coerceIn(0, 255)
        val g = (((c ushr 8) and 0xFF) * f).toInt().coerceIn(0, 255)
        val b = ((c and 0xFF) * f).toInt().coerceIn(0, 255)
        val a = ((c ushr 24) and 0xFF)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * One 12-frame wing sheet: two mirrored feathered wings on the visible panel (`x=1..10`),
     * repeated on the inner column (`x=12..21`, seen when the cloth lifts), and drawn large into
     * the elytra UV (`x=22..45`) so flying with an equipped elytra shows matching wings.
     */
    private fun buildWingFrameBitmap(spec: ClientCapeSpec, frameIndex: Int, totalFrames: Int): Bitmap {
        val total = totalFrames.coerceAtLeast(1)
        val phase = ((frameIndex % total).toFloat() / total) * (2f * Math.PI.toFloat())
        val flap = sin(phase * 2f) // -1..1: feathers splay open and closed
        val bmp = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(AndroidColor.TRANSPARENT)
        val base = spec.topHex.toInt()
        val shade = spec.bottomHex.toInt()
        val accent = spec.emblemHex.toInt()

        // Visible panel: attachment edges at the panel centre, feathers fanning outward.
        val args = intArrayOf(base, shade, accent)
        drawWingHalf(bmp, 5, -1, 1, 16, 4, args, flap, phase, spec.animStyle)
        drawWingHalf(bmp, 6, +1, 1, 16, 4, args, flap, phase, spec.animStyle)
        // Inner column (visible when WaveyCapes lifts the cloth)
        drawWingHalf(bmp, 16, -1, 1, 16, 4, args, flap, phase, spec.animStyle)
        drawWingHalf(bmp, 17, +1, 1, 16, 4, args, flap, phase, spec.animStyle)
        // Elytra UV: one grand wing per side
        drawWingHalf(bmp, 33, -1, 0, 21, 11, args, flap, phase, spec.animStyle)
        drawWingHalf(bmp, 34, +1, 0, 21, 11, args, flap, phase, spec.animStyle)
        return bmp
    }

    private fun drawWingHalf(
        bmp: Bitmap,
        anchorX: Int,
        dir: Int,
        yTop: Int,
        yBottom: Int,
        maxWidth: Int,
        colors: IntArray,
        flap: Float,
        phase: Float,
        style: CapeAnimStyle
    ) {
        val base = colors[0]
        val shade = colors[1]
        val accent = colors[2]
        val rows = (yBottom - yTop).coerceAtLeast(1)
        for (y in yTop..yBottom) {
            val t = (y - yTop).toFloat() / rows
            // Lens profile: 1px at the shoulder, widest at mid-span, tapering to a tip,
            // plus the flap splay which only pushes the lower feathers outward.
            val reach = (1f + (maxWidth - 1) * (4f * t * (1f - t)) + flap * t * 1.8f)
                .let { kotlin.math.round(it).toInt() }
                .coerceIn(1, maxWidth)
            val barbGap = if ((y - yTop) % 2 == 1) 1 else 0
            val span = (reach - barbGap).coerceAtLeast(1)
            for (k in 0 until span) {
                val x = anchorX + dir * k
                if (x !in 0..63 || y !in 0..31) continue
                val u = (x + 0.5f) / 64f
                val v = (y + 0.5f) / 32f
                val h = sampleAnimatedHighlight(style, u, v, phase)
                var color = when {
                    k == 0 -> mixRgb(base, accent, 0.35f)      // shaft at the attachment
                    k == span - 1 -> accent                    // feather tip
                    else -> mixRgb(base, shade, t)
                }
                color = mixRgb(color, 0xFFFFFFFF.toInt(), (h * 0.7f).coerceAtMost(0.85f))
                bmp.setPixel(x, y, color)
            }
        }
    }

    /** One 12-frame tail sheet: a narrow strip that sways down the panel with a tufted tip. */
    private fun buildTailFrameBitmap(spec: ClientCapeSpec, frameIndex: Int, totalFrames: Int): Bitmap {
        val total = totalFrames.coerceAtLeast(1)
        val phase = ((frameIndex % total).toFloat() / total) * (2f * Math.PI.toFloat())
        val bmp = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(AndroidColor.TRANSPARENT)
        val base = spec.topHex.toInt()
        val shade = spec.bottomHex.toInt()
        val accent = spec.emblemHex.toInt()
        val style = spec.animStyle

        // Two columns of the cloth: the visible face (centre x=5) and the inner face (x=16).
        for (centre in intArrayOf(5, 16)) {
            val faceMin = if (centre == 5) 1 else 12
            val faceMax = if (centre == 5) 10 else 21
            for (y in 1..16) {
                val t = (y - 1) / 15f
                // The sway grows toward the tip: a tail dragged through the air.
                val sway = kotlin.math.round(sin(phase * 2f + t * 2.6f) * (0.6f + t * 2.4f)).toInt()
                val half = when {
                    t < 0.2f -> 0                                   // attached at the neck
                    t >= 0.78f -> 2                                 // tuft
                    else -> 1
                }
                for (dx in -half..half) {
                    val x = (centre + sway + dx).coerceIn(faceMin, faceMax)
                    val edge = dx == -half || dx == half
                    var color = when {
                        t >= 0.78f && edge -> accent                 // glowing tuft
                        edge -> shade
                        else -> base
                    }
                    val u = (x + 0.5f) / 64f
                    val v = (y + 0.5f) / 32f
                    val h = sampleAnimatedHighlight(style, u, v, phase)
                    color = mixRgb(color, 0xFFFFFFFF.toInt(), (h * 0.6f).coerceAtMost(0.8f))
                    bmp.setPixel(x, y, color)
                }
            }
        }
        return bmp
    }

    /* ═════════════════════════════════════════════════════════════════════════
     * HEAD OVERLAYS: 64×64 frames that touch only the skin's hat layer
     * (top 40..47/0..7, front 40..47/8..15, right 32..39/8..15,
     *  left 48..55/8..15, back 56..63/8..15). The bridge mod composites these
     * over the live skin wherever the overlay has pixels, so the game itself
     * renders the hat or halo on the player's head.
     * ═════════════════════════════════════════════════════════════════════════ */

    /**
     * Builds one animated head-overlay frame. [spec.style] picks the design; every design paints
     * exclusively inside the hat-layer faces, leaving the rest transparent for compositing.
     */
    fun buildHeadFrameBitmap(spec: ClientHeadSpec, frameIndex: Int, totalFrames: Int = 12): Bitmap {
        val total = totalFrames.coerceAtLeast(1)
        val f = frameIndex % total
        val phase = (f.toFloat() / total) * (2f * Math.PI.toFloat())
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(AndroidColor.TRANSPARENT)
        val main = spec.topHex.toInt()
        val alt = spec.bottomHex.toInt()
        val gem = spec.emblemHex.toInt()

        // Face-local drawing: (0,0) is each face's top-left corner in the skin layout.
        fun put(face: String, lx: Int, ly: Int, c: Int) {
            if (lx !in 0..7 || ly !in 0..7) return
            val origin = when (face) {
                "top" -> 40 to 0
                "front" -> 40 to 8
                "back" -> 56 to 8
                "right" -> 32 to 8
                "left" -> 48 to 8
                else -> return
            }
            bmp.setPixel(origin.first + lx, origin.second + ly, c)
        }
        fun ringFace(face: String, ly: Int, c: Int) {
            for (lx in 0..7) put(face, lx, ly, c)
        }

        // Shared halo painter: a ring on the top face (visible from any raised camera) plus a
        // front arc across the forehead so the ring also reads from head-on.
        fun drawHalo(ring: Int, spark: Int, glow: Float) {
            for (lx in 0..7) for (ly in 0..7) {
                val dx = lx - 3.5f
                val dy = ly - 3.5f
                val d = sqrt(dx * dx + dy * dy)
                if (abs(d - 2.6f) < 0.9f) {
                    val shine = 0.35f + 0.65f * glow * (if ((lx + ly) % 2 == 0) 1f else 0.65f)
                    put("top", lx, ly, mixRgb(ring, spark, shine.coerceIn(0f, 1f)))
                }
            }
            for (lx in 1..6) {
                val onArc = abs(lx - 3.5f) <= 2.7f
                if (onArc) {
                    put("front", lx, 0, mixRgb(ring, spark, glow.coerceIn(0f, 1f)))
                    if (abs(lx - 3.5f) <= 1.7f) put("front", lx, 1, scaleRgb(ring, 0.75f))
                }
            }
        }

        when (spec.style) {
            "GOLD_CROWN" -> {
                for (lx in 0..7) {
                    ringFace("front", 6, main); ringFace("front", 7, alt)
                    ringFace("back", 6, main); ringFace("back", 7, alt)
                    ringFace("right", 6, main); ringFace("right", 7, alt)
                    ringFace("left", 6, main); ringFace("left", 7, alt)
                }
                // Three points rising from the band
                for (lx in intArrayOf(1, 3, 5)) {
                    put("front", lx, 5, main)
                    put("front", lx, 4, main)
                    put("back", lx, 5, main)
                }
                // Crown top + a gem that twinkles on a 4-frame beat
                for (lx in 0..7) for (ly in 0..7) {
                    put("top", lx, ly, if ((lx * 3 + ly * 5 + f) % 11 == 0) gem else main)
                }
                val twinkle = if (f % 4 < 2) gem else scaleRgb(gem, 0.6f)
                put("front", 3, 6, twinkle)
                put("front", 4, 6, twinkle)
            }
            "KNIT_BEANIE" -> {
                for (lx in 0..7) {
                    for (ly in 0..7) {
                        val rib = if (lx % 2 == 0) main else scaleRgb(main, 0.82f)
                        put("top", lx, ly, rib)
                        val crown = if (lx % 2 == 0) main else scaleRgb(main, 0.82f)
                        put("front", lx, ly, if (ly <= 3) crown else alt)
                        put("back", lx, ly, if (ly <= 3) crown else alt)
                        put("right", lx, ly, if (ly <= 3) crown else alt)
                        put("left", lx, ly, if (ly <= 3) crown else alt)
                    }
                    // Brim ribs run horizontally and shift one pixel every other frame (knit crawl)
                    val crawl = (f / 2) % 2
                    put("front", lx, 5 + crawl, scaleRgb(alt, 0.85f))
                    put("back", lx, 5 + crawl, scaleRgb(alt, 0.85f))
                }
            }
            "PULSE_HEADPHONES" -> {
                // Band across the crown
                for (lx in 0..7) for (ly in 2..5) {
                    put("top", lx, ly, if (ly == 2 || ly == 5) scaleRgb(main, 0.8f) else main)
                }
                // Ear cups on both side faces
                for (dx in -1..1) for (dy in -1..1) {
                    if (abs(dx) + abs(dy) < 2) {
                        put("right", 3 + dx, 4 + dy, main)
                        put("left", 4 + dx, 4 + dy, main)
                    }
                }
                // Equaliser bars inside the cups, new height every frame
                val bar = 1 + (f % 3)
                for (k in 0 until bar) {
                    put("right", 3, 5 - k, gem)
                    put("left", 4, 5 - k, gem)
                }
                put("right", 3, 4, gem); put("left", 4, 4, gem)
            }
            "CAT_EARS" -> {
                // Two triangles standing on the front edge of the top face
                for (lx in 1..3) {
                    val h = if (lx == 2) 3 else 1
                    for (ly in (8 - h)..7) put("top", lx, ly, main)
                }
                for (lx in 4..6) {
                    val h = if (lx == 5) 3 else 1
                    for (ly in (8 - h)..7) put("top", lx, ly, main)
                }
                // Inner ears flash while the ears "twitch" on a 6-frame cycle
                val twitch = f % 6 < 2
                put("top", 2, 6, if (twitch) gem else scaleRgb(gem, 0.75f))
                put("top", 5, 6, if (twitch) gem else scaleRgb(gem, 0.75f))
                if (twitch) {
                    put("top", 2, 4, main)
                    put("top", 5, 4, main)
                }
            }
            "BANDANA" -> {
                for (lx in 0..7) {
                    put("front", lx, 0, main); put("front", lx, 1, main)
                    put("front", lx, 2, main); put("front", lx, 3, alt)
                    put("back", lx, 0, main); put("back", lx, 1, main)
                    put("back", lx, 2, main); put("back", lx, 3, alt)
                    put("right", lx, 0, main); put("right", lx, 1, main)
                    put("right", lx, 2, main); put("right", lx, 3, alt)
                    put("left", lx, 0, main); put("left", lx, 1, main)
                    put("left", lx, 2, main); put("left", lx, 3, alt)
                    // Stitch dots marching along the band
                    if ((lx + f) % 4 == 0) put("front", lx, 1, gem)
                }
                // Knot on the back with a tie that flutters every frame
                put("back", 3, 4, gem); put("back", 4, 4, gem)
                put("back", 3, 5, gem); put("back", 4, 5, gem)
                put("back", 3 + (f % 2), 6, main)
                put("back", 4 - (f % 2), 7, main)
            }
            "GHOST_VISOR" -> {
                // A floating visor band: no shell, just the glass
                for (lx in 0..7) {
                    put("front", lx, 2, scaleRgb(alt, 0.9f))
                    put("front", lx, 3, main)
                    put("front", lx, 4, scaleRgb(alt, 0.9f))
                    put("right", lx, 3, scaleRgb(main, 0.8f))
                    put("left", lx, 3, scaleRgb(main, 0.8f))
                    put("back", lx, 3, scaleRgb(main, 0.6f))
                }
                // Scan line sweeping the glass
                val scan = 2 + (f % 3)
                for (lx in 0..7) put("front", lx, scan, gem)
                if (f % 4 == 0) for (lx in 0..7) put("front", lx, 3, scaleRgb(gem, 0.9f))
            }
            "SOLAR" -> drawHalo(main, gem, 0.55f + 0.45f * sin(phase * 2f))
            "NEON" -> {
                val buzz = if (f % 5 == 0) 0.35f else 1f
                drawHalo(scaleRgb(main, buzz), gem, if (f % 5 == 0) 1f else 0.6f)
            }
            "VOID" -> {
                drawHalo(main, gem, 0.6f + 0.3f * sin(phase * 1.7f))
                // Two motes orbiting outside the ring
                for (k in 0..1) {
                    val ang = phase * 1.5f + k * Math.PI.toFloat()
                    val mx = (3.5f + 3.1f * cos(ang)).toInt()
                    val my = (3.5f + 3.1f * sin(ang)).toInt()
                    put("top", mx, my, gem)
                }
            }
            "EMBER" -> {
                drawHalo(main, gem, 0.5f + 0.5f * sin(phase * 3f))
                // Sparks lifting off the ring along the forehead
                for (k in 0..2) {
                    val sx = 1 + ((f * 2 + k * 5) % 6)
                    val sy = (f + k * 2) % 3
                    put("front", sx, sy, mixRgb(gem, main, k / 3f))
                }
            }
        }
        return bmp
    }
}
