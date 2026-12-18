package net.kdt.pojavlaunch.game.platform.backend;

import android.view.Surface;


/**
 * Null (dummy) Platform implementation. Use when none of other platforms are available
 */
public class DummyBackend implements PlatformBackend {

    @Override
    public void surfaceCreated(Surface surface) {

    }

    @Override
    public void surfaceUpdated() {

    }

    @Override
    public void surfaceDestroyed() {

    }

    @Override
    public void sendMousePosition(double x, double y, boolean relative) {

    }

    @Override
    public void sendMouseEvent(int button, int state, int mods, double x, double y, boolean relative) {

    }

    @Override
    public boolean sendKeyEvent(int key, int state, int mods, char codepoint) {
        // Mirror into the tracker like the real backends: keys pressed before a
        // real backend exists are still released (through the then-current
        // backend) when one is swapped in.
        net.kdt.pojavlaunch.game.platform.Platform.pressedKeyTracker().onKeyEvent(key, state != 0);
        return true;
    }

    @Override
    public boolean sendKeyEvent(int key, int state, int mods) {
        return sendKeyEvent(key, state, mods, (char) 0);
    }

    @Override
    public boolean sendKeyEvent(int key, boolean state, int mods) {
        return sendKeyEvent(key, state ? 1 : 0, mods, (char) 0);
    }

    @Override
    public void sendScrollEvent(double x, double y) {

    }

    @Override
    public void sendBulkUnicodeEvent(String text, int mods) {

    }

    @Override
    public String backendName() {
        return "You must not see this!";
    }

    @Override
    public void setHovered(boolean hovered) {

    }

    @Override
    public void setVisible(boolean visible) {

    }
}
