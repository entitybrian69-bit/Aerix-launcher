#!/usr/bin/env python3
"""Wiring checks for the in-game "Integrated Game Booster" deck.

The deck must be a control surface, not a poster: every switch on it reaches something real -
the Android game-mode API, sustained GPU clocks, the pojavexec big-core pin, the live touch
sensitivity the game reads per event, real memory sweeps, and real thermals - and the tab that
opens it lives in the in-game menu's left bar exactly where the player already flips switches.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app_pojavlauncher/src/main/java/net/kdt/pojavlaunch'
RES = ROOT / 'app_pojavlauncher/src/main/res'


def read(path):
    return path.read_text(encoding='utf-8')


menu = read(JAVA / 'aerix/ui/game/GameMenuScreen.kt')
booster_screen = read(JAVA / 'aerix/ui/game/GameBoosterScreen.kt')
booster = read(JAVA / 'aerix/booster/AerixGameBooster.kt')
runner = read(JAVA / 'utils/jre/GameRunner.java')
affinity = read(ROOT / 'app_pojavlauncher/src/main/jni/affinity.c')
strings = read(RES / 'values/aerix_strings.xml')

# ── 1. The tab and the page exist and are wired to each other ────────────────────────────────
assert 'BOOSTER' in menu.split('enum class GameMenuPage')[1].split('}')[0], \
    'the menu needs a BOOSTER page'
assert 'R.string.aerix_ingame_menu_booster' in menu, \
    'the left bar needs the Integrated Game Booster tab'
assert 'onOpenBooster' in menu and 'page = GameMenuPage.BOOSTER' in menu, \
    'the tab must open the booster page'
assert 'GameBoosterScreen(' in menu and 'onBack = { page = GameMenuPage.MAIN }' in menu, \
    'the booster page must render and walk back to the main page'
assert 'aerix_ingame_menu_booster' in strings and 'aerix_booster_boost' in strings

# ── 2. The deck shows the mockup: ring, four presets, five switches, two graphs, the button ──
for mode in ('ECO', 'BALANCED', 'PERFORMANCE', 'TURBO'):
    assert mode in booster.split('enum class Mode')[1].split('}')[0], \
        'the deck needs the four presets the design shows'
for card in ('aerix_booster_cpu', 'aerix_booster_gpu', 'aerix_booster_ram',
             'aerix_booster_fan', 'aerix_booster_touch'):
    assert card in booster_screen and card in strings, \
        'the deck needs the five switch cards from the design: ' + card
assert 'aerix_booster_boost' in booster_screen and 'BoostButton(' in booster_screen
assert 'fpsHistory' in booster_screen and 'tempHistory' in booster_screen, \
    'the FPS and TEMP sparklines must draw real sample buffers'
assert 'FpsGauge(' in booster_screen, 'the performance ring is the heart of the deck'
for icon in ('aerix_ic_eco_leaf.xml', 'aerix_ic_balance.xml', 'aerix_ic_flame.xml',
             'aerix_ic_cpu.xml', 'aerix_ic_gpu.xml', 'aerix_ic_fan.xml'):
    assert (RES / 'drawable' / icon).is_file(), 'missing deck icon ' + icon

# ── 3. Every switch reaches something real ───────────────────────────────────────────────────
# Game Mode API (Android 13+), best-effort and version-guarded; reached reflectively so
# every stub surface compiles it.
assert 'Class.forName("android.app.GameManager")' in booster and '"setGameMode"' in booster
assert '"setGameState"' in booster and 'Build.VERSION_CODES.TIRAMISU' in booster
assert 'runCatching' in booster, 'a device that refuses a boost is not an error, just a smaller boost'
# Sustained GPU clocks, live on the game window.
assert 'setSustainedPerformanceMode' in booster
# Big-core pin: the JNI lands in pojavexec and the launch path arms it behind the preference.
assert 'external fun nativePinBigCores' in booster and 'System.loadLibrary("pojavexec")' in booster
assert 'Java_net_kdt_pojavlaunch_aerix_booster_AerixGameBooster_nativePinBigCores' in affinity, \
    'the affinity pin needs its JNI entry point'
assert 'make_big_core_affine()' in affinity
assert 'PREF_BIG_CORE_AFFINITY' in runner and 'AerixGameBooster.pinBigCores()' in runner, \
    'the bigCoreAffinity preference must actually pin the game at launch'
# Touch sensitivity: live value the game reads on every touch event.
assert '"gameMouseSensitivity"' in booster and 'LauncherPreferences.loadPreferences' in booster
# RAM: a real collection pass over real process memory.
assert 'System.gc()' in booster and 'ActivityManager.MemoryInfo' in booster
# Thermals: the battery thermistor and the OS thermal status.
assert 'ACTION_BATTERY_CHANGED' in booster and '"temperature"' in booster
assert 'currentThermalStatus' in booster
# The gauge reads the same FPS sources the launcher's own readout does.
assert 'NativeFrameCounter.read()' in booster and 'ClientFpsProbe.read()' in booster, \
    'a 26.3-presented frame must not read as zero on the ring'

print('Game booster deck wiring smoke test passed')
