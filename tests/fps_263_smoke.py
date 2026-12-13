#!/usr/bin/env python3
"""Wiring checks for "the launcher's built-in FPS counter does not work in 26.3".

26.3 presents frames through a path the GLFW swap hook never sees (SDL / swapchain presentation),
so the native frame counter sits at zero while the game runs fine. Two connections were missing:
the telemetry that carries the game's own FPS was never switched on by the readout the player
actually flips, and the pill declared the counter "stalled" without ever asking the game.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app_pojavlauncher/src/main/java/net/kdt/pojavlaunch'


def read(path):
    return path.read_text(encoding='utf-8')


# 1. The built-in readout's own switch must feed the telemetry gate.
#
# GameActivity shows the pill on an Aerix Client instance when `AerixClientStore.fpsOverlayEnabled`
# is on, but the 26.3 telemetry clause only consulted `show_fps` (default off), so the file the FPS
# is read from was never written - the pill sat at "-- FPS" on 26.3 no matter what was enabled.
overlay = read(JAVA / 'aerix/client/AerixClientOverlayView.kt')
gate = overlay.split('val needsTelemetry =')[1].split('|| AerixClientStore.coordsHudEnabled')[0]
assert 'AerixClientStore.fpsOverlayEnabled' in gate, \
    'the 26.3 telemetry clause must be fed by fpsOverlayEnabled - that is the switch that shows the built-in readout'
assert 'LauncherPreferences.PREF_SHOW_FPS' in gate, \
    'the launcher-side show_fps preference keeps feeding the gate too'

# The pill's visibility for client instances is the fpsOverlayEnabled switch (guard the pairing).
game = read(JAVA / 'game/GameActivity.java')
visibility = game.split('private boolean updateFpsViewVisibility(boolean askOnly, boolean requireMenuHidden)')[1].split('    }')[0]
assert 'getFpsOverlayEnabled()' in visibility, \
    'the pill on an Aerix Client instance follows fpsOverlayEnabled, and so must its data source'

# 2. A frame counter that exists but never advances must fall back to the game's own FPS.
fps = read(JAVA / 'game/FpsView.java')
poll = fps.split('private final Runnable poll =')[1].split('    };')[0]
# Both the "no counter" path and the "counter not advancing" path ask the game now.
assert poll.count('ClientFpsProbe.read()') >= 2, \
    'both the missing-counter path and the stalled-counter path must consult the game\'s own FPS'
stalled = poll.split('has not advanced since the last poll')[1]
assert 'ClientFpsProbe.read()' in stalled.split('fps_overlay_stalled')[0], \
    'the stalled path must try the telemetry before declaring the counter stalled'
assert 'frameSource = "client mod"' in stalled, \
    'and must mark the readout as coming from the client mod, not the frame counter'

print('26.3 FPS counter wiring smoke test passed')
