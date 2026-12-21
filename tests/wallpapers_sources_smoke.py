#!/usr/bin/env python3
"""The Wallpapers page is the three-source animated Minecraft gallery.

Contract kept by this test:
  * the curated catalog asset carries 36 entries - 12 each from wallsflow, motionbgs and
    moewalls - with https previews and detail pages, and motionbgs direct video links;
  * AerixSourceWallpapers downloads the source's own file (browser UA, no re-encode), resolves
    hidden video URLs from the detail page markup (og:video / source / video / download anchor /
    player JSON), applies through AerixThemeManager.applyClip (live, no restart) and themes the
    launcher from the preview's vibrant colour, releasing the solid UI theme so the accent shows;
  * WallpapersScreen is the gallery only: source filter chips, preview cards, no control bar and
    no old Wallpapers/Animations tabs;
  * the launcher UI theme offers Default and Dark only (Bro removed, Premium renamed);
  * the left-rail Cosmetics tab stays removed.

Run: python3 tests/wallpapers_sources_smoke.py
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSET = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "assets", "aerix_source_wallpapers.json")
ENGINE = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "java",
                      "net", "kdt", "pojavlaunch", "aerix", "components", "AerixSourceWallpapers.kt")
SCREEN = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "java",
                      "net", "kdt", "pojavlaunch", "aerix", "ui", "screens", "WallpapersScreen.kt")
PREFS = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "java",
                     "net", "kdt", "pojavlaunch", "aerix", "bridge", "AerixPreferences.kt")
RAIL = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "java",
                    "net", "kdt", "pojavlaunch", "aerix", "ui", "AerixNavigationRail.kt")
SHELL = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "java",
                     "net", "kdt", "pojavlaunch", "aerix", "ui", "AerixLauncherScreen.kt")
STRINGS = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "res", "values", "aerix_strings.xml")

failures = []


def check(cond, msg):
    if not cond:
        failures.append(msg)


def read(path):
    with open(path, "r", encoding="utf-8") as f:
        return f.read()


def main():
    # 1. Catalog: three sources, real links, unique ids.
    with open(ASSET, "r", encoding="utf-8") as f:
        catalog = json.load(f)
    wallpapers = catalog.get("wallpapers", [])
    check(len(wallpapers) == 36, "catalog must hold 36 wallpapers, got %d" % len(wallpapers))
    counts = {}
    for w in wallpapers:
        counts[w.get("source")] = counts.get(w.get("source"), 0) + 1
        check(str(w.get("preview", "")).startswith("https://"), "%s: preview must be https" % w.get("id"))
        check(str(w.get("detail", "")).startswith("https://"), "%s: detail must be https" % w.get("id"))
        check(w.get("title"), "%s: title required" % w.get("id"))
        if w.get("source") == "motionbgs":
            check(str(w.get("video", "")).startswith("https://motionbgs.com/dl/"),
                  "%s: motionbgs must carry its direct dl link" % w.get("id"))
    for source in ("wallsflow", "motionbgs", "moewalls"):
        check(counts.get(source) == 12, "expected 12 %s items, got %r" % (source, counts.get(source)))
    ids = [w.get("id") for w in wallpapers]
    check(len(ids) == len(set(ids)), "wallpaper ids must be unique")

    # 2. Engine: download, resolve, apply, theme.
    engine = read(ENGINE)
    for needle in ("resolveVideoUrl", "og:video", "<source", "<video", "(?:mp4|webm)",
                   "downloadAndApply", "extractVibrantAccent", "applyClip",
                   "saveUiTheme(AerixUiTheme.DEFAULT)", "saveColorTheme(AerixColorTheme.CUSTOM)",
                   "Mozilla/5.0", "downloadingId", "wallpaperRevision"):
        check(needle in engine, "engine must contain %r" % needle)
    check("re-encode" in engine or "no re-encode" in engine or "Never resized" in engine
          or "never resized" in engine or "not resized" in engine,
          "engine must document that source files are not re-encoded")
    check("parentFile?.mkdirs()" in engine,
          "engine must create the clip folder before the first write (fresh-install ENOENT)")

    # 3. Screen: gallery only - chips and cards, no control bar, no old tabs.
    screen = read(SCREEN)
    for needle in ("SourceWallpaperUi", "FILTERS", "SourceWallpaperCard", "produceState",
                   "LinearProgressIndicator", "APPLIED", "downloadAndApply"):
        check(needle in screen, "screen must contain %r" % needle)
    for gone in ("themeMotion", "backgroundBlur", "saveBackgroundOpacity",
                 "clipPicker", "showAnimations", "BundledClip", "WallpaperPresetCard",
                 "aerix_wallpaper_solid_dark",
                 "Animated Minecraft wallpapers from"):
        check(gone not in screen, "screen must no longer contain %r" % gone)
    check('"Wallpapers"' in screen, "the page keeps its Wallpapers title")

    # 4. UI theme: Default and Dark only.
    prefs = read(PREFS)
    check('PREMIUM("Dark")' in prefs, 'PREMIUM label must be "Dark"')
    check("AerixUiTheme.BRO" not in prefs and 'BRO("' not in prefs, "BRO option must be removed")
    strings = read(STRINGS)
    check('aerix_ui_theme_premium">Dark<' in strings, 'premium string must read "Dark"')
    check("aerix_ui_theme_bro" not in strings, "bro strings must be gone")

    # 5. Release version.
    version = read(os.path.join(ROOT, "version.properties")).strip()
    check(version == "versionName=2.6.2.1", "version.properties must read 2.6.2.1, got %r" % version)

    # 6. Cosmetics tab stays removed.
    rail = read(RAIL)
    shell = read(SHELL)
    check("COSMETICS" not in rail, "left rail must not declare COSMETICS")
    check("CosmeticsScreen" not in shell, "shell must not render CosmeticsScreen")
    check(not os.path.exists(os.path.join(ROOT, "app_pojavlauncher", "src", "main", "java",
                                          "net", "kdt", "pojavlaunch", "aerix", "ui",
                                          "screens", "CosmeticsScreen.kt")),
          "CosmeticsScreen.kt must be deleted")
    check("dashboard_cosmetics_smoke" not in read(
        os.path.join(ROOT, ".github", "workflows", "aerix-debug.yml")),
        "CI must not run the removed dashboard cosmetics test")

    if failures:
        print("FAIL: source wallpaper gallery is incomplete:")
        for msg in failures:
            print("  - " + msg)
        return 1
    print("PASS: 36-item source gallery, live apply + accent theme, clean page, theme options, no cosmetics tab")
    return 0


if __name__ == "__main__":
    sys.exit(main())
