package net.kdt.pojavlaunch.aerix.client

/**
 * Pure (android-free) catalog behind the Haptics custom action-sound system.
 *
 * 21 synthesized mini sounds are shipped as APK assets (`aerix/haptics/sNN.ogg`); the
 * launcher lets the user map each game action to one of them (or None). At launch,
 * [AerixClientPackGenerator] writes the mapping into the generated resource pack as
 * `assets/minecraft/sounds.json`, replacing the vanilla sound events — so it works on
 * every supported MC version with no mod.
 *
 * Kept free of android.* so `tests/HapticsCatalogOfflineTest.kt` can compile and run
 * it standalone in CI.
 */
object HapticsSoundCatalog {

    data class HapticSound(val id: String, val label: String)

    /** The 21 shipped mini sounds, in asset order. */
    val SOUNDS: List<HapticSound> = listOf(
        HapticSound("s01", "Soft click"),
        HapticSound("s02", "Hard click"),
        HapticSound("s03", "Metal tick"),
        HapticSound("s04", "Wood knock"),
        HapticSound("s05", "Glass tink"),
        HapticSound("s06", "Pop"),
        HapticSound("s07", "Bubble"),
        HapticSound("s08", "Blip up"),
        HapticSound("s09", "Blip down"),
        HapticSound("s10", "8-bit coin"),
        HapticSound("s11", "8-bit power"),
        HapticSound("s12", "Bell chime"),
        HapticSound("s13", "Ong"),
        HapticSound("s14", "Whoosh"),
        HapticSound("s15", "Swish"),
        HapticSound("s16", "Sword shing"),
        HapticSound("s17", "Thunder zap"),
        HapticSound("s18", "Heart thud"),
        HapticSound("s19", "Arrow tick"),
        HapticSound("s20", "Sparkle"),
        HapticSound("s21", "Deep impact"),
    )

    /** One action's mapping. [primary]/[variant] are sound ids ("s01".."s21" or "custom:file"). */
    data class HapticAssignment(
        val primary: String? = null,
        val variant: String? = null,
        val pitch: Float = 1f,
        val volume: Float = 1f,
    )

    data class HapticAction(val id: String, val label: String, val events: List<String>)

    /**
     * Vanilla sound types emit `block.<type>.<break|place|step>` events. The list is a
     * superset on purpose: sound.json entries for events a version does not use are
     * silently ignored, so one table covers 1.16.5 through 26.x.
     */
    private val BLOCK_SOUND_TYPES = listOf(
        "stone", "wood", "gravel", "grass", "sand", "snow", "powder_snow", "ice", "glass",
        "wool", "cloth", "metal", "copper", "amethyst", "crop", "slime", "honey", "bamboo",
        "bamboo_wood", "nether_wood", "cherry_wood", "stem", "netherrack", "bone_block",
        "sponge", "ladder", "lantern", "chain", "scaffolding", "vine", "lily_pad", "moss",
        "wet_grass", "nylium", "tuff", "calcite", "dripstone", "pointed_dripstone",
        "decorated_pot", "sculk", "sculk_vein", "sculk_shrieker", "deepslate", "anvil",
        "fungus", "roots", "weeping_vines", "twisting_vines", "big_dripleaf", "hanging_roots",
        "frosted_ice", "coral", "mushroom", "sweet_berry_bush", "glow_lichen",
        "reinforced_deepslate", "azalea", "cave_vines", "pale_moss", "resin", "mud",
        "packed_mud", "bamboo_sapling", "frogspawn",
    )

    private fun blockEvents(suffix: String): List<String> =
        BLOCK_SOUND_TYPES.map { "block.$it.$suffix" }

    /** The 14 assignable actions. Event tables are pairwise disjoint. */
    val ACTIONS: List<HapticAction> = listOf(
        HapticAction(
            "attack", "Attack", listOf(
                "entity.player.attack.crit", "entity.player.attack.strong",
                "entity.player.attack.weak", "entity.player.attack.knockback",
                "entity.player.attack.sweep", "entity.player.attack.nodamage",
            )
        ),
        HapticAction(
            "hurt", "Take damage", listOf(
                "entity.player.hurt", "entity.player.hurt_on_fire", "entity.player.hurt_drown",
                "entity.player.hurt_freeze", "entity.player.death",
            )
        ),
        HapticAction("break", "Break anything", blockEvents("break")),
        HapticAction("place", "Place anything", blockEvents("place")),
        HapticAction(
            "shoot", "Shoot (bow / crossbow)", listOf(
                "entity.arrow.shoot", "entity.crossbow.shoot", "item.trident.throw",
                "entity.snowball.throw", "entity.egg.throw", "entity.ender_pearl.throw",
                "entity.firework_rocket.launch",
            )
        ),
        HapticAction(
            "projectile_hit", "Projectile hit", listOf(
                "entity.arrow.hit", "entity.arrow.hit_player",
                "entity.trident.hit", "entity.trident.hit_ground",
            )
        ),
        HapticAction(
            "pickup", "Item pickup", listOf(
                "entity.item.pickup", "entity.experience_orb.pickup",
            )
        ),
        HapticAction("levelup", "Level up", listOf("random.levelup")),
        HapticAction(
            "eat", "Eat / drink", listOf(
                "entity.player.burp", "entity.generic.eat", "entity.generic.drink",
            )
        ),
        HapticAction(
            "chest", "Open / close chest", listOf(
                "block.chest.open", "block.chest.close",
                "block.ender_chest.open", "block.ender_chest.close",
                "block.barrel.open", "block.barrel.close",
                "block.shulker_box.open", "block.shulker_box.close",
                "block.wooden_door.open", "block.wooden_door.close",
                "block.wooden_trapdoor.open", "block.wooden_trapdoor.close",
                "block.fence_gate.open", "block.fence_gate.close",
            )
        ),
        HapticAction("ui_click", "UI button click", listOf("ui.button.click")),
        HapticAction(
            "teleport", "Teleport (pearl / chorus)", listOf(
                "entity.enderman.teleport", "item.chorus_fruit.teleport", "entity.player.teleport",
            )
        ),
        HapticAction("shield", "Shield block", listOf("item.shield.block")),
        HapticAction("footsteps", "Footsteps", blockEvents("step")),
    )

    /** Full mapping default: every action → None (no replacement). */
    fun defaultAssignments(): Map<String, HapticAssignment> =
        ACTIONS.associate { it.id to HapticAssignment() }

    /* ═══════════════════════════ presets ═══════════════════════════ */

    data class HapticPreset(val id: String, val label: String, val assignments: Map<String, HapticAssignment>)

    private fun a(primary: String?, variant: String? = null, pitch: Float = 1f, volume: Float = 1f) =
        HapticAssignment(primary, variant, pitch, volume)

    val PRESETS: List<HapticPreset> = listOf(
        HapticPreset(
            "default", "Aerix Default", mapOf(
                "attack" to a("s13"), "hurt" to a("s18"), "break" to a("s05"),
                "place" to a("s04"), "shoot" to a("s19"), "projectile_hit" to a("s03"),
                "pickup" to a("s06"), "levelup" to a("s10"), "eat" to a("s07"),
                "chest" to a("s01"), "ui_click" to a("s02"), "teleport" to a("s14"),
                "shield" to a("s21"),
            )
        ),
        HapticPreset(
            "arcade", "8-bit Arcade", mapOf(
                "attack" to a("s10"), "hurt" to a("s09"), "break" to a("s11"),
                "place" to a("s08"), "shoot" to a("s08", variant = "s19"),
                "projectile_hit" to a("s10"), "pickup" to a("s10", variant = "s06"),
                "levelup" to a("s11"), "eat" to a("s06"), "chest" to a("s08"),
                "ui_click" to a("s02"), "teleport" to a("s11"), "shield" to a("s02"),
            )
        ),
        HapticPreset(
            "asmr", "ASMR Soft", mapOf(
                "attack" to a("s01", volume = 0.7f), "hurt" to a("s18", volume = 0.8f),
                "break" to a("s05", volume = 0.7f), "place" to a("s04", volume = 0.7f),
                "shoot" to a("s15", volume = 0.8f), "projectile_hit" to a("s03", volume = 0.6f),
                "pickup" to a("s06", volume = 0.7f), "levelup" to a("s12", volume = 0.8f),
                "eat" to a("s07", volume = 0.7f), "chest" to a("s01", volume = 0.7f),
                "ui_click" to a("s01", volume = 0.6f), "teleport" to a("s14", volume = 0.8f),
                "shield" to a("s03", volume = 0.6f), "footsteps" to a("s01", volume = 0.35f),
            )
        ),
        HapticPreset(
            "glass", "Glass & Chrome", mapOf(
                "attack" to a("s16"), "hurt" to a("s03"), "break" to a("s05", variant = "s20"),
                "place" to a("s03"), "shoot" to a("s16"), "projectile_hit" to a("s05"),
                "pickup" to a("s20"), "levelup" to a("s12"), "eat" to a("s07"),
                "chest" to a("s03"), "ui_click" to a("s03"), "teleport" to a("s15"),
                "shield" to a("s03"),
            )
        ),
        HapticPreset("silent", "Silent PvP", emptyMap()),
    )

    /* ═══════════════════════ sounds.json generation ═══════════════════════ */

    const val CUSTOM_PREFIX = "custom:"

    /** Sanitizes a user file name into a Minecraft-safe sound path segment. */
    fun sanitizeSoundName(fileName: String): String {
        val base = fileName.substringAfterLast('/').substringBeforeLast('.').lowercase()
        val cleaned = base.map { c -> if (c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '-') c else '_' }.joinToString("")
        return cleaned.trim('_').ifEmpty { "imported" }
    }

    /** Resolves a sound id ("s01" / "custom:file") into a resource-pack sound path. */
    fun soundPath(id: String): String = if (id.startsWith(CUSTOM_PREFIX)) {
        "aerix/haptics_custom/" + sanitizeSoundName(id.removePrefix(CUSTOM_PREFIX))
    } else {
        "aerix/haptics/$id"
    }

    private fun fmt(x: Float): String {
        val v = (x * 1000).toInt() / 1000.0
        return v.toString()
    }

    private fun soundEntry(id: String, assignment: HapticAssignment): String {
        val pitch = assignment.pitch.coerceIn(0.5f, 2.0f)
        val volume = assignment.volume.coerceIn(0f, 1f)
        return """{"name": "${soundPath(id)}", "type": "file", "pitch": ${fmt(pitch)}, "volume": ${fmt(volume)}}"""
    }

    /**
     * Builds the pack's `sounds.json`. Every action's events are replaced with its chosen
     * sounds (primary + optional random variant). `None` replaces the event with an empty
     * list, silencing it.
     */
    fun buildSoundsJson(assignments: Map<String, HapticAssignment>): String {
        val eventBodies = LinkedHashMap<String, String>()
        for (action in ACTIONS) {
            val assignment = assignments[action.id] ?: HapticAssignment()
            val ids = listOfNotNull(assignment.primary, assignment.variant)
                .filter { s -> SOUNDS.any { it.id == s } || s.startsWith(CUSTOM_PREFIX) }
            val soundsJson = ids.joinToString(", ") { soundEntry(it, assignment) }
            val body = """{"replace": true, "sounds": [$soundsJson]}"""
            for (event in action.events) {
                eventBodies[event] = body
            }
        }
        val sb = StringBuilder("{\n")
        var i = 0
        for ((event, body) in eventBodies) {
            sb.append("  \"").append(event).append("\": ").append(body)
            sb.append(if (i < eventBodies.size - 1) "," else "").append("\n")
            i++
        }
        sb.append("}")
        return sb.toString()
    }
}
