package net.kdt.pojavlaunch.game.platform.input;

import java.util.LinkedHashSet;

/**
 * Bookkeeping for every key state actually sent to the running game.
 *
 * <p>Every backend ({@code GLFWBackend}, {@code SDLBackend}, {@code AWTBackend},
 * {@code DummyBackend}) mirrors its {@code sendKeyEvent} calls here, whatever the
 * source of the press was: a physical keyboard, an on-screen control button or
 * joystick, a gamepad mapping, or a synthetic tap from a launcher panel.
 *
 * <p>The tracker forwards nothing and suppresses nothing - the event stream to
 * the game is exactly what it was before. It exists so a lost release can be
 * repaired instead of sticking for the rest of the session:
 * <ul>
 *   <li>{@link net.kdt.pojavlaunch.game.GameView} can let an {@code ACTION_UP}
 *       through even when a filter (soft keyboard, cancelled sequence, ...)
 *       would otherwise swallow it, as long as the game still has the key down;</li>
 *   <li>{@code GameActivity} can rescue an {@code ACTION_UP} that arrives while a
 *       modal, the recorder panel or the control editor owns the keys;</li>
 *   <li>{@code Platform.releaseAllPressedKeys()} can send a release for every
 *       key the game still believes is held when the window loses focus, the
 *       activity pauses, or the view is detached - the situations in which
 *       Android may simply never deliver the physical {@code ACTION_UP}.</li>
 * </ul>
 *
 * <p>Pure Java (no Android types) so the set logic is unit-testable on a plain
 * JVM. All methods are synchronized: key events mostly arrive on the UI thread,
 * but gamepad callbacks and delayed taps are not guaranteed to.
 */
public final class PressedKeyTracker {
    private final LinkedHashSet<Integer> pressedKeys = new LinkedHashSet<>();

    /** Mirror one key event that was sent to the game. */
    public synchronized void onKeyEvent(int keyCode, boolean isDown) {
        if (isDown) {
            pressedKeys.add(keyCode);
        } else {
            pressedKeys.remove(keyCode);
        }
    }

    public synchronized boolean isPressed(int keyCode) {
        return pressedKeys.contains(keyCode);
    }

    public synchronized boolean isEmpty() {
        return pressedKeys.isEmpty();
    }

    /** A copy of the currently pressed keys, oldest press first. */
    public synchronized int[] snapshot() {
        int[] result = new int[pressedKeys.size()];
        int i = 0;
        for (Integer key : pressedKeys) {
            result[i++] = key;
        }
        return result;
    }

    /**
     * Return every currently pressed key and forget them all. The caller is
     * expected to send a release for each returned key; if it does so through a
     * backend, the resulting {@link #onKeyEvent} calls find an already-empty
     * slot and change nothing.
     */
    public synchronized int[] drainAll() {
        int[] result = snapshot();
        pressedKeys.clear();
        return result;
    }
}
