#!/usr/bin/env python3
"""Wiring checks for the performance stack (the Performance tab and its machinery).

Every control on the Performance page must reach a real mechanism: Minecraft's own options.txt,
the launcher's runtime preferences, the Android game-mode API, the OS thermal status, the page
cache, the JVM's GC flags, and the install queue. This pins that wiring so none of it silently
degrades into a placebo.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app_pojavlauncher/src/main/java/net/kdt/pojavlaunch'
RES = ROOT / 'app_pojavlauncher/src/main/res'


def read(path):
    return path.read_text(encoding='utf-8')


tuner = read(JAVA / 'aerix/perf/AerixPerfTuner.kt')
gc = read(JAVA / 'utils/jre/JvmGcTuning.java')
runner = read(JAVA / 'utils/jre/GameRunner.java')
activity = read(JAVA / 'game/GameActivity.java')
installer = read(JAVA / 'aerix/client/AerixClientInstaller.kt')
queue = read(JAVA / 'aerix/bridge/AerixInstallQueue.kt')
screen = read(JAVA / 'aerix/ui/screens/PerformanceScreen.kt')
settings = read(JAVA / 'aerix/ui/screens/SettingsScreen.kt')
nav = read(JAVA / 'aerix/ui/AerixNav.kt')
booster = read(JAVA / 'aerix/ui/game/GameBoosterScreen.kt')
perf_settings = read(JAVA / 'aerix/client/ClientPerformanceSettings.kt')

# ── 1. The tuner: three profiles, device tier, and real mechanisms ────────────────────────────
for profile in ('BATTERY', 'PERFORMANCE', 'TURBO'):
    assert profile in tuner.split('enum class Profile')[1].split('}')[0], \
        'the plan asks for turbo/perf/battery profiles'
assert 'Tier { LOW, MID, HIGH }' in tuner, 'device tier detection must classify hardware'
assert 'totalMem' in tuner and 'availableProcessors' in tuner
# One profile moves the whole stack.
assert '"sustainedPerformance"' in tuner and 'DisplayRefreshMode.PREF_KEY' in tuner
assert '"bigCoreAffinity"' in tuner and '"resolutionRatio"' in tuner
assert 'ClientPerformanceSettings.profile(' in tuner, \
    "the game's own presets must follow the profile"
assert '"Battery Saver"' in tuner and '"Balanced"' in tuner and '"Maximum FPS"' in tuner
# Thermals: the battery thermistor and the OS status, with real degradation.
assert 'ACTION_BATTERY_CHANGED' in tuner and '"temperature"' in tuner
assert 'currentThermalStatus' in tuner
assert '"Cool Down"' in tuner and 'degradeForHeat' in tuner
# Android game mode at launch (reflective, literal mode values).
assert 'Class.forName("android.app.GameManager")' in tuner and '"setGameMode"' in tuner
assert 'Build.VERSION_CODES.TIRAMISU' in tuner and 'PREF_GAME_MODE' in tuner
# Shader-cache warmup reads real files into the page cache.
assert 'warmShaderCaches' in tuner and 'inputStream' in tuner and 'budgetBytes' in tuner
# Adaptive resolution: hysteresis bounded to the player's baseline.
assert 'adaptiveResTick' in tuner and 'adaptiveResStart' in tuner
assert 'resSlow' in tuner and 'resFast' in tuner
# GC tiering answers for Java.
assert 'gcModeInt' in tuner and '@JvmOverloads' in tuner
# The background-work gate.
assert 'backgroundPaused' in tuner and 'setGameActive' in tuner
assert 'fun sampleFps' in tuner and 'NativeFrameCounter.read()' in tuner

# ── 2. GC tiering is real flag sets, chosen by the tuner ──────────────────────────────────────
assert 'public static volatile int sGcTier' in gc and 'int tier = sGcTier;' in gc, \
    'the tier arrives as a plain field so JvmGcTuning still compiles alone under javac'
assert 'JvmGcTuning.sGcTier = gcModeInt()' in tuner, 'the tuner must arm the tier at launch'
assert 'pauseTunedArgs' in gc and 'throughputArgs' in gc
assert 'MaxGCPauseMillis=30' in gc and 'MaxGCPauseMillis=200' in gc
assert 'hasExplicitGcArg' in gc, 'user-specified GC flags must always win'

# ── 3. The launch path arms everything ────────────────────────────────────────────────────────
assert 'AerixPerfTuner.applyAtLaunch(activity, instance.getGameDirectory())' in runner
assert 'AerixPerfTuner.rememberContext' in runner

# ── 4. While playing: game-active flag + dynamic resolution ───────────────────────────────────
assert activity.count('AerixPerfTuner.setGameActive(true)') == 1
assert activity.count('AerixPerfTuner.setGameActive(false)') == 1
assert 'startAdaptiveResolution' in activity and 'stopAdaptiveResolution' in activity
assert 'launcherGLView.refreshSize()' in activity, \
    'a resolution step must re-layout the game surface live'
assert 'putInt("resolutionRatio"' in activity
assert 'mPerfResHandler.postDelayed(this, 2000L)' in activity

# ── 5. The curated performance mod pack ───────────────────────────────────────────────────────
for slug in ('ferrite-core', 'modernfix', 'cull-leaves', 'moreculling', 'krypton',
             'memoryleakfix', 'noisium'):
    assert f'"{slug}"' in installer, 'the pack must list ' + slug
assert 'fun ensurePerfPack' in installer and 'fun installPerfPackNow' in installer
assert 'ensurePerfPack(modsDir, mcVer)' in installer, 'the repair pass must tend the pack'
assert 'modPackEnabled' in installer

# ── 6. The install queue stands aside while the game is on screen ─────────────────────────────
assert 'AerixPerfTuner.backgroundPaused()' in queue
assert 'kotlinx.coroutines.delay' in queue

# ── 7. The Performance tab is reachable and writes through the tuner ──────────────────────────
assert 'TAB_PERFORMANCE' in nav and 'TAB_PERFORMANCE' in settings
assert 'PerformanceTabContent(activity)' in settings
assert 'R.drawable.ic_px_speed' in settings
for phrase in ('Performance profile', 'Android game mode', 'Big-core scheduling',
               'Sustained GPU clocks', 'Fastest display refresh', 'FPS limit',
               'Pacing · VSync', 'Dynamic resolution vs FPS target',
               'JVM garbage collection tier', 'Thermal guard', 'Shader-cache warmup',
               'Pause installs while playing', 'Performance mod pack'):
    assert phrase in screen, 'the menu is missing: ' + phrase
assert 'AerixPerfTuner.applyProfile' in screen and 'AerixPerfTuner.applyAutoPreset' in screen
assert 'AerixPerfTuner.setFpsLimit' in screen and 'AerixPerfTuner.setPacing' in screen
assert 'AerixPerfTuner.degradeForHeat' in screen and 'installPerfPackNow' in screen

# ── 8. The booster deck gained the frametime sparkline (real histogram) ───────────────────────
assert 'FrameTimeGraph(' in booster and 'timingHistogram()' in booster
assert 'NativeFrameCounter.setTimingEnabled(true)' in booster
assert 'aerix_booster_graph_frametime' in read(RES / 'values/aerix_strings.xml')

# ── 9. Profiles really merge into the game's options.txt ──────────────────────────────────────
assert 'fun profile(name: String)' in perf_settings
assert '"Cool Down"' in perf_settings
assert 'fun applyAtLaunch(gameDir: File, mcVersion: String)' in perf_settings

print('Performance stack wiring smoke test passed')
