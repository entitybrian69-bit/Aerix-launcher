package net.kdt.pojavlaunch.game;

import android.app.Activity;
import android.view.InputDevice;
import android.view.KeyEvent;

import net.kdt.pojavlaunch.CallbackBridge;
import net.kdt.pojavlaunch.game.platform.Platform;
import net.kdt.pojavlaunch.game.platform.backend.DummyBackend;
import net.kdt.pojavlaunch.game.platform.backend.PlatformBackend;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.Implementation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class,
        shadows = GameViewKeyEventTest.ShadowCallbackBridge.class)
public class GameViewKeyEventTest {
    /** Keep the real modifier methods, but do not load Android-only JNI on the JVM. */
    @Implements(CallbackBridge.class)
    public static class ShadowCallbackBridge {
        @Implementation protected static void __staticInitializer__() { }
    }

    private static class RecordingBackend extends DummyBackend {
        final List<String> events = new ArrayList<>();

        @Override public boolean sendKeyEvent(int key, int state, int mods, char codepoint) {
            events.add((state == 0 ? "up:" : "down:") + key);
            return true;
        }

        @Override public boolean sendKeyEvent(int key, boolean down, int mods) {
            events.add((down ? "down:" : "up:") + key);
            return true;
        }
    }

    private final RecordingBackend backend = new RecordingBackend();
    private PlatformBackend previousBackend;
    private GameView view;

    @Before public void setUp() {
        previousBackend = Platform.PLATFORM;
        Platform.PLATFORM = backend;
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new GameView(activity);
    }

    @After public void tearDown() {
        Platform.PLATFORM = previousBackend;
        CallbackBridge.clearModifiers();
    }

    private static KeyEvent key(int action, int keyCode, int repeatCount, int flags) {
        return new KeyEvent(0L, 0L, action, keyCode, repeatCount, 0, 0, 0, flags,
                InputDevice.SOURCE_KEYBOARD);
    }

    @Test public void cancelledReleaseIsForwarded() {
        assertTrue(view.processKeyEvent(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_W, 0, 0)));
        assertTrue(view.processKeyEvent(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_W, 0,
                KeyEvent.FLAG_CANCELED)));

        assertEquals(Arrays.asList("down:" + KeyEvent.KEYCODE_W, "up:" + KeyEvent.KEYCODE_W),
                backend.events);
    }

    @Test public void trackedReleaseIgnoresConflictingSoftKeyboardFlag() {
        view.processKeyEvent(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_W, 0, 0));
        view.processKeyEvent(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_W, 0,
                KeyEvent.FLAG_CANCELED | KeyEvent.FLAG_SOFT_KEYBOARD));

        assertEquals(Arrays.asList("down:" + KeyEvent.KEYCODE_W, "up:" + KeyEvent.KEYCODE_W),
                backend.events);
    }

    @Test public void releaseBypassesRepeatFilterButRepeatedPressDoesNot() {
        view.processKeyEvent(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_W, 0, 0));
        view.processKeyEvent(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_W, 1, 0));
        view.processKeyEvent(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_W, 7,
                KeyEvent.FLAG_CANCELED));

        assertEquals(Arrays.asList("down:" + KeyEvent.KEYCODE_W, "up:" + KeyEvent.KEYCODE_W),
                backend.events);
    }

    @Test public void rapidAlternatingKeysNeverLoseTheirReleases() {
        int[] keys = {KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S,
                KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_SPACE};
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            int keyCode = keys[i % keys.length];
            int flags = i % 2 == 0 ? KeyEvent.FLAG_CANCELED : 0;
            view.processKeyEvent(key(KeyEvent.ACTION_DOWN, keyCode, 0, 0));
            view.processKeyEvent(key(KeyEvent.ACTION_UP, keyCode, i % 3, flags));
            expected.add("down:" + keyCode);
            expected.add("up:" + keyCode);
        }

        assertEquals(expected, backend.events);

        backend.events.clear();
        view.onWindowFocusChanged(false);
        assertTrue("a completed tap must not leave a key held", backend.events.isEmpty());
    }

    @Test public void focusLossReleasesEveryHeldKeyOnlyOnce() {
        view.processKeyEvent(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_W, 0, 0));
        view.processKeyEvent(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0, 0));
        backend.events.clear();

        view.onWindowFocusChanged(false);
        view.onWindowFocusChanged(false);

        assertEquals(Arrays.asList("up:" + KeyEvent.KEYCODE_A, "up:" + KeyEvent.KEYCODE_W),
                backend.events);
    }
}
