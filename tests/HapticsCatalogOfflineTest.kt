import net.kdt.pojavlaunch.aerix.client.HapticsSoundCatalog

/**
 * Standalone behavioral checks for the Haptics catalog: compiled with kotlinc in CI
 * together with HapticsSoundCatalog.kt (which is android-free).
 */
fun main() {
    val c = HapticsSoundCatalog

    // 1. The 21 shipped sounds and the 14 assignable actions.
    check(c.SOUNDS.size == 21) { "expected 21 sounds, got ${c.SOUNDS.size}" }
    check(c.SOUNDS.map { it.id } == (1..21).map { "s%02d".format(it) }) { "sound ids must be s01..s21" }
    check(c.ACTIONS.size == 14) { "expected 14 actions, got ${c.ACTIONS.size}" }
    check(c.ACTIONS.map { it.id } == listOf(
        "attack", "hurt", "break", "place", "shoot", "projectile_hit", "pickup",
        "levelup", "eat", "chest", "ui_click", "teleport", "shield", "footsteps",
    )) { "action ids/order mismatch" }

    // 2. Event tables must be pairwise disjoint (one action per event).
    val seen = HashSet<String>()
    for (action in c.ACTIONS) {
        for (event in action.events) {
            check(seen.add(event)) { "event $event mapped by two actions" }
        }
    }

    // 3. Version-safe supersets cover the core interactions.
    val breakEvents = c.ACTIONS.first { it.id == "break" }.events
    check(breakEvents.contains("block.stone.break")) { "stone breaks must be covered" }
    check(breakEvents.contains("block.wood.break")) { "wood breaks must be covered" }
    check(breakEvents.contains("block.glass.break")) { "glass breaks must be covered" }
    check(c.ACTIONS.first { it.id == "place" }.events.contains("block.stone.place"))
    check(c.ACTIONS.first { it.id == "footsteps" }.events.contains("block.stone.step"))
    check(c.ACTIONS.first { it.id == "attack" }.events.contains("entity.player.attack.strong"))
    check(c.ACTIONS.first { it.id == "hurt" }.events.contains("entity.player.hurt"))
    check(c.ACTIONS.first { it.id == "ui_click" }.events == listOf("ui.button.click"))

    // 4. None = silent replacement: every event still replaced, sounds list empty.
    val silent = c.buildSoundsJson(mapOf("attack" to HapticsSoundCatalog.HapticAssignment(null, null, 1f, 1f)))
    check(silent.contains(""""replace": true""")) { "events must be replaced" }
    check(silent.contains(""""sounds": []""")) { "None must produce an empty sound list" }
    check(!silent.contains("aerix/haptics/")) { "None must not reference a sound file" }

    // 5. Primary + optional random variant + pitch/volume pass through.
    val mapped = c.buildSoundsJson(
        mapOf("attack" to HapticsSoundCatalog.HapticAssignment("s01", "s02", 1.5f, 0.5f))
    )
    check(mapped.contains("aerix/haptics/s01")) { "primary missing" }
    check(mapped.contains("aerix/haptics/s02")) { "variant missing" }
    check(mapped.contains(""""pitch": 1.5""")) { "pitch missing: $mapped" }
    check(mapped.contains(""""volume": 0.5""")) { "volume missing" }

    // 6. Default mapping silences everything.
    val defaults = c.buildSoundsJson(c.defaultAssignments())
    check(defaults.contains(""""entity.player.attack.crit": {"replace": true, "sounds": []}"""))

    // 7. Custom import path resolution + sanitizing.
    check(c.soundPath("custom:My Sound.ogg") == "aerix/haptics_custom/my_sound") {
        "custom path sanitize mismatch: ${c.soundPath("custom:My Sound.ogg")}"
    }
    check(c.soundPath("s13") == "aerix/haptics/s13")

    // 8. Presets.
    check(c.PRESETS.map { it.id } == listOf("default", "arcade", "asmr", "glass", "silent"))
    check(c.PRESETS.first { it.id == "silent" }.assignments.isEmpty()) { "Silent PvP must map nothing" }

    println("HapticsCatalogOfflineTest OK")
}
