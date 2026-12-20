#!/usr/bin/env python3
"""The cape catalog grows without the UI lying about how big it is.

Four new animated capes (Prism Rift, Tidecaller, Glitch Protocol, Vital Pulse) ship with four
new animation styles. Everything in-game is driven by `AerixClientCosmetics.capes` and the
per-style shader branches, so this locks down:

1. Each new style exists in the enum AND is wired into the highlight shader, the base-cloth
   motif and the per-frame motion - an enum value with no shader branch is a cape that
   renders dead flat (or fails to compile where the `when` is exhaustive).
2. Each new cape is a real catalog entry with its style, listed with the free capes rather
   than buried after the owner exclusives.
3. The menu reads the catalog's size instead of a hardcoded "15" that would go stale, while
   the grid and the 12-frame in-game sync stay driven by the same list.
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch"

cosmetics = (JAVA / "aerix/client/AerixClientCosmetics.kt").read_text()
overlay = (JAVA / "aerix/client/AerixClientOverlayView.kt").read_text()

problems = []


def check(condition, message):
    if not condition:
        problems.append(message)


NEW_STYLES = ("PRISM", "WAVES", "GLITCH", "HEARTBEAT")
NEW_CAPES = (
    ("prism_rainbow", "PRISM"),
    ("tidal_caller", "WAVES"),
    ("glitch_protocol", "GLITCH"),
    ("vital_pulse", "HEARTBEAT"),
)

# ── 1. The enum grew, and every new style is actually implemented ─────────────────────────────
enum_block = cosmetics[:cosmetics.index("data class ClientCapeSpec")]
for style in NEW_STYLES:
    check(f"\n    {style}" in enum_block,
          f"CapeAnimStyle must declare {style}")

# Three wirings per style: highlight shader, base motif, per-frame motion (PRISM also has
# its hue-cycling special case in the frame builder).
for style in NEW_STYLES:
    uses = cosmetics.count(f"CapeAnimStyle.{style}")
    check(uses >= 3,
          f"{style} must be wired into the shader, the motif and the frame motion "
          f"(found {uses} references, need at least 3)")

check("AndroidColor.HSVToColor" in cosmetics,
      "the prism sweep must cycle hue, or it is a single-color band like every other cape")

# ── 2. The four capes are real entries, with the right styles, among the free ones ─────────────
for cape_id, style in NEW_CAPES:
    entry_at = cosmetics.find(f'id = "{cape_id}"')
    check(entry_at >= 0, f"catalog must contain the {cape_id} cape")
    if entry_at >= 0:
        entry = cosmetics[entry_at:entry_at + 400]
        check(f"animStyle = CapeAnimStyle.{style}" in entry,
              f"{cape_id} must use the {style} animation style")
        check("requiredEmail" not in entry,
              f"{cape_id} is a free cape and must not be gated behind an account")

check(cosmetics.index('id = "prism_rainbow"') < cosmetics.index('id = "owner_crimson"'),
      "the free capes must be listed before the owner exclusives")

# ── 3. The menu counts the catalog instead of hardcoding a number ──────────────────────────────
check('"15 CAPES' not in overlay,
      'the capes module must not claim a fixed "15 CAPES" now that the catalog moved')
check('"15 Animated Capes"' not in overlay,
      'the grid header must not claim a fixed "15 Animated Capes"')
check("${AerixClientCosmetics.backItems.size} Back Items" in overlay,
      "the back tab header must read AerixClientCosmetics.backItems.size")
check("ITEMS \\u203a" in overlay or "$total ITEMS" in overlay,
      "the home module status must total the catalogs dynamically")

# ── 4. The grid and the in-game frames are still driven by that same list ──────────────────────
check("AerixClientCosmetics.backItems.chunked(3)" in overlay,
      "the back grid must render every back item (capes, wings and tails), new ones included")
check("wings + tails" in cosmetics or "val wings: List<ClientCapeSpec>" in cosmetics,
      "wings must live in the catalog")
check("val tails: List<ClientCapeSpec>" in cosmetics,
      "tails must live in the catalog")
check("val total = 12" in cosmetics,
      "the in-game sync must keep writing the 12 animated frames the bridge mod expects")
check('String.format(java.util.Locale.ROOT, "frame_%02d.png", i)' in cosmetics,
      "frame naming must not change; ModernCapeBridge reads frame_00..frame_11")
check("sampleAnimatedHighlight(spec.animStyle, u, v, phase)" in
      (JAVA / "aerix/client/LiquidCrystalComponents.kt").read_text(),
      "the menu swatch must keep sampling the shared shader so new styles preview live")

if problems:
    print("animated cape catalog check: FAILED")
    for problem in problems:
        print("  -", problem)
    sys.exit(1)

print("animated cape catalog check: four new animated capes ship with working shaders, "
      "and the menu counts the catalog instead of a hardcoded 15")
