package net.kdt.pojavlaunch.game;

import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tracks physical keys whose press reached the game and decides which Android events to forward.
 *
 * Repeat filtering is only valid for presses. A release must always be forwarded, including a
 * cancelled release or one with a non-zero repeat count reported by a vendor keyboard driver;
 * dropping either can leave the game polling a key as held forever.
 */
final class KeyboardInputState {
    private final Set<Integer> mHeldKeys = new HashSet<>();

    boolean shouldDispatch(int action, int repeatCount) {
        if (action == KeyEvent.ACTION_UP) return true;
        return action == KeyEvent.ACTION_DOWN && repeatCount == 0;
    }

    boolean isHeld(int keyCode) {
        return mHeldKeys.contains(keyCode);
    }

    void onEventDispatched(int keyCode, int action, boolean accepted) {
        if (!accepted) return;
        if (action == KeyEvent.ACTION_DOWN) {
            mHeldKeys.add(keyCode);
        } else if (action == KeyEvent.ACTION_UP) {
            mHeldKeys.remove(keyCode);
        }
    }

    /** A sorted snapshot keeps focus-loss releases deterministic and safe to iterate. */
    int[] getHeldKeys() {
        List<Integer> keys = new ArrayList<>(mHeldKeys);
        Collections.sort(keys);
        int[] result = new int[keys.size()];
        for (int i = 0; i < keys.size(); i++) result[i] = keys.get(i);
        return result;
    }
}
