package net.kdt.pojavlaunch.customcontrols.buttons;

import static net.kdt.pojavlaunch.CallbackBridge.sendMouseButton;

import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import net.kdt.pojavlaunch.game.GameActivity;

import net.kdt.pojavlaunch.R;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.customcontrols.ControlData;
import net.kdt.pojavlaunch.customcontrols.ControlLayout;
import net.kdt.pojavlaunch.customcontrols.handleview.EditControlSideDialog;
import net.kdt.pojavlaunch.customcontrols.theme.ControlThemePainter;
import net.kdt.pojavlaunch.customcontrols.theme.ControlThemes;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;

import net.kdt.pojavlaunch.CallbackBridge;

import static net.kdt.pojavlaunch.customcontrols.buttons.BackgroundTint.DEFAULT_TINT_LIST;
import static net.kdt.pojavlaunch.customcontrols.buttons.BackgroundTint.TOGGLE_TINT_LIST;
import static net.kdt.pojavlaunch.game.platform.Platform.PLATFORM;

@SuppressLint({"ViewConstructor", "AppCompatCustomView"})
public class ControlButton extends TextView implements ControlInterface {
    private final Paint mRectPaint = new Paint();
    protected ControlData mProperties;
    private final ControlLayout mControlLayout;

    /* Cache value from the ControlData radius for drawing purposes */
    private float mComputedRadius;
    private boolean mHasBitmap;

    protected boolean mIsToggled = false;
    /** True while the last key state sent for this button was "down". */
    private boolean mKeysSentDown = false;
    /** Pointer that owns the current press, or -1. Other fingers on the same
     *  button must neither press again nor release this finger's press. */
    private int mActivePointerId = -1;
    /** Draws and animates this control's theme. Inert when the control wears none. */
    private final ControlThemePainter mThemePainter = new ControlThemePainter();

    public ControlButton(ControlLayout layout, ControlData properties) {
        super(layout.getContext());
        mControlLayout = layout;
        setGravity(Gravity.CENTER);
        setAllCaps(LauncherPreferences.PREF_BUTTON_ALL_CAPS);
        setTextColor(Color.WHITE);
        setPadding(4, 4, 4, 4);
        setTextSize(14); // Nullify the default size setting
        setOutlineProvider(null); // Disable shadow casting, removing one drawing pass

        //setOnLongClickListener(this);

        mThemePainter.attach(this);
        //When a button is created, the width/height has yet to be processed to fit the scaling.
        setProperties(preProcessProperties(properties, layout));

        injectBehaviors();
    }

    @Override
    public View getControlView() {return this;}

    public ControlData getProperties() {
        return mProperties;
    }

    private void setupBitmapTint() {
        BackgroundTint.applyToggleTint(getContext());
        ColorStateList tintStateList = mProperties.isToggle ? TOGGLE_TINT_LIST : DEFAULT_TINT_LIST;
        setBackgroundTintList(tintStateList);
        setBackgroundTintMode(PorterDuff.Mode.SRC_ATOP);
    }

    private void setupNormalTint() {
        mComputedRadius = ControlInterface.super.computeCornerRadius(mProperties.cornerRadius);
        setBackgroundTintList(null);
        if (mProperties.isToggle) {
            //For the toggle layer
            final TypedValue value = new TypedValue();
            getContext().getTheme().resolveAttribute(R.attr.colorAccent, value, true);
            mRectPaint.setColor(value.data);
            mRectPaint.setAlpha(BackgroundTint.BACKGROUND_TOGGLE_TINT_ALPHA);
        } else {
            mRectPaint.setColor(Color.WHITE);
            mRectPaint.setAlpha(BackgroundTint.BACKGROUND_DEFAULT_TINT_ALPHA);
        }
    }

    public void setProperties(ControlData properties, boolean changePos) {
        mProperties = properties;
        ControlInterface.super.setProperties(properties, changePos);

        mHasBitmap = Tools.isValidString(mProperties.bitmapTag);
        // Needed by the theme painter too: a themed control with a picture still has corners.
        mComputedRadius = ControlInterface.super.computeCornerRadius(mProperties.cornerRadius);

        if(mHasBitmap) setupBitmapTint();
        else setupNormalTint();

        mThemePainter.setTheme(ControlThemes.byId(mProperties.theme));
        mThemePainter.applyTextColor(this, Color.WHITE);

        setText(properties.name);
    }

    /** The painter, so the editor can preview a theme the moment it is picked. */
    public ControlThemePainter getThemePainter() {
        return mThemePainter;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if(mThemePainter.hasTheme()) {
            // Theme under the text, text (scaled with the theme), then the theme's light on top.
            int save = mThemePainter.drawBack(canvas, getWidth(), getHeight(), mComputedRadius,
                    isActivated(), mHasBitmap);
            super.onDraw(canvas);
            mThemePainter.drawFront(canvas, getWidth(), getHeight(), mComputedRadius);
            canvas.restoreToCount(save);
            // Only while something is still moving: with ambience off, a resting themed control
            // requests no frames at all.
            if(mThemePainter.wantsFrame()) postInvalidateOnAnimation();
            return;
        }

        super.onDraw(canvas);
        // Bitmap uses a tint list, so don't do any custom rendering
        if(mHasBitmap || !isActivated()) return;
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), mComputedRadius, mComputedRadius, mRectPaint);
    }

    @Override
    public boolean isActivated() {
        // Any possible side effects?
        return super.isActivated() || (mProperties.isToggle && mIsToggled);
    }

    public void loadEditValues(EditControlSideDialog editControlPopup){
        editControlPopup.loadValues(getProperties());
    }

    /** Add another instance of the ControlButton to the parent layout */
    public void cloneButton(){
        ControlData cloneData = new ControlData(getProperties());
        cloneData.dynamicX = "0.5 * ${screen_width}";
        cloneData.dynamicY = "0.5 * ${screen_height}";
        ((ControlLayout) getParent()).addControlButton(cloneData);
    }

    /** Remove any trace of this button from the layout */
    public void removeButton() {
        ControlLayout parent = getControlLayoutParent();
        if(parent == null) return;
        parent.getLayout().mControlDataList.remove(getProperties());
        parent.removeView(this);
    }

    @Override
    public void handlePressed() {
        // Paint and feedback only - the key event below is sent on this same frame, never queued
        // behind the animation.
        mThemePainter.press();
        mThemePainter.playFeedback(this);
        if(!getProperties().isToggle){
            sendKeyPresses(true);
        }
    }

    @Override
    public void handleReleased() {
        mThemePainter.release();
        if(!triggerToggle()) {
            sendKeyPresses(false);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        ControlData properties = getProperties();
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP: // 1
            case MotionEvent.ACTION_CANCEL: // 3
            case MotionEvent.ACTION_POINTER_UP: // 6
                if(properties.passThruEnabled){
                    //Send the event to be taken as a mouse action
                    View gameSurface = getControlLayoutParent().getGameSurface();
                    if(gameSurface != null) gameSurface.dispatchTouchEvent(event);
                }
                break;
        }

        if(getProperties().isSwipeable) {
            getControlLayoutParent().onTouch(this, event);
            return true;
        }

        switch (action){
            case MotionEvent.ACTION_DOWN: // 0
                mActivePointerId = event.getPointerId(event.getActionIndex());
                handlePressed();
                break;
            case MotionEvent.ACTION_POINTER_DOWN: // 5
                // A second finger landing on an already pressed button is not a
                // new press: the first finger owns this button until it lifts.
                // Pressing again here would send a duplicate key-down, and
                // releasing when this finger lifts would cut the first
                // finger's hold short.
                if (mActivePointerId == -1) {
                    mActivePointerId = event.getPointerId(event.getActionIndex());
                    handlePressed();
                }
                break;
            case MotionEvent.ACTION_UP: // 1
            case MotionEvent.ACTION_CANCEL: // 3
                mActivePointerId = -1;
                handleReleased();
                break;
            case MotionEvent.ACTION_POINTER_UP: // 6
                if (event.getPointerId(event.getActionIndex()) == mActivePointerId) {
                    mActivePointerId = -1;
                    handleReleased();
                }
                break;
            default:
                return false;
        }

        return super.onTouchEvent(event);
    }



    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    public boolean triggerToggle(){
        //returns true a the toggle system is triggered
        if(mProperties.isToggle){
            mIsToggled = !mIsToggled;
            invalidate();
            sendKeyPresses(mIsToggled);
            return true;
        }
        return false;
    }

    public void sendKeyPresses(boolean isDown){
        setActivated(isDown);
        boolean sentKey = false;
        for(int keycode : mProperties.keycodes){
            if(keycode >= KeyEvent.KEYCODE_UNKNOWN){
                sentKey = true;
                CallbackBridge.setModifiers(keycode, isDown);
                int modifiers = CallbackBridge.getCurrentMods();
                PLATFORM.sendKeyEvent(keycode, isDown ? 1 : 0, modifiers);
            }else{
                Log.i("punjabilauncher", "sendSpecialKey("+keycode+","+isDown+")");
                sendSpecialKey(keycode, isDown);
            }
        }
        if (sentKey) mKeysSentDown = isDown;
    }

    /**
     * Release this button's keys if they are currently down. Used when the
     * button is hidden or detached mid-press (grab state flip, layout reload,
     * editor removal): in those cases no up/cancel touch event can be relied
     * on, and a toggle button left down would stay down in the game with no
     * visible control left to lift it. For a plain button this only fires
     * while a finger is (or was) on it; a toggled-on button keeps its key down
     * while merely hidden and is only released here when truly going away -
     * see {@link #setVisible(boolean)}.
     */
    @Override
    public void releaseHeldKeys() {
        if (!mKeysSentDown) return;
        mKeysSentDown = false;
        mActivePointerId = -1;
        if (mProperties != null && mProperties.isToggle) mIsToggled = false;
        sendKeyPresses(false);
    }

    @Override
    public void setVisible(boolean isVisible) {
        // Hidden mid-press (grab flip, controls toggled away with a finger still
        // down): release a plain press now, because the touch stream may end
        // without an up. A toggled-on button is holding its key on purpose and
        // still shows that state when it comes back, so leave it alone.
        if (!isVisible && mProperties != null && !mProperties.isToggle) releaseHeldKeys();
        ControlInterface.super.setVisible(isVisible);
    }

    @Override
    protected void onDetachedFromWindow() {
        // Removed from the layout (reload, editor delete): nothing will send
        // the matching key-up for a press in flight, toggle included.
        releaseHeldKeys();
        super.onDetachedFromWindow();
    }

    private void sendSpecialKey(int keycode, boolean isDown){
        switch (keycode) {
            case ControlData.SPECIALBTN_KEYBOARD:
                if(isDown) GameActivity.switchKeyboardState(false);
                break;

            case ControlData.SPECIALBTN_KEYBOARDPAN:
                if(isDown) GameActivity.switchKeyboardState(true);
                break;

            case ControlData.SPECIALBTN_TOGGLECTRL:
                if(isDown)getControlLayoutParent().toggleControlVisible();
                break;

            case ControlData.SPECIALBTN_VIRTUALMOUSE:
                if(isDown) GameActivity.toggleMouse(getContext());
                break;

            case ControlData.SPECIALBTN_MOUSEPRI:
                sendMouseButton(MotionEvent.BUTTON_PRIMARY, isDown);
                break;

            case ControlData.SPECIALBTN_MOUSEMID:
                sendMouseButton(MotionEvent.BUTTON_TERTIARY, isDown);
                break;

            case ControlData.SPECIALBTN_MOUSESEC:
                sendMouseButton(MotionEvent.BUTTON_SECONDARY, isDown);
                break;

            case ControlData.SPECIALBTN_SCROLLDOWN:
                if (!isDown) CallbackBridge.sendScroll(0, 1d);
                break;

            case ControlData.SPECIALBTN_SCROLLUP:
                if (!isDown) CallbackBridge.sendScroll(0, -1d);
                break;
            case ControlData.SPECIALBTN_MENU:
                mControlLayout.notifyAppMenu();
                break;
        }
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
