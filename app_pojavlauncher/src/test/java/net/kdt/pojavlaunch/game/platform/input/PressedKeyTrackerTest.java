package net.kdt.pojavlaunch.game.platform.input;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The tracker is the safety net for lost key releases: a key the game was told
 * is down must stay visible here until its release is sent, and must be
 * drainable (with all other held keys) when the window loses focus.
 */
public class PressedKeyTrackerTest {
    private static final int W = 51; // android KEYCODE_W
    private static final int A = 29; // android KEYCODE_A
    private static final int SPACE = 62;

    private final PressedKeyTracker tracker = new PressedKeyTracker();

    @Test public void quickTapDownUpLeavesNothingHeld() {
        tracker.onKeyEvent(W, true);
        assertTrue(tracker.isPressed(W));
        tracker.onKeyEvent(W, false);
        assertFalse(tracker.isPressed(W));
        assertTrue(tracker.isEmpty());
    }

    @Test public void releaseWithoutPressIsHarmless() {
        tracker.onKeyEvent(W, false);
        assertTrue(tracker.isEmpty());
        assertEquals(0, tracker.drainAll().length);
    }

    @Test public void duplicateDownIsTrackedOnce() {
        // Overlapping sources (touch button + physical key, latch + tap) can
        // each send their own down; the key is still just one held key.
        tracker.onKeyEvent(W, true);
        tracker.onKeyEvent(W, true);
        assertArrayEquals(new int[]{W}, tracker.snapshot());
        tracker.onKeyEvent(W, false);
        assertTrue(tracker.isEmpty());
    }

    @Test public void drainAllReturnsEveryHeldKeyOnceAndClears() {
        tracker.onKeyEvent(W, true);
        tracker.onKeyEvent(A, true);
        tracker.onKeyEvent(SPACE, true);
        tracker.onKeyEvent(A, false);
        assertArrayEquals(new int[]{W, SPACE}, tracker.drainAll());
        assertTrue(tracker.isEmpty());
        // A release sent by the drain itself must not resurrect anything.
        tracker.onKeyEvent(W, false);
        assertTrue(tracker.isEmpty());
    }

    @Test public void drainAllOnEmptyTrackerReturnsEmpty() {
        assertEquals(0, tracker.drainAll().length);
    }

    @Test public void snapshotDoesNotClear() {
        tracker.onKeyEvent(W, true);
        assertArrayEquals(new int[]{W}, tracker.snapshot());
        assertTrue(tracker.isPressed(W));
        assertArrayEquals(new int[]{W}, tracker.snapshot());
    }
}
