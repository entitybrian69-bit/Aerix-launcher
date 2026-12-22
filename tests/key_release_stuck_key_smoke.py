#!/usr/bin/env python3
"""A key that goes down must always get its release to the game.

The complaint: pressing a key (W, for example) once and releasing it sometimes leaves the
key registered as held - the character keeps walking on its own. It happens randomly,
with different keys, especially when pressing quickly. That is a key-release detection
problem, and the release can be lost in three places, each checked here:

1. **The filter itself.** `processKeyEvent` used to throw away every `ACTION_UP` carrying
   `FLAG_CANCELED` (and used to gate its repeat filter on nothing, so a device reporting a
   repeat count on the release half of a quick press swallowed it too). A canceled release
   is still a release: Android marks one when the window loses focus, the input method or
   keyboard layout switches, or a popup takes over mid-press.
2. **Redirection.** A press that reached the game as a key must have its release reach the
   game as a key even when the release half of the pair is rerouted (soft-keyboard flag,
   gamepad detection).
3. **Swallowing.** The recorder panel, the pause menu, the client modal and the controls
   editor consume key events of their own; a press that arrived before the modal opened
   would otherwise never be released. Losing window focus cancels held keys outright, so
   the game's held-key ledger is flushed there too.
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch"

game_view = (JAVA / "game/GameView.java").read_text()
activity = (JAVA / "game/GameActivity.java").read_text()

problems = []


def check(condition, message):
    if not condition:
        problems.append(message)


# ── 1. The filter never drops a release ────────────────────────────────────────────────────────
check("(event.getFlags() & KeyEvent.FLAG_CANCELED)" not in game_view,
      "processKeyEvent must not drop ACTION_UP events carrying FLAG_CANCELED: a canceled "
      "release is still a release, and discarding it is exactly what left keys pressed "
      "in-game after the player let go")
check("action == KeyEvent.ACTION_DOWN && event.getRepeatCount() != 0" in game_view,
      "the repeat filter must be gated on ACTION_DOWN; repeats only exist on the press "
      "half, and filtering on nothing lets a device that reports a repeat count on "
      "ACTION_UP swallow the release of a quick tap")
check("event.getRepeatCount() != 0\n                && mHeldGameKeys.get(eventKeycode, false)" in game_view,
      "a repeat for a key the ledger does not have is a press the game missed (flushed "
      "on focus loss while the finger stayed down) and must fall through to re-press it")

# ── 2. The held-key ledger ────────────────────────────────────────────────────────────────────
check("SparseBooleanArray mHeldGameKeys" in game_view,
      "the launcher must remember which keys the game still believes are down, or there "
      "is nothing to release a lost ACTION_UP with")
check("noteGameKeyDown(eventKeycode)" in game_view,
      "a forwarded ACTION_DOWN must enter the ledger")
check("mHeldGameKeys.delete(eventKeycode)" in game_view,
      "a forwarded ACTION_UP must leave the ledger")
check("public void releaseHeldKey(int keyCode)" in game_view,
      "a public release entry point is needed by the paths that swallow events")
check("public void releaseAllHeldKeys()" in game_view,
      "a bulk release entry point is needed for window focus loss")

# The final send is what tracks: down records, up clears.
send_block = game_view[game_view.index("if(PLATFORM.sendKeyEvent(eventKeycode"): ]
send_block = send_block[:send_block.index("return (event.getFlags()")]
check("noteGameKeyDown(eventKeycode)" in send_block and "mHeldGameKeys.delete(eventKeycode)" in send_block,
      "the ledger must be maintained where the key actually reaches the game")

# ── 3. Redirects release before they reroute ──────────────────────────────────────────────────
soft_block = game_view[game_view.index("FLAG_SOFT_KEYBOARD) == KeyEvent.FLAG_SOFT_KEYBOARD"):]
soft_block = soft_block[:soft_block.index("Sometimes, key events may come from the mouse")]
check("releaseHeldKey(eventKeycode)" in soft_block,
      "a release rerouted to the soft keyboard must still be forwarded to the game if the "
      "press went to the game")
gamepad_block = game_view[game_view.index("if(Gamepad.isGamepadEvent(event))"):]
gamepad_block = gamepad_block[:gamepad_block.index("CallbackBridge.setModifiers(event)")]
check("releaseHeldKey(eventKeycode)" in gamepad_block,
      "a release rerouted to the gamepad handler must still be forwarded to the game if "
      "the press went to the game")

# ── 4. Window focus loss flushes the ledger ───────────────────────────────────────────────────
focus_block = game_view[game_view.index("public void onWindowFocusChanged"):]
focus_block = focus_block[:focus_block.index("The touch event for both grabbed")]
check("releaseAllHeldKeys()" in focus_block and "else" in focus_block,
      "losing window focus cancels every held key on Android; the game must be told to "
      "release them there or the key stays pressed after the soft keyboard, a dialog or a "
      "layout switch")

# ── 5. The modal branches in dispatchKeyEvent release before they swallow ─────────────────────
dispatch_block = activity[activity.index("public boolean dispatchKeyEvent"):]
dispatch_block = dispatch_block[:dispatch_block.index("public static void switchKeyboardState")]
swallow_branches = dispatch_block.count("releaseHeldGameKey(event);")
check(swallow_branches >= 4,
      "the recorder panel, pause menu, client modal and controls editor all consume key "
      "events; each must release a key the game still holds before swallowing the "
      "ACTION_UP (found %d of 4 call sites)" % swallow_branches)
check("private void releaseHeldGameKey(KeyEvent event)" in activity,
      "the shared helper that forwards the swallowed release must exist")
helper = activity[activity.index("private void releaseHeldGameKey"):]
helper = helper[:helper.index("public static void switchKeyboardState")]
check("event.getAction() == KeyEvent.ACTION_UP" in helper
      and "launcherGLView.releaseHeldKey(event.getKeyCode())" in helper,
      "the helper must forward only ACTION_UP, for the key of the event being swallowed")

if problems:
    print("key release / stuck-key check: FAILED")
    for problem in problems:
        print("  -", problem)
    sys.exit(1)

print("key release / stuck-key check: canceled releases reach the game, the held-key ledger "
      "flushes on focus loss, and every swallowing branch releases first")
