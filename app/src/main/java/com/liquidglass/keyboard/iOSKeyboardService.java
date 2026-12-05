package com.liquidglass.keyboard;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.os.Build;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

public class iOSKeyboardService extends InputMethodService
        implements LiquidGlassKeyboardView.OnKeyboardActionListener {

    private LiquidGlassKeyboardView keyboardView;
    private AudioManager audioManager;
    private long lastSpaceTime = 0L;

    @Override
    public void onCreate() {
        super.onCreate();
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
    }

    @Override
    public View onCreateInputView() {
        keyboardView = new LiquidGlassKeyboardView(this);
        keyboardView.setOnKeyboardActionListener(this);

        Window window = getWindow() != null ? getWindow().getWindow() : null;
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                window.getAttributes().setBlurBehindRadius(48);
            }
        }
        return keyboardView;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (keyboardView == null || info == null) return;

        int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        String returnLabel = "return";
        switch (action) {
            case EditorInfo.IME_ACTION_SEARCH:
                returnLabel = "search";
                break;
            case EditorInfo.IME_ACTION_GO:
                returnLabel = "go";
                break;
            case EditorInfo.IME_ACTION_SEND:
                returnLabel = "send";
                break;
            case EditorInfo.IME_ACTION_NEXT:
                returnLabel = "next";
                break;
            case EditorInfo.IME_ACTION_DONE:
                returnLabel = "done";
                break;
        }
        keyboardView.setReturnLabel(returnLabel);

        // Auto-capitalize at start of sentence like iOS
        InputConnection ic = getCurrentInputConnection();
        boolean shouldCap = false;
        if (ic != null && info.inputType != InputType.TYPE_NULL) {
            shouldCap = ic.getCursorCapsMode(info.inputType) != 0;
        }
        keyboardView.setAutoShift(shouldCap);
    }

    @Override
    public void onKeyCommit(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        playClick(AudioManager.FX_KEYPRESS_STANDARD);

        if (" ".equals(text)) {
            long now = System.currentTimeMillis();
            if (now - lastSpaceTime < 350) {
                CharSequence before = ic.getTextBeforeCursor(2, 0);
                if (before != null && before.length() == 2
                        && Character.isLetterOrDigit(before.charAt(0))
                        && before.charAt(1) == ' ') {
                    ic.deleteSurroundingText(1, 0);
                    ic.commitText(". ", 1);
                    lastSpaceTime = 0L;
                    updateAutoShift();
                    return;
                }
            }
            lastSpaceTime = now;
            playClick(AudioManager.FX_KEYPRESS_SPACEBAR);
        }

        ic.commitText(text, 1);
        updateAutoShift();
    }

    @Override
    public void onBackspace() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        playClick(AudioManager.FX_KEYPRESS_DELETE);
        CharSequence selected = ic.getSelectedText(0);
        if (selected != null && selected.length() > 0) {
            ic.commitText("", 1);
        } else {
            ic.deleteSurroundingText(1, 0);
        }
        updateAutoShift();
    }

    @Override
    public void onReturn() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        playClick(AudioManager.FX_KEYPRESS_RETURN);
        EditorInfo info = getCurrentInputEditorInfo();
        if (info != null && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
            if (action == EditorInfo.IME_ACTION_SEARCH
                    || action == EditorInfo.IME_ACTION_GO
                    || action == EditorInfo.IME_ACTION_SEND
                    || action == EditorInfo.IME_ACTION_NEXT
                    || action == EditorInfo.IME_ACTION_DONE) {
                ic.performEditorAction(action);
                return;
            }
        }
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        updateAutoShift();
    }

    @Override
    public void onGlobe() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            switchToNextInputMethod(false);
        }
    }

    @Override
    public void onMoveCursor(int delta) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || delta == 0) return;
        int keyCode = delta < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        int steps = Math.abs(delta);
        for (int i = 0; i < steps; i++) {
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
        }
    }

    private void updateAutoShift() {
        InputConnection ic = getCurrentInputConnection();
        EditorInfo info = getCurrentInputEditorInfo();
        if (ic != null && info != null && keyboardView != null && info.inputType != InputType.TYPE_NULL) {
            boolean cap = ic.getCursorCapsMode(info.inputType) != 0;
            keyboardView.setAutoShift(cap);
        }
    }

    private void playClick(int fx) {
        if (audioManager != null) {
            try {
                audioManager.playSoundEffect(fx, 0.35f);
            } catch (Exception ignored) {
            }
        }
    }
}
