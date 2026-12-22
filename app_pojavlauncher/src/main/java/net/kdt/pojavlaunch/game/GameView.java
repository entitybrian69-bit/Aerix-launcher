package net.kdt.pojavlaunch.game;

import static net.kdt.pojavlaunch.CallbackBridge.windowRate;
import static net.kdt.pojavlaunch.game.GameActivity.touchCharInput;
import static net.kdt.pojavlaunch.utils.MCOptionUtils.getMcScale;
import static net.kdt.pojavlaunch.CallbackBridge.sendMouseButton;
import static net.kdt.pojavlaunch.CallbackBridge.windowHeight;
import static net.kdt.pojavlaunch.CallbackBridge.windowWidth;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.util.AttributeSet;
import android.util.Log;
import android.util.SparseBooleanArray;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.RequiresApi;

import net.kdt.pojavlaunch.CallbackBridge;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.customcontrols.ControlLayout;
import net.kdt.pojavlaunch.customcontrols.gamepad.Gamepad;
import net.kdt.pojavlaunch.customcontrols.mouse.AndroidPointerCapture;
import net.kdt.pojavlaunch.game.platform.input.PlatformGrabListener;
import net.kdt.pojavlaunch.game.platform.Platform;

import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.render.SurfaceProvider;
import net.kdt.pojavlaunch.render.SurfaceViewSurfaceProvider;
import net.kdt.pojavlaunch.render.TextureViewSurfaceProvider;
import net.kdt.pojavlaunch.utils.MCOptionUtils;

import net.kdt.pojavlaunch.R;
import git.artdeell.mojoexec.MojoExec;

import static net.kdt.pojavlaunch.game.platform.Platform.PLATFORM;

import java.util.Objects;

/**
 * Class dealing with showing minecraft surface and taking inputs to dispatch them to minecraft
 */
public class GameView extends FrameLayout implements PlatformGrabListener, SurfaceProvider.SurfaceCallback {

    /* Sensitivity, adjusted according to screen size */
    private final double mSensitivityFactor = (1.4 * (1080f/ Tools.getDisplayMetrics((Activity) getContext()).heightPixels));

    private final SurfaceProvider mSurfaceProvider = LauncherPreferences.PREF_USE_ALTERNATE_SURFACE ? new SurfaceViewSurfaceProvider() : new TextureViewSurfaceProvider();
    private boolean mRefreshOnly = true;
    /* Surface ready listener, used by the activity to launch minecraft */
    SurfaceReadyListener mSurfaceReadyListener = null;
    final Object mSurfaceReadyListenerLock = new Object();
    /* View holding the surface, either a SurfaceView or a TextureView */
    View mSurface;
    GameCursorView mCursorView;
    private Surface mDisplaySurface;
    private net.kdt.pojavlaunch.recording.RecordingSurfaceTee mSurfaceTee;
    private Surface mPendingCleanEncoderSurface;
    private int mPendingCleanEncoderWidth;
    private int mPendingCleanEncoderHeight;
    private int mPendingCleanEncoderFps;

    private final InGameEventProcessor mIngameProcessor = new InGameEventProcessor(this, mSensitivityFactor);
    private final InGUIEventProcessor mInGUIProcessor = new InGUIEventProcessor(this);
    private TouchEventProcessor mCurrentTouchProcessor = mInGUIProcessor;
    private AndroidPointerCapture mPointerCapture;
    /** Last value handed to the cursor view, so this is not a per-event invalidation. */
    private boolean mHardwarePointerNoted;
    private boolean mLastGrabState = false;
    /**
     * Android keycodes the game has been told are down and has not yet been told are up.
     * Every key whose press we forward must get its release forwarded too: a release that
     * is filtered, redirected or swallowed by a menu leaves the game holding the key -
     * the character keeps walking after the finger is off the key. UI thread only.
     */
    private final SparseBooleanArray mHeldGameKeys = new SparseBooleanArray();
    double cursorRatioX = 0;
    double cursorRatioY = 0;

    public GameView(Context context) {
        this(context, null);
    }

    public GameView(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
        setFocusable(true);
        setFocusableInTouchMode(true);
        Platform.addGrabListener(this);
    }

    // This is required to actually get the CursorView object
    @Override
    public void onFinishInflate(){
        super.onFinishInflate();
        mCursorView = findViewById(R.id.main_cursorview);
        Platform.setCursorImplementor(mCursorView);
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private void setUpPointerCapture() {
        if(mPointerCapture != null) mPointerCapture.detach();
        mPointerCapture = new AndroidPointerCapture(mCursorView, this);
    }

    /** Initialize the view and all its settings
     * @param isAlreadyRunning set to true to tell the view that the game is already running
     *                         (only updates the window without calling the start listener)
     */
    public void start(boolean isAlreadyRunning) {
        if (Tools.isAndroid8OrHigher()) setUpPointerCapture();
        mInGUIProcessor.setAbstractTouchpad(mCursorView);
        mRefreshOnly = isAlreadyRunning;
        mSurface = mSurfaceProvider.create(getContext(), this);
        this.addView(mSurface);
        this.mCursorView.bringToFront();
        this.requestFocus();
    }

    /**
     * Android's button constant to the one the game expects.
     *
     * `getActionButton()` returns [MotionEvent.BUTTON_PRIMARY] (1) for the left button, but the
     * game's backend takes GLFW numbering, where 0 is the left button. The two were being passed
     * straight through, so a left click arrived as button 1 - the right button - and a physical
     * mouse could not perform the most ordinary action in the game.
     */
    private static int glfwButton(int androidButton) {
        switch (androidButton) {
            case MotionEvent.BUTTON_PRIMARY: return 0;
            case MotionEvent.BUTTON_SECONDARY: return 1;
            case MotionEvent.BUTTON_TERTIARY: return 2;
            case MotionEvent.BUTTON_BACK: return 3;
            case MotionEvent.BUTTON_FORWARD: return 4;
            default: return 0;
        }
    }

    /**
     * Tell the cursor view whether a real mouse is present, once.
     *
     * A mouse that only reports hover never moves the launcher's cursor, so the arrow this launcher
     * draws sat at a stale position while the hand moved the real pointer somewhere else. The view
     * stops drawing entirely once it knows a mouse is there; Android's pointer is the only one on
     * screen from then on.
     */
    private void noteHardwarePointer(boolean present) {
        if (mHardwarePointerNoted == present) return;
        mHardwarePointerNoted = present;
        if (mCursorView != null) mCursorView.setHardwarePointer(present);
        // The one line that settles it on a device: whether the launcher ever saw a real pointer,
        // and whether accessibility (which is what makes Android draw one at all) is actually on.
        // "The old mouse still shows" has two causes and only one of them is this code.
        try {
            android.view.accessibility.AccessibilityManager accessibility =
                (android.view.accessibility.AccessibilityManager) getContext()
                    .getSystemService(android.content.Context.ACCESSIBILITY_SERVICE);
            boolean pointerCapable = accessibility != null
                && accessibility.isTouchExplorationEnabled();
            net.kdt.pojavlaunch.Logger.appendToLog(
                "Aerix mouse: " + (present ? "a physical pointer was seen" : "no physical pointer")
                    + "; Android draws a system pointer only when accessibility is on, which is "
                    + (pointerCapable ? "on" : "OFF") + " for this device.\n");
        } catch (Throwable ignored) { }
    }

    private boolean isPhysicalMouseDevice(MotionEvent event) {
        return event.getDevice() != null && !event.getDevice().isVirtual();
    }

    /** Restore Aerix's virtual cursor when touch focus returns after a system popup or overlay. */
    public void restoreVirtualCursorIfTouch() {
        noteHardwarePointer(false);
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) {
            noteHardwarePointer(false);
        } else {
            // Losing window focus (soft keyboard, dialog, notification shade, input-method
            // or layout switch) cancels every key that is down: Android either withholds the
            // ACTION_UP or marks it FLAG_CANCELED. Either way the game would keep the key
            // pressed forever, so release everything we told the game was down.
            releaseAllHeldKeys();
        }
    }

    /**
     * The touch event for both grabbed an non-grabbed mouse state on the touch screen
     * Does not cover the virtual mouse touchpad
     */
    @Override
    @SuppressWarnings("accessibility")
    public boolean onTouchEvent(MotionEvent e) {
        // Kinda need to send this back to the layout
        if(((ControlLayout)getParent()).getModifiable()) return false;
        // Looking for a mouse to handle, won't have an effect if no mouse exists.
        for (int i = 0; i < e.getPointerCount(); i++) {
            int toolType = e.getToolType(i);
            if(toolType == MotionEvent.TOOL_TYPE_MOUSE) {
                if (hasWindowFocus() && isPhysicalMouseDevice(e)) {
                    noteHardwarePointer(true);
                    if(Tools.isAndroid8OrHigher() &&
                            mPointerCapture != null) {
                        mPointerCapture.handleAutomaticCapture();
                        return true;
                    }
                }
            }else if(toolType != MotionEvent.TOOL_TYPE_STYLUS) continue;

            // Mouse found
            // Avoid going through the JNI each time.
            if(Platform.isGrabbing()) return false;
            Platform.cursorX = e.getX(i) / cursorRatioX;
            Platform.cursorY = e.getY(i) / cursorRatioY;
            Platform.sendCursorPosition();
            return true; //mouse event handled successfully
        }
        noteHardwarePointer(false);
        if (mIngameProcessor == null || mInGUIProcessor == null) return true;
        boolean ret = mCurrentTouchProcessor.processTouchEvent(e);
        // Keep cursor on screen if panning with IME inset
        if(LauncherPreferences.PREF_KEYBOARD_AUTOPANNING && GameActivity.mImeHeight > 0){
            int translationY = Tools.getTranslationFromCursorY(
                    (int) (Platform.cursorY * cursorRatioY + 100),
                    getHeight(),
                    GameActivity.mImeHeight,
                    0
            );
            // If the view was force panned (KeyboardPan keycode) apply an animation instead of immediate override
            // This fixes weird jumps when the user moves the cursor first time after pressing that keycode
            if(GameActivity.mForcedPanningHeight != 0) {
                mSurface.animate().setDuration(100).translationY(-translationY).start();
                mCursorView.animate().setDuration(100).translationY(-translationY).start();
                GameActivity.mForcedPanningHeight = 0;
            } else {
                mSurface.setTranslationY(-translationY);
                mCursorView.setTranslationY(-translationY);
            }
        }
        return ret;
    }

    /**
     * The event for mouse/joystick movements
     */
    @SuppressLint("NewApi")
    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        int mouseCursorIndex = -1;

        if(Gamepad.isGamepadEvent(event)){
            if(Platform.getPlatformGamepad() == null)
                Platform.createGenericGamepad(event.getDevice(), mCursorView);
            Platform.getPlatformGamepad().sendMotionEvent(event);
            return true;
        }

        for(int i = 0; i < event.getPointerCount(); i++) {
            if(event.getToolType(i) != MotionEvent.TOOL_TYPE_MOUSE && event.getToolType(i) != MotionEvent.TOOL_TYPE_STYLUS ) continue;
            // Mouse found
            mouseCursorIndex = i;
            break;
        }
        if(mouseCursorIndex == -1) return false; // we cant consoom that, theres no mice!

        // Make sure we grabbed the mouse if necessary
        // Avoid going through the JNI each time.
        updateGrabState(Platform.isGrabbing());

        switch(event.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_MOVE:
                if (hasWindowFocus() && isPhysicalMouseDevice(event)) {
                    noteHardwarePointer(true);
                }
                Platform.cursorX = event.getX(mouseCursorIndex) / cursorRatioX;
                Platform.cursorY = event.getY(mouseCursorIndex) / cursorRatioY;
                Platform.sendCursorPosition();
                return true;
            case MotionEvent.ACTION_HOVER_ENTER:
                if (hasWindowFocus() && isPhysicalMouseDevice(event)) {
                    noteHardwarePointer(true);
                }
                return true;
            case MotionEvent.ACTION_HOVER_EXIT:
                noteHardwarePointer(false);
                return true;
            case MotionEvent.ACTION_SCROLL:
                CallbackBridge.sendScroll(event.getAxisValue(MotionEvent.AXIS_HSCROLL), event.getAxisValue(MotionEvent.AXIS_VSCROLL));
                return true;
            case MotionEvent.ACTION_BUTTON_PRESS:
                sendMouseButton(glfwButton(event.getActionButton()), true);
                return true;
            case MotionEvent.ACTION_BUTTON_RELEASE:
                sendMouseButton(glfwButton(event.getActionButton()), false);
                return true;
            default:
                return false;
        }
    }

    /** Remember that the game was told this key went down. */
    private void noteGameKeyDown(int keyCode) {
        mHeldGameKeys.put(keyCode, true);
    }

    /**
     * Forward a release for {@code keyCode} if the game still believes it is down.
     * Every path that drops or redirects an ACTION_UP calls this first, so a press that
     * reached the game always gets its release reached as well. Safe to call when the
     * key is not tracked - it does nothing.
     */
    public void releaseHeldKey(int keyCode) {
        if (!mHeldGameKeys.get(keyCode, false)) return;
        mHeldGameKeys.delete(keyCode);
        PLATFORM.sendKeyEvent(keyCode, 0, CallbackBridge.getCurrentMods());
    }

    /**
     * Release every key the game still believes is down. Used when window focus is lost,
     * the moment Android stops reliably delivering ACTION_UP for held keys.
     */
    public void releaseAllHeldKeys() {
        for (int i = mHeldGameKeys.size() - 1; i >= 0; i--) {
            PLATFORM.sendKeyEvent(mHeldGameKeys.keyAt(i), 0, CallbackBridge.getCurrentMods());
        }
        mHeldGameKeys.clear();
    }

    /** The event for keyboard/ gamepad button inputs */
    public boolean processKeyEvent(KeyEvent event) {
        //Log.i("KeyEvent", event.toString());

        //Filtering useless events by order of probability
        int eventKeycode = event.getKeyCode();
        if(eventKeycode == KeyEvent.KEYCODE_UNKNOWN) return true;
        if(eventKeycode == KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        if(eventKeycode == KeyEvent.KEYCODE_VOLUME_UP) return false;
        int action = event.getAction();
        // Repeats only exist on ACTION_DOWN, and only for keys the game already has down:
        // Android re-sends the down with a growing repeat count while a key is held, and
        // for a tracked key that carries no new state. The release half of a press is
        // never a repeat - gating on ACTION_DOWN keeps a device that reports a repeat
        // count on ACTION_UP from swallowing the release - and a repeat for a key the
        // game does NOT have is a press the game missed (the release ledger was flushed
        // on focus loss while the finger stayed down), so it falls through and re-presses.
        if(action == KeyEvent.ACTION_DOWN && event.getRepeatCount() != 0
                && mHeldGameKeys.get(eventKeycode, false)) return true;
        if(action == KeyEvent.ACTION_MULTIPLE) return true;
        // A FLAG_CANCELED ACTION_UP is a release too. Android marks one when the window
        // loses focus, the input method or keyboard layout switches, or a popup takes
        // over while a key is held - dropping it is what left keys pressed in-game after
        // the player let go, so it falls through to the game like any other release.

        //Sometimes, key events comes from SOME keys of the software keyboard
        //Even weirder, is is unknown why a key or another is selected to trigger a keyEvent
        if((event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) == KeyEvent.FLAG_SOFT_KEYBOARD){
            if(eventKeycode == KeyEvent.KEYCODE_ENTER) {
                //We already listen to it. If its press reached the game, its release must too.
                releaseHeldKey(eventKeycode);
                return true;
            }
            releaseHeldKey(eventKeycode);
            touchCharInput.dispatchKeyEvent(event);
            return true;
        }

        //Sometimes, key events may come from the mouse
        if(event.getDevice() != null
                && ( (event.getSource() & InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE
                ||   (event.getSource() & InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE)  ){

            if(eventKeycode == KeyEvent.KEYCODE_BACK){
                sendMouseButton(MotionEvent.BUTTON_SECONDARY, event.getAction() == KeyEvent.ACTION_DOWN);
                return true;
            }
        }

        if(Gamepad.isGamepadEvent(event)){
            // This event is redirected away from the keyboard path. If its press went to
            // the game as a key, the release has to reach the game as a key as well.
            releaseHeldKey(eventKeycode);
            if(Platform.getPlatformGamepad() == null)
                Platform.createGenericGamepad(event.getDevice(), mCursorView);
            Platform.getPlatformGamepad().sendKeyEvent(event);
            return true;
        }

        CallbackBridge.setModifiers(event);
        char codepoint = action == KeyEvent.ACTION_DOWN ? (char) event.getUnicodeChar(event.getMetaState()) : 0;
        if(PLATFORM.sendKeyEvent(eventKeycode, action == KeyEvent.ACTION_DOWN ? 1 : 0, CallbackBridge.getCurrentMods(), codepoint)) {
            if(action == KeyEvent.ACTION_DOWN) noteGameKeyDown(eventKeycode);
            else mHeldGameKeys.delete(eventKeycode);
            return true;
        }

        // Some events will be generated an infinite number of times when no consumed
        return (event.getFlags() & KeyEvent.FLAG_FALLBACK) == KeyEvent.FLAG_FALLBACK;
    }

    /** Called when the size need to be set at any point during the surface lifecycle **/
    public void refreshSize(){
        refreshSize(false);
    }

    /** Same as refreshSize, but allows you to force an immediate size update **/
    public void refreshSize(boolean immediate) {
        if(isInLayout() && !immediate) {
            post(this::refreshSize);
            return;
        }
        // Use the width and height of the View instead of display dimensions to avoid
        // getting squiched/stretched due to inconsistencies between the layout and
        // screen dimensions.
        int newWidth = Tools.getDisplayFriendlyRes(getWidth(), LauncherPreferences.PREF_SCALE_FACTOR);
        int newHeight = Tools.getDisplayFriendlyRes(getHeight(), LauncherPreferences.PREF_SCALE_FACTOR);
        if (newHeight < 1 || newWidth < 1) {
            Log.e("MGLSurface", String.format("Impossible resolution : %dx%d", newWidth, newHeight));
            return;
        }
        windowWidth = newWidth;
        windowHeight = newHeight;

        // Update cursor ratio values
        // Mouse events are sent in the full view coordinate space, the game accepts them only in the window space
        this.cursorRatioX = (double) getWidth() / windowWidth;
        this.cursorRatioY = (double) getHeight() / windowHeight;

        if(mSurface == null){
            Log.w("MGLSurface", "Attempt to refresh size on null surface");
            return;
        }
        Context context = getContext();
        if (context instanceof Activity && ((Activity) context).isDestroyed()) {
            return;
        }
        // The surface belongs to us, its display belongs to the system. While a window is being torn
        // down or re-attached - backgrounding the launcher, returning to it, a fold, a second screen -
        // Surface.getDisplay() is allowed to answer null, and reading a rate off that would take the
        // render surface down mid-resize. Keep the last rate the surface did report in that case.
        android.view.Display surfaceDisplay = mSurface.getDisplay();
        float reportedRate = surfaceDisplay != null ? surfaceDisplay.getRefreshRate() : 0f;
        if (reportedRate > 0f) {
            windowRate = reportedRate;
        }
        MojoExec.setDisplayParams(windowWidth, windowHeight, windowRate);
        mSurfaceProvider.updateSize();
    }

    private void realStart(){
        // Initial size set. Request immedate refresh, otherwise the initial width and height for the game
        // may be broken/unknown.
        refreshSize(true);

        //Load Minecraft options:
        MCOptionUtils.set("fullscreen", "off");
        MCOptionUtils.set("overrideWidth", String.valueOf(windowWidth));
        MCOptionUtils.set("overrideHeight", String.valueOf(windowHeight));
        MCOptionUtils.save();
        getMcScale();

        new Thread(() -> {
            try {
                // Wait until the listener is attached
                synchronized(mSurfaceReadyListenerLock) {
                    if(mSurfaceReadyListener == null) mSurfaceReadyListenerLock.wait();
                }

                mSurfaceReadyListener.isReady();
            } catch (Throwable e) {
                Tools.showError(getContext(), e, true);
            }
        }, "JVM Main thread").start();
    }

    @Override
    public void onGrabState(boolean isGrabbing) {
        if(mLastGrabState != isGrabbing) {
            Log.i("MGLSurface", "Grabbing state changed! " + mLastGrabState + " -> " + isGrabbing);
            mCurrentTouchProcessor.cancelPendingActions();
            mCurrentTouchProcessor = pickEventProcessor(isGrabbing);
            mLastGrabState = isGrabbing;
        }
    }

    private TouchEventProcessor pickEventProcessor(boolean isGrabbing) {
        return isGrabbing ? mIngameProcessor : mInGUIProcessor;
    }

    private void updateGrabState(boolean isGrabbing) {

    }

    @Override
    public void onSurfaceAvailable(Surface surface) {
        mDisplaySurface = surface;
        Surface targetSurface = surface;
        if (mPendingCleanEncoderSurface != null || mSurfaceTee != null) {
            if (mSurfaceTee == null) {
                mSurfaceTee = new net.kdt.pojavlaunch.recording.RecordingSurfaceTee();
            }
            Surface teeSurface = mSurfaceTee.attachDisplaySurface(surface, windowWidth, windowHeight);
            if (teeSurface != null) {
                targetSurface = teeSurface;
                if (mPendingCleanEncoderSurface != null) {
                    Surface pending = mPendingCleanEncoderSurface;
                    int w = mPendingCleanEncoderWidth;
                    int h = mPendingCleanEncoderHeight;
                    int fps = mPendingCleanEncoderFps;
                    mPendingCleanEncoderSurface = null;
                    mSurfaceTee.attachRecorderSurface(pending, w, h, fps);
                }
            } else {
                mSurfaceTee.release();
                mSurfaceTee = null;
            }
        }
        Platform.updateSurface(targetSurface);
        if(mRefreshOnly) return;
        realStart();
        mRefreshOnly = true;
    }

    @Override
    public void onSurfaceResized() {
        if (mSurfaceTee != null) {
            mSurfaceTee.updateDefaultBufferSize(windowWidth, windowHeight);
        }
        Platform.updateSurfaceDimensions();
    }

    @Override
    public void onSurfaceDestroyed() {
        mDisplaySurface = null;
        Platform.destroySurface();
        if (mSurfaceTee != null) {
            mSurfaceTee.detachDisplaySurface();
        }
    }

    public boolean attachCleanRecorderSurface(Surface encoderSurface, int width, int height, int targetFps) {
        if (encoderSurface == null || !encoderSurface.isValid()) return false;
        if (mDisplaySurface == null || !mDisplaySurface.isValid()) {
            mPendingCleanEncoderSurface = encoderSurface;
            mPendingCleanEncoderWidth = width;
            mPendingCleanEncoderHeight = height;
            mPendingCleanEncoderFps = targetFps;
            return true;
        }
        if (mSurfaceTee == null) {
            mSurfaceTee = new net.kdt.pojavlaunch.recording.RecordingSurfaceTee();
        }
        Surface teeSurface = mSurfaceTee.attachDisplaySurface(mDisplaySurface, windowWidth, windowHeight);
        if (teeSurface == null) {
            mSurfaceTee.release();
            mSurfaceTee = null;
            return false;
        }
        mPendingCleanEncoderSurface = null;
        boolean attached = mSurfaceTee.attachRecorderSurface(encoderSurface, width, height, targetFps);
        if (!attached) {
            mSurfaceTee.release();
            mSurfaceTee = null;
            return false;
        }
        Platform.updateSurface(teeSurface);
        return true;
    }

    public void detachCleanRecorderSurface() {
        if (mPendingCleanEncoderSurface != null) {
            try { mPendingCleanEncoderSurface.release(); } catch (Throwable ignored) { }
            mPendingCleanEncoderSurface = null;
        }
        if (mSurfaceTee != null) {
            mSurfaceTee.detachRecorderSurface();
            if (mDisplaySurface != null && mDisplaySurface.isValid()) {
                Platform.updateSurface(mDisplaySurface);
            }
            mSurfaceTee.release();
            mSurfaceTee = null;
        }
    }

    public void releaseSurfaceTee() {
        detachCleanRecorderSurface();
        if (mSurfaceTee != null) {
            mSurfaceTee.release();
            mSurfaceTee = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        releaseSurfaceTee();
        super.onDetachedFromWindow();
    }

    /** A small interface called when the listener is ready for the first time */
    public interface SurfaceReadyListener {
        void isReady();
    }

    public void setSurfaceReadyListener(SurfaceReadyListener listener){
        synchronized (mSurfaceReadyListenerLock) {
            mSurfaceReadyListener = listener;
            mSurfaceReadyListenerLock.notifyAll();
        }
    }
    public static int getWindowWidth(){
        return windowWidth;
    }
    public static int getWindowHeight(){
        return windowHeight;
    }
    public static float getWindowRate(){
        return windowRate;
    }
    public double getCursorRatioX(){
        return cursorRatioX;
    }

    public double getCursorRatioY() {
        return cursorRatioY;
    }
    public SurfaceProvider getSurfaceProvider() {
        return mSurfaceProvider;
    }
}
