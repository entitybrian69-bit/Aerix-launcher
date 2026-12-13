#!/usr/bin/env python3
"""Structural contract for the Haptics custom action-sound system.

Pins the 21 shipped mini sounds, the 14-action mapping surface, None semantics,
the sounds.json writer, the "Haptics" settings tab wiring, and the CI checks.
"""

import pathlib
import sys

REPO = pathlib.Path(__file__).resolve().parents[1]
CLIENT = REPO / "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/aerix/client"
UI = REPO / "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/aerix/ui"
RES = REPO / "app_pojavlauncher/src/main/res/values/aerix_strings.xml"
ASSETS = REPO / "app_pojavlauncher/src/main/assets/aerix/haptics"

failures = []


def ok(label: str, cond: bool) -> None:
    print(("PASS" if cond else "FAIL") + ": " + label)
    if not cond:
        failures.append(label)


def main() -> int:
    catalog = (CLIENT / "HapticsSoundCatalog.kt").read_text(encoding="utf-8")
    store = (CLIENT / "AerixHapticsStore.kt").read_text(encoding="utf-8")
    gen = (CLIENT / "AerixClientPackGenerator.kt").read_text(encoding="utf-8")
    rpo = (REPO / "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/aerix/resourcepack/ResourcePackOptions.java").read_text(encoding="utf-8")
    screen = (UI / "screens/HapticsScreen.kt").read_text(encoding="utf-8")
    settings = (UI / "screens/SettingsScreen.kt").read_text(encoding="utf-8")
    nav = (UI / "AerixNav.kt").read_text(encoding="utf-8")
    strings = RES.read_text(encoding="utf-8")
    dbg = (REPO / ".github/workflows/aerix-debug.yml").read_text(encoding="utf-8")
    rel = (REPO / ".github/workflows/release.yml").read_text(encoding="utf-8")

    # ── 1. The 21 shipped mini sounds exist as real OGG Vorbis assets ──
    oggs = sorted(ASSETS.glob("s??.ogg"))
    ok("21 sound assets shipped", len(oggs) == 21)
    ok("every asset is an Ogg stream",
       all(p.read_bytes()[:4] == b"OggS" for p in oggs))
    ok("catalog lists 21 sounds with labels",
       catalog.count('HapticSound("s') == 21)

    # ── 2. The 14 action rows (and only those) ──
    expected_ids = ["attack", "hurt", "break", "place", "shoot", "projectile_hit",
                    "pickup", "levelup", "eat", "chest", "ui_click", "teleport",
                    "shield", "footsteps"]
    for action_id in expected_ids:
        ok(f"action row '{action_id}' defined", f'"{action_id}"' in catalog)
    ok("exactly 14 action rows", catalog.count("\n        HapticAction(") == 14)

    # ── 3. Version-safe event supersets + None semantics in sounds.json ──
    ok("block sound-type superset covers break/place/step",
       'blockEvents("break")' in catalog and 'blockEvents("place")' in catalog
       and 'blockEvents("step")' in catalog and '"entity.player.attack.strong"' in catalog)
    ok("sounds.json replaces events", '"replace": true' in catalog)
    ok("None produces an empty sound list", '"sounds": [$soundsJson]' in catalog
       and "silencing it" in catalog)

    # ── 4. Store: persistence, stamp, presets, custom import ──
    ok("store persists + stamps the mapping",
       "fun save(context: Context)" in store and "fun stamp(): String" in store)
    ok("store supports presets + custom .ogg import",
       "fun applyPreset(" in store and "fun importCustom(" in store
       and "haptics_custom" in store)

    # ── 4b. Out-of-box + playback correctness (the "no sound" regression) ──
    ok("first run starts alive with the Aerix Default preset",
       'if (raw == null)' in store and 'it.id == "default"' in store
       and "First run: start alive" in store)
    ok("pre-fix all-None default state is repaired on load",
       'presetId == "default" && out.values.all { it.primary == null }' in store)
    ok("preview is a MediaPlayer one-shot with visible status",
       "MediaPlayer()" in screen and "setOnPreparedListener" in screen
       and "setOnErrorListener" in screen and "audioStatus" in screen)
    ok("self-test card explains playback instead of failing silently",
       '"Play test sound"' in screen and '"Reset Haptics to defaults"' in screen
       and 'preview.play("s12")' in screen)
    ok("preview loads from staged cache files on the game volume stream",
       "haptics_preview_" in screen and "setDataSource(file.absolutePath" in screen
       and "USAGE_GAME" in screen and "openFd" not in screen)
    ok("pack builder initializes the haptics store on every path",
       gen.count("AerixHapticsStore.init(context)") >= 2)

    # ── 5. Generator writes the pack entries + rebuild stamp ──
    ok("generator ships sounds + sounds.json",
       "private fun appendHapticsSounds(" in gen
       and '"assets/minecraft/sounds.json"' in gen
       and '"assets/minecraft/sounds/aerix/haptics/${sound.id}.ogg"' in gen)
    ok("pack rebuild stamp includes the mapping",
       '"haptics="' in gen and "AerixHapticsStore.stamp()" in gen)
    ok("pack schema bumped for the haptics release",
       'PACK_SCHEMA_REV = "v9_haptics_2026"' in gen)
    ok("haptics sound layer is a top-priority split pack",
       'HAPTICS_PACK_FILE_NAME = "Aerix-Haptics.zip"' in gen
       and "fun buildHapticsPack(" in gen
       and "ResourcePackOptions.mergeTopPack(" in gen
       and "static String mergeTopPack(" in rpo)
    ok("sounds.json is dual-written (main fallback + top pack)",
       gen.count("appendHapticsSounds(zos, context, writtenPaths)") >= 2)

    # ── 6. The "Haptics" settings tab ──
    ok("nav exposes the haptics tab", 'TAB_HAPTICS = "haptics"' in nav)
    ok("settings screen hosts the tab",
       "AerixNav.TAB_HAPTICS" in settings and "HapticsTabContent(activity)" in settings)
    ok("screen has master switch, presets, preview and None rows",
       "MiraiSwitchSettingsCard(" in screen and "HapticPresetCard(" in screen
       and "HapticsPreviewPlayer" in screen and '"None (no sound)"' in screen)
    ok("pitch + volume sliders per action",
       "aerix_haptics_pitch" in screen and "aerix_haptics_volume" in screen
       and "Slider(" in screen)

    # ── 7. Strings + CI registration ──
    for key in ("aerix_haptics_master_title", "aerix_haptics_preset_title",
                "aerix_haptics_sound_title", "aerix_haptics_variant_title",
                "aerix_haptics_preview", "aerix_haptics_next_launch_note"):
        ok(f"string {key}", key in strings)
    ok("smoke registered in both workflows",
       "haptics_sounds_smoke.py" in dbg and "haptics_sounds_smoke.py" in rel)
    ok("offline catalog test registered in CI",
       "HapticsCatalogOfflineTest.kt" in dbg)

    if failures:
        print(f"\n{len(failures)} haptics contract failure(s)")
        return 1
    print("\nhaptics_sounds_smoke OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
