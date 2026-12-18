#!/usr/bin/env python3
"""Verify that the key-release policy is wired through every launcher input boundary."""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch"
game_view = (JAVA / "game/GameView.java").read_text()
activity = (JAVA / "game/GameActivity.java").read_text()
callbacks = (JAVA / "CallbackBridge.java").read_text()

problems = []


def check(condition, message):
    if not condition:
        problems.append(message)


def method(source, signature):
    start = source.index(signature)
    end = source.index("\n    }", start)
    return source[start:end]


process = method(game_view, "public boolean processKeyEvent(KeyEvent event)")
check("mKeyboardInputState.shouldDispatch(action, event.getRepeatCount())" in process,
      "the repeat policy must be applied to Android key events")
check("if(event.getRepeatCount() != 0) return true;" not in process,
      "a vendor repeat count must not discard key-up events")
check("FLAG_CANCELED) != 0) return true" not in process,
      "a cancelled key-up must not be discarded")
check("boolean releasesHeldKey = action == KeyEvent.ACTION_UP" in process
      and "mKeyboardInputState.isHeld(eventKeycode)" in process,
      "tracked releases must be identified before source-specific routing")
check(process.count("if(!releasesHeldKey") >= 3,
      "soft-keyboard, mouse and gamepad rerouting must not steal a tracked physical release")
check("mKeyboardInputState.onEventDispatched(eventKeycode, action, accepted)" in process,
      "only successfully delivered presses and releases may change tracked state")

release = method(game_view, "public void releaseHeldKeys()")
check("CallbackBridge.clearModifiers()" in release, "focus cleanup must clear the held chord")
check("PLATFORM.sendKeyEvent(keyCode, false, 0)" in release,
      "focus cleanup must send a real release to the game backend")
check("KeyEvent.ACTION_UP, accepted" in release,
      "a rejected cleanup release must remain tracked for retry")

focus = method(game_view, "public void onWindowFocusChanged(boolean hasWindowFocus)")
check("releaseHeldKeys();" in focus, "window focus loss must release held physical keys")
detached = method(game_view, "protected void onDetachedFromWindow()")
check("releaseHeldKeys();" in detached and "releaseSurfaceTee();" in detached,
      "view teardown must preserve both keyboard and recorder cleanup")

pause = method(activity, "protected void onPause()")
check("launcherGLView.releaseHeldKeys();" in pause, "activity pause must release held keys")
check("private boolean isGameInputBlocked()" in activity,
      "overlay input ownership must be identified")
dispatch = method(activity, "public boolean dispatchKeyEvent(KeyEvent event)")
check("isGameInputBlocked()) launcherGLView.releaseHeldKeys();" in dispatch,
      "an overlay must not swallow the release of a key held by the game")

clear = method(callbacks, "public static void clearModifiers()")
for modifier in ("holdingAlt", "holdingCapslock", "holdingCtrl", "holdingNumlock", "holdingShift"):
    check(f"{modifier} = false;" in clear, f"focus cleanup must clear {modifier}")

if problems:
    print("Keyboard release wiring check: FAILED")
    for problem in problems:
        print("  -", problem)
    sys.exit(1)

print("Keyboard release wiring check passed")
