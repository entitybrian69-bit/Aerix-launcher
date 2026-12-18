#!/usr/bin/env python3
"""Guard the stuck-key fix: a key told to the game as down must always be releasable.

Reported as: tap W once, release, and the character keeps moving - randomly,
with different keys, worst on quick presses. The release was being lost in
several independent places; each path below is one of them.
"""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
main = root / "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch"

tracker = (main / "game/platform/input/PressedKeyTracker.java").read_text()
platform = (main / "game/platform/Platform.java").read_text()
game_view = (main / "game/GameView.java").read_text()
game_activity = (main / "game/GameActivity.java").read_text()
glfw_backend = (main / "game/platform/backend/GLFWBackend.java").read_text()
sdl_backend = (main / "game/platform/backend/SDLBackend.java").read_text()
awt_backend = (main / "game/platform/backend/AWTBackend.java").read_text()
dummy_backend = (main / "game/platform/backend/DummyBackend.java").read_text()
button = (main / "customcontrols/buttons/ControlButton.java").read_text()
sub_button = (main / "customcontrols/buttons/ControlSubButton.java").read_text()
joystick = (main / "customcontrols/buttons/ControlJoystick.java").read_text()
iface = (main / "customcontrols/buttons/ControlInterface.java").read_text()
layout = (main / "customcontrols/ControlLayout.java").read_text()

# Every backend mirrors the key states it forwards to the game into the tracker.
for name, backend in [("GLFW", glfw_backend), ("SDL", sdl_backend),
                      ("AWT", awt_backend), ("Dummy", dummy_backend)]:
    assert "pressedKeyTracker().onKeyEvent" in backend, f"{name} backend does not track pressed keys"

# The tracker is a pure set mirror: down adds, up removes, drain clears.
assert "pressedKeys.add(keyCode)" in tracker and "pressedKeys.remove(keyCode)" in tracker
assert "pressedKeys.clear()" in tracker

# Platform can force-release everything the game still has down.
assert "public static void releaseAllPressedKeys()" in platform
assert "PRESSED_KEYS.drainAll()" in platform
assert "public static boolean isKeyPressed(int keyCode)" in platform

def section(text, start, end):
    return text.split(start, 1)[1].split(end, 1)[0]

# Physical keyboard path: only DOWN repeats are filtered, and a cancelled
# ACTION_UP is no longer dropped (it was stranding the matching DOWN).
assert "action == KeyEvent.ACTION_DOWN && event.getRepeatCount() != 0" in game_view
process = section(game_view, "public boolean processKeyEvent", "Called when the size")
assert "(event.getFlags() & KeyEvent.FLAG_CANCELED) != 0) return true" not in process
assert "PLATFORM.sendKeyEvent(eventKeycode" in process
# ...and a soft-keyboard-flagged up for a held key still reaches the game.
assert "releaseOfHeldKey" in process and "Platform.isKeyPressed(eventKeycode)" in process

# Focus loss / detach / pause release everything still held, because the
# physical up may never be delivered there.
focus = section(game_view, "public void onWindowFocusChanged", "restoreVirtualCursorIfTouch")
assert "Platform.releaseAllPressedKeys()" in focus
detach = section(game_view, "protected void onDetachedFromWindow", "SurfaceReadyListener")
assert "Platform.releaseAllPressedKeys()" in detach
pause = section(game_activity, "protected void onPause()", "protected void onStart()")
assert "Platform.releaseAllPressedKeys()" in pause

# A modal/editor swallowing keys must not swallow the release of a held key.
rescue = section(game_activity, "public boolean dispatchKeyEvent", "mRecorder != null && mRecorder.isPanelOpen()")
assert "Platform.isKeyPressed(event.getKeyCode())" in rescue
assert "launcherGLView.processKeyEvent(event)" in rescue
assert "KEYCODE_BACK" in rescue  # BACK keeps its modal meaning

# GLFW releases are sent twice: the native double-buffered queue can lose a
# push that straddles its flip, and a duplicate release is a no-op in GLFW.
assert "GLFW.sendRawKeyEvent(key, state, mods, (char) 0);" in glfw_backend
assert glfw_backend.count("sendRawKeyEvent") >= 2

# On-screen buttons: pressed state is tracked, second fingers neither re-press
# nor release the owning finger, and hide/detach release a held press.
assert "mKeysSentDown = isDown" in button
assert "mActivePointerId" in button
assert "public void releaseHeldKeys()" in button
assert "releaseHeldKeys()" in section(button, "protected void onDetachedFromWindow()", "private void sendSpecialKey")
assert "if (!isVisible && mProperties != null && !mProperties.isToggle) releaseHeldKeys();" in button
assert "if (!isVisible && mProperties != null && !mProperties.isToggle) releaseHeldKeys();" in sub_button

# The joystick library has no ACTION_CANCEL handling: cancel/up/hide/detach all
# release the current direction and the forward lock through one funnel.
assert "public void releaseHeldKeys()" in joystick
assert "action == MotionEvent.ACTION_CANCEL" in joystick
assert "mForwardLockDown = isLocked" in joystick

# Removing/reloading a layout releases controls before they disappear.
assert "default void releaseHeldKeys() {}" in iface
assert "button.releaseHeldKeys();" in layout

print("Stuck-key release guards passed")
