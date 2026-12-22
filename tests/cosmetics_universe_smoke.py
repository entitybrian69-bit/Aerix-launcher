#!/usr/bin/env python3
"""The cosmetics universe is wired end to end: catalog -> slot -> sync -> bridge.

Capes were only the first slot. This locks the rest of the universe the same way:
wings and tails ride the back-slot frame pipeline, hats and halos ride the skin's
hat layer, and pets / trails / emotes / fist styles ride the properties file the
bridge mod reads from inside the game.

What it checks:
1. Every catalog exists with real entries in AerixClientCosmetics.kt.
2. Every slot has an equipped id in AerixClientStore that is both loaded and persisted.
3. The sync writes the assets each channel needs (head frames, slot properties, trigger file).
4. The frame builders keep the contracts the game side depends on: transparent cloth for
   silhouettes, hat-region-only pixels for head overlays.
5. The overlay exposes one tab per slot, passes the game dir through, and can fire triggers.
6. The bridge mod consumes every channel, guards each slot separately, and reports status.
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch"
MOD = ROOT / "aerix_client_mod/src/main/java/aerix/client/mod"

cosmetics = (JAVA / "aerix/client/AerixClientCosmetics.kt").read_text()
store = (JAVA / "aerix/client/AerixClientStore.kt").read_text()
overlay = (JAVA / "aerix/client/AerixClientOverlayView.kt").read_text()
bridge = (MOD / "CosmeticsBridge.java").read_text()
client_mod = (MOD / "AerixClientMod.java").read_text()
fabric = (ROOT / "aerix_client_mod/src/main/resources/fabric.mod.json").read_text()

problems = []


def check(condition, message):
    if not condition:
        problems.append(message)


def count(haystack, needle):
    return haystack.count(needle)


# ── 1. Catalogs exist with real entries ───────────────────────────────────────────────────────
for catalog in ("wings", "tails", "heads", "pets", "trails", "emotes", "fists"):
    check(f"val {catalog}:" in cosmetics, f"the {catalog} catalog must exist")

check(count(cosmetics, "backKind = BackKind.WING") >= 4, "at least four wing items")
check(count(cosmetics, "backKind = BackKind.TAIL") >= 3, "at least three tail items")
check(count(cosmetics, "\n        ClientHeadSpec(") >= 8, "at least eight head items")
check(count(cosmetics, "\n        ClientPetSpec(") >= 6, "at least six pets")
check(count(cosmetics, "\n        ClientTrailSpec(") >= 6, "at least six trails")
check(count(cosmetics, "\n        ClientEmoteSpec(") >= 5, "at least five emotes")
check(count(cosmetics, "\n        ClientFistSpec(") >= 5, "at least five fist styles")
check("val backItems: List<ClientCapeSpec> get() = capes + wings + tails" in cosmetics,
      "the back slot must be capes + wings + tails")
for helper in ("effectiveHeadSpec", "effectivePetSpec", "effectiveTrailSpec",
               "effectiveEmoteSpec", "effectiveFistSpec"):
    check(f"fun {helper}()" in cosmetics, f"{helper} must resolve the equipped slot")

# ── 2. Store slots: declared, loaded, persisted ───────────────────────────────────────────────
for slot in ("equippedHeadId", "equippedPetId", "equippedTrailId",
             "equippedEmoteId", "equippedFistId"):
    check(f"var {slot} by mutableStateOf" in store, f"{slot} must be a state in the store")
    check(f'getString("{slot}", CAPE_NONE)' in store, f"{slot} must load from preferences")
    check(f'putString("{slot}", {slot})' in store, f"{slot} must persist to preferences")

# ── 3. Sync writes every channel's files ──────────────────────────────────────────────────────
check("syncHeadAssetsTo(configDir)" in cosmetics, "cape sync must also sync head frames")
check("syncSlotConfigTo(configDir)" in cosmetics, "cape sync must also sync the slot properties")
check('"aerix_head_frames"' in cosmetics, "head frames live in config/aerix_head_frames")
check('"aerix_cosmetics.properties"' in cosmetics, "slots live in config/aerix_cosmetics.properties")
check('"aerix_emote.trigger"' in cosmetics, "play buttons fire config/aerix_emote.trigger")
for key in ("petItem=", "trailColor=", "trailParticle=", "emoteScript=",
            "fistCadence=", "fistLunge=", "fistBurst="):
    check(key in cosmetics, f"the slot properties must carry {key}")
check("fun triggerCosmeticAction" in cosmetics, "the launcher must be able to fire a trigger")

# ── 4. Frame-builder contracts ────────────────────────────────────────────────────────────────
check("private fun buildWingFrameBitmap" in cosmetics, "wing frames must be generated")
check("private fun buildTailFrameBitmap" in cosmetics, "tail frames must be generated")
check("fun buildHeadFrameBitmap" in cosmetics, "head frames must be generated")
# Wings and tails must start transparent or the cape renders as an opaque rectangle.
wing_section = cosmetics[cosmetics.index("private fun buildWingFrameBitmap"):cosmetics.index("private fun buildTailFrameBitmap")]
tail_section = cosmetics[cosmetics.index("private fun buildTailFrameBitmap"):cosmetics.index("fun buildHeadFrameBitmap")]
check("Bitmap.Config.ARGB_8888" in wing_section and "eraseColor(AndroidColor.TRANSPARENT)" in wing_section,
      "wing frames must be transparent cloth")
check("Bitmap.Config.ARGB_8888" in tail_section and "eraseColor(AndroidColor.TRANSPARENT)" in tail_section,
      "tail frames must be transparent cloth")
head_section = cosmetics[cosmetics.index("buildHeadFrameBitmap"):]
for face, origin in (('"top"', "40 to 0"), ('"front"', "40 to 8"),
                     ('"right"', "32 to 8"), ('"left"', "48 to 8"), ('"back"', "56 to 8")):
    check(f"{face} -> {origin}" in head_section,
          f"head overlay must draw {face} at the skin's hat-layer origin {origin}")

# ── 5. Overlay: one tab per slot, game dir wired, triggers fire ───────────────────────────────
check('listOf("BACK", "HEAD", "PET", "TRAIL", "EMOTE", "FIST")' in overlay,
      "the cosmetics page must expose one tab per slot")
for helper in ("BackSlotGrid", "HeadSlotGrid", "PetSlotGrid",
               "TrailSlotGrid", "EmoteSlotGrid", "FistSlotGrid"):
    check(f"private fun {helper}" in overlay, f"{helper} must render its tab")
check("ClientCapesSubPage(onSyncCape = onSyncCape, gameDir = gameDir)" in overlay,
      "the subpage must receive the game dir for triggers")
check('triggerCosmeticAction(context, gameDir, "emote")' in overlay,
      "the emote play button must fire the trigger")
check('triggerCosmeticAction(context, gameDir, "fist")' in overlay,
      "the fist test button must fire the trigger")
check('gameStatus["cosmetics"]' in overlay,
      "the page must surface the bridge's cosmetics status line")

# ── 6. Bridge mod: consumes every channel, per-slot guards, status ────────────────────────────
check("cosmetics.tick(mc, runDir);" in client_mod, "AerixClientMod must tick the cosmetics bridge")
check('setProperty("cosmetics", cosmetics.statusLine())' in client_mod,
      "the status file must carry the cosmetics line")
check('"1.3.0"' in fabric and '"1.3.0"' in client_mod, "mod version must be bumped together")
for channel in ("aerix_cosmetics.properties", "aerix_head_frames", "aerix_emote.trigger"):
    check(channel in bridge, f"the bridge must read {channel}")
for slot_tick in ("tickHead", "tickTrail", "tickPet", "tickEmote", "tickFist"):
    check(f"private void {slot_tick}" in bridge, f"the bridge must implement {slot_tick}")
# Each slot guarded separately: one broken handle must not kill the others.
for slot_tick in ("tickHead", "tickTrail", "tickPet"):
    check(f"try {{\n                {slot_tick}" in bridge,
          f"{slot_tick} needs its own guard so one failure degrades one status segment")
check('return "head " + headStatus' in bridge,
      "statusLine must report every slot")
check("restored" in bridge, "turning the head slot off must restore the original skin")

if problems:
    print("cosmetics universe check: FAILED")
    for problem in problems:
        print("  -", problem)
    sys.exit(1)

print("cosmetics universe check: wings, tails, headwear, pets, trails, emotes and fist "
      "styles are catalogued, equipped, synced and consumed by the bridge")
