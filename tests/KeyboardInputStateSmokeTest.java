package net.kdt.pojavlaunch.game;

import android.view.KeyEvent;

import java.util.Arrays;

public class KeyboardInputStateSmokeTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        KeyboardInputState state = new KeyboardInputState();
        check(state.shouldDispatch(KeyEvent.ACTION_DOWN, 0), "initial press");
        check(!state.shouldDispatch(KeyEvent.ACTION_DOWN, 1), "repeated press is suppressed");
        check(!state.shouldDispatch(KeyEvent.ACTION_MULTIPLE, 0), "multiple action is suppressed");
        check(state.shouldDispatch(KeyEvent.ACTION_UP, 0), "ordinary release");
        check(state.shouldDispatch(KeyEvent.ACTION_UP, 99),
                "vendor repeat metadata must not suppress a release");

        state.onEventDispatched(51, KeyEvent.ACTION_DOWN, true); // W
        check(state.isHeld(51), "an accepted press is held");
        state.onEventDispatched(29, KeyEvent.ACTION_DOWN, true); // A
        state.onEventDispatched(51, KeyEvent.ACTION_DOWN, true); // duplicate press
        check(Arrays.equals(state.getHeldKeys(), new int[]{29, 51}),
                "held keys are unique and deterministic");
        state.onEventDispatched(51, KeyEvent.ACTION_UP, false);
        check(Arrays.equals(state.getHeldKeys(), new int[]{29, 51}),
                "a rejected release remains pending for retry");
        state.onEventDispatched(51, KeyEvent.ACTION_UP, true);
        check(!state.isHeld(51), "an accepted release clears the key");
        state.onEventDispatched(29, KeyEvent.ACTION_UP, true);
        check(state.getHeldKeys().length == 0, "accepted releases clear held state");

        state.onEventDispatched(32, KeyEvent.ACTION_DOWN, false);
        check(state.getHeldKeys().length == 0, "an unsupported press is not tracked");
        System.out.println("Keyboard release state regression tests passed");
    }
}
