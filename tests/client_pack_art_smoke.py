#!/usr/bin/env python3
"""Structural contract for the Aerix Client pack art overhaul (void gear + shine + thunder + light GUIs).

Pure source-text assertions (nothing Android runs here): pins the void-purple
diamond/netherite restyle, the thick white top-to-bottom shine loop, the trident's
three orbiting thunder bolts, the ender-pearl shine, and the light-gray GUI theme.
"""

import pathlib
import re
import sys

REPO = pathlib.Path(__file__).resolve().parents[1]
GEN = REPO / (
    "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/"
    "aerix/client/AerixClientPackGenerator.kt"
)

failures = []


def ok(label: str, cond: bool) -> None:
    print(("PASS" if cond else "FAIL") + ": " + label)
    if not cond:
        failures.append(label)


def main() -> int:
    text = GEN.read_text(encoding="utf-8")

    # ── 0. Schema bump: existing installs must regenerate the pack exactly once ──
    ok("pack schema rev bumped for the current pack generation",
       'PACK_SCHEMA_REV = "v8_haptics_2026"' in text)

    # ── 1. Void-purple diamond & netherite gear (photo-1 style) ──
    ok("isVoidGear covers diamond_/netherite_ tool+armor suffixes",
       "private fun isVoidGear(fileName: String): Boolean" in text
       and 'fileName.startsWith("diamond_") || fileName.startsWith("netherite_")' in text
       and "ANIMATED_VANILLA_ITEM_SUFFIXES.any { fileName.endsWith(it) }" in text)
    ok("recolorVoidGear hue-remaps to violet via HSV",
       "private fun recolorVoidGear(baseBmp: Bitmap): Bitmap" in text
       and "Color.RGBToHSV" in text and "Color.HSVToColor" in text
       and "262f + v * 12f" in text)
    ok("void gear is routed in the animated pass",
       "val voidGear = isVoidGear(fileName)" in text
       and "recolorVoidGear(baseBmp)" in text)
    ok("static void-gear pass exists for the animation-off path",
       "private fun appendVoidGearStatic(" in text
       and "appendVoidGearStatic(zos, mcVersion, instanceGameDir)" in text)

    # ── 2. Thick white shine sweeping top -> bottom in a loop ──
    ok("buildWhiteShineStrip exists with a travelling horizontal band",
       "private fun buildWhiteShineStrip(baseBmp: Bitmap): Bitmap" in text
       and "bandCenter = -3f + f * (sz + 6f) / frames" in text
       and "(255 - Color.red(c)) * boost" in text)
    ok("shine animates over 10 looping frames",
       re.search(r"private fun buildWhiteShineStrip[\s\S]{0,400}?val frames = 10", text) is not None)
    ok("diamond/netherite gear + ender pearl get the white shine",
       'voidGear || fileName == "ender_pearl.png" -> buildWhiteShineStrip(themed)' in text)

    # ── 3. Trident: three thunder bolts revolving, one by one ──
    ok("buildTridentThunderStrip exists with 3 orbiting bolts",
       "private fun buildTridentThunderStrip(baseBmp: Bitmap): Bitmap" in text
       and "for (k in 0 until 2)" in text and "k * 120.0" in text)
    ok("exactly one bolt flares at a time in rotation",
       "(f + k) % 3 == 0" in text and "stampThunderBolt(" in text)
    ok("trident is routed to the thunder strip",
       '"trident.png" -> buildTridentThunderStrip(themed)' in text)
    ok("thunder strips carry the animation .mcmeta",
       'putText(zos, "$path.mcmeta", """{"animation":{"frametime":2}}""")' in text)

    # ── 4. Light-gray GUI theme for every screen ──
    ok("GUI recolor is the light-gray pass",
       "private fun recolorGuiLightGray(src: Bitmap, path: String): Bitmap?" in text
       and "recolorGuiLightGray(rawBmp, path)" in text)
    ok("light-gray ramp present (panels ~182-232, slots ~132-182)",
       "182f + t * 44f" in text and "132f + t * 50f" in text)
    ok("dirt/menu backgrounds fold into the light family",
       "Dirt / stone / menu backgrounds become the same light gray family." in text
       and "0.30f + 172f * 0.70f" in text)
    ok("book pages are light paper, ink untouched",
       "book pages become light gray paper" in text)
    ok("light fallback GUI assets (tiles/buttons/hotbar)",
       "private fun appendLightFallbackGuiAssets(" in text
       and "0xFFB2B2B8" in text and "0xD2B2B2B8" in text
       and "Color.argb(190, 178, 178, 184)" in text)
    ok("legacy widgets sheet is the light build",
       "buildLightGrayWidgets()" in text and "buildCrimsonDarkWidgets" not in text)
    ok("no dark-theme literals remain",
       all(s not in text for s in (
           "0xFF13151B", "0x181A20", "0x121418", "0x34141C", "0xDC1E3A",
           "220, 30, 58", "255, 46, 76", "0x0A0B0E", "0x2D313C",
       )))
    ok("container titles are not gray-tinted anymore (vanilla dark text on light GUI)",
       "darkenContainerLangJson" not in text)

    if failures:
        print(f"\n{len(failures)} client-pack art contract failure(s)")
        return 1
    print("\nclient_pack_art_smoke OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
