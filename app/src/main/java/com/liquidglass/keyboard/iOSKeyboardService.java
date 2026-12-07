package com.liquidglass.keyboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class iOSKeyboardService extends InputMethodService
        implements LiquidGlassKeyboardView.OnKeyboardActionListener {

    private LiquidGlassKeyboardView keyboardView;
    private AudioManager audioManager;
    private ClipboardManager clipboardManager;
    private final List<String> clipboardHistory = new ArrayList<>();

    private HandlerThread workerThread;
    private Handler workerHandler;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private boolean userTelexPref = true;
    private boolean effectiveTelex = true;
    private boolean soundEnabled = true;
    private long lastSpaceTime = 0L;
    private long lastSoundTime = 0L;
    private final StringBuilder typedPrefix = new StringBuilder();

    private final ClipboardManager.OnPrimaryClipChangedListener clipListener = this::captureCurrentClip;

    @Override
    public void onCreate() {
        super.onCreate();
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        clipboardManager = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);

        workerThread = new HandlerThread("ime-worker", Process.THREAD_PRIORITY_BACKGROUND);
        workerThread.start();
        workerHandler = new Handler(workerThread.getLooper());

        if (clipboardManager != null) {
            clipboardManager.addPrimaryClipChangedListener(clipListener);
            captureCurrentClip();
        }
    }

    @Override
    public void onDestroy() {
        if (clipboardManager != null) {
            clipboardManager.removePrimaryClipChangedListener(clipListener);
        }
        if (workerHandler != null) {
            workerHandler.removeCallbacksAndMessages(null);
        }
        if (workerThread != null) {
            workerThread.quitSafely();
        }
        super.onDestroy();
    }

    private void captureCurrentClip() {
        if (clipboardManager == null || !clipboardManager.hasPrimaryClip()) return;
        try {
            ClipData clip = clipboardManager.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence text = clip.getItemAt(0).coerceToText(this);
                if (text != null) {
                    String s = text.toString().trim();
                    if (!s.isEmpty()) {
                        clipboardHistory.remove(s);
                        clipboardHistory.add(0, s);
                        if (clipboardHistory.size() > 15) {
                            clipboardHistory.remove(clipboardHistory.size() - 1);
                        }
                        if (keyboardView != null) {
                            keyboardView.setClipboardHistory(clipboardHistory);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public View onCreateInputView() {
        keyboardView = new LiquidGlassKeyboardView(this);
        keyboardView.setOnKeyboardActionListener(this);
        keyboardView.setTelexMode(effectiveTelex);
        keyboardView.setClipboardHistory(clipboardHistory);
        applyUserPreferences();

        Window window = getWindow() != null ? getWindow().getWindow() : null;
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        return keyboardView;
    }

    private void applyUserPreferences() {
        SharedPreferences prefs = getSharedPreferences(SettingsActivity.PREFS_NAME, MODE_PRIVATE);
        int glassAlpha = prefs.getInt(SettingsActivity.KEY_GLASS_ALPHA, 215);
        soundEnabled = prefs.getBoolean(SettingsActivity.KEY_SOUND, true);
        boolean hapticEnabled = prefs.getBoolean(SettingsActivity.KEY_HAPTIC, false);
        if (keyboardView != null) {
            keyboardView.applyPreferences(glassAlpha, hapticEnabled);
            keyboardView.reloadCustomFont(this);
        }
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        typedPrefix.setLength(0);
        applyUserPreferences();
        if (keyboardView == null || info == null) return;
        keyboardView.setSuggestions(null);

        int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        String returnLabel = "nhập";
        switch (action) {
            case EditorInfo.IME_ACTION_SEARCH:
                returnLabel = "tìm";
                break;
            case EditorInfo.IME_ACTION_GO:
                returnLabel = "đi";
                break;
            case EditorInfo.IME_ACTION_SEND:
                returnLabel = "gửi";
                break;
            case EditorInfo.IME_ACTION_NEXT:
                returnLabel = "tiếp";
                break;
            case EditorInfo.IME_ACTION_DONE:
                returnLabel = "xong";
                break;
        }
        keyboardView.setReturnLabel(returnLabel);

        int inputClass = info.inputType & InputType.TYPE_MASK_CLASS;
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;

        boolean isNumberInput = (inputClass == InputType.TYPE_CLASS_NUMBER
                || inputClass == InputType.TYPE_CLASS_PHONE
                || inputClass == InputType.TYPE_CLASS_DATETIME);

        boolean isPassword = (inputClass == InputType.TYPE_CLASS_TEXT
                && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
                || (inputClass == InputType.TYPE_CLASS_NUMBER
                && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD);

        effectiveTelex = (!isPassword && !isNumberInput) && userTelexPref;
        keyboardView.setTelexMode(effectiveTelex);
        keyboardView.setInputLayoutMode(isNumberInput, isPassword);

        InputConnection ic = getCurrentInputConnection();
        boolean shouldCap = false;
        if (!isPassword && !isNumberInput && ic != null && info.inputType != InputType.TYPE_NULL) {
            shouldCap = ic.getCursorCapsMode(info.inputType) != 0;
        }
        keyboardView.setAutoShift(shouldCap);
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        if (keyboardView != null) {
            keyboardView.cancelPendingTimers();
        }
        super.onFinishInputView(finishingInput);
    }

    @Override
    public void onSendGif(String text, int style) {
        if (workerHandler == null) return;
        workerHandler.post(() -> {
            try {
                File gifFile = MiniGifEncoder.generateTextGif(getCacheDir(), text, style);
                Uri contentUri = Uri.parse("content://" + GifContentProvider.AUTHORITY + "/" + gifFile.getName());
                mainHandler.post(() -> {
                    InputConnection ic = getCurrentInputConnection();
                    if (ic == null) return;
                    InputContentInfo info = new InputContentInfo(
                            contentUri,
                            new ClipDescription("GIF", new String[]{"image/gif"}),
                            null
                    );
                    boolean ok = ic.commitContent(info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null);
                    if (!ok) {
                        Toast.makeText(this, "Ô nhập này không hỗ trợ gửi GIF", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() ->
                        Toast.makeText(this, "Không tạo được GIF", Toast.LENGTH_SHORT).show());
            }
        });
    }

    @Override
    public String applyTelexToBuffer(String currentWord, char ch) {
        if (!effectiveTelex) return null;
        return TelexEngine.apply(currentWord, ch);
    }

    @Override
    public void onApplySuggestion(String word) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || word == null) return;
        playClick(AudioManager.FX_KEYPRESS_STANDARD);
        CharSequence beforeSeq = ic.getTextBeforeCursor(16, 0);
        String before = beforeSeq != null ? beforeSeq.toString() : "";
        String currentWord = extractTrailingWord(before);
        ic.beginBatchEdit();
        if (!currentWord.isEmpty()) {
            ic.deleteSurroundingText(currentWord.length(), 0);
        }
        ic.commitText(word + " ", 1);
        ic.endBatchEdit();
        typedPrefix.setLength(0);
        if (keyboardView != null) keyboardView.setSuggestions(null);
    }

    @Override
    public void onDeleteWord() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        playClick(AudioManager.FX_KEYPRESS_DELETE);
        CharSequence beforeSeq = ic.getTextBeforeCursor(24, 0);
        if (beforeSeq == null || beforeSeq.length() == 0) return;
        String s = beforeSeq.toString();
        int i = s.length() - 1;
        while (i >= 0 && s.charAt(i) == ' ') i--;
        while (i >= 0 && Character.isLetterOrDigit(s.charAt(i))) i--;
        int deleteCount = s.length() - (i + 1);
        if (deleteCount > 0) {
            ic.deleteSurroundingText(deleteCount, 0);
        }
        typedPrefix.setLength(0);
        if (keyboardView != null) keyboardView.setSuggestions(null);
    }

    @Override
    public void onKeyCommit(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        if (" ".equals(text)) {
            typedPrefix.setLength(0);
            if (keyboardView != null) keyboardView.setSuggestions(null);

            long now = System.currentTimeMillis();
            if (now - lastSpaceTime < 300) {
                CharSequence before = ic.getTextBeforeCursor(2, 0);
                if (before != null && before.length() == 2
                        && Character.isLetterOrDigit(before.charAt(0))
                        && before.charAt(1) == ' ') {
                    ic.beginBatchEdit();
                    ic.deleteSurroundingText(1, 0);
                    ic.commitText(". ", 1);
                    ic.endBatchEdit();
                    lastSpaceTime = 0L;
                    playClick(AudioManager.FX_KEYPRESS_SPACEBAR);
                    updateAutoShift();
                    return;
                }
            }
            lastSpaceTime = now;
            playClick(AudioManager.FX_KEYPRESS_SPACEBAR);
            ic.commitText(" ", 1);
            updateAutoShift();
            return;
        }

        playClick(AudioManager.FX_KEYPRESS_STANDARD);

        if (effectiveTelex && text.length() == 1 && Character.isLetter(text.charAt(0))) {
            char ch = text.charAt(0);
            if (isTelexTrigger(ch)) {
                CharSequence beforeSeq = ic.getTextBeforeCursor(16, 0);
                String before = beforeSeq != null ? beforeSeq.toString() : "";
                String currentWord = extractTrailingWord(before);
                if (!currentWord.isEmpty()) {
                    String transformed = TelexEngine.apply(currentWord, ch);
                    if (transformed != null) {
                        ic.beginBatchEdit();
                        ic.deleteSurroundingText(currentWord.length(), 0);
                        ic.commitText(transformed, 1);
                        ic.endBatchEdit();
                        updateSuggestions(transformed);
                        return;
                    }
                }
            }
            ic.commitText(text, 1);
            typedPrefix.append(text);
            updateSuggestions(typedPrefix.toString());
            return;
        }

        if (text.length() == 1 && Character.isLetter(text.charAt(0))) {
            typedPrefix.append(text);
            updateSuggestions(typedPrefix.toString());
        } else {
            typedPrefix.setLength(0);
            if (keyboardView != null) keyboardView.setSuggestions(null);
        }

        ic.commitText(text, 1);
        if (".".equals(text) || "!".equals(text) || "?".equals(text)) {
            updateAutoShift();
        }
    }

    private void updateSuggestions(String prefix) {
        if (keyboardView == null) return;
        if (prefix == null || prefix.length() < 1) {
            keyboardView.setSuggestions(null);
            return;
        }
        keyboardView.setSuggestions(WordPredictor.predict(prefix, effectiveTelex));
    }

    private boolean isTelexTrigger(char ch) {
        char c = Character.toLowerCase(ch);
        return c == 'a' || c == 'e' || c == 'o' || c == 'w' || c == 'd'
                || c == 's' || c == 'f' || c == 'r' || c == 'x' || c == 'j' || c == 'z';
    }

    @Override
    public void onToggleTelex(boolean telex) {
        this.userTelexPref = telex;
        this.effectiveTelex = telex;
        typedPrefix.setLength(0);
        if (keyboardView != null) keyboardView.setSuggestions(null);
    }

    @Override
    public void onClearClipboard() {
        clipboardHistory.clear();
        if (keyboardView != null) {
            keyboardView.setClipboardHistory(clipboardHistory);
        }
    }

    private String extractTrailingWord(String text) {
        int i = text.length() - 1;
        while (i >= 0 && Character.isLetter(text.charAt(i))) {
            i--;
        }
        return text.substring(i + 1);
    }

    @Override
    public void onBackspace() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        playClick(AudioManager.FX_KEYPRESS_DELETE);
        if (typedPrefix.length() > 0) {
            typedPrefix.deleteCharAt(typedPrefix.length() - 1);
            updateSuggestions(typedPrefix.toString());
        }
        CharSequence selected = ic.getSelectedText(0);
        if (selected != null && selected.length() > 0) {
            typedPrefix.setLength(0);
            if (keyboardView != null) keyboardView.setSuggestions(null);
            ic.commitText("", 1);
        } else {
            ic.deleteSurroundingText(1, 0);
        }
    }

    @Override
    public void onReturn() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        typedPrefix.setLength(0);
        if (keyboardView != null) keyboardView.setSuggestions(null);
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
        if (!soundEnabled || audioManager == null || workerHandler == null) return;
        long now = System.currentTimeMillis();
        if (now - lastSoundTime < 50) return;
        lastSoundTime = now;
        workerHandler.post(() -> {
            try {
                audioManager.playSoundEffect(fx, 0.25f);
            } catch (Exception ignored) {
            }
        });
    }

    static class WordPredictor {
        private static final String[] VI_WORDS = {
                "anh", "bạn", "bao", "bây", "biết", "bình", "buổi", "buồn",
                "cảm", "cần", "cũng", "chào", "chắc", "chơi", "chưa", "chuyện",
                "có", "còn", "của", "cùng", "đang", "đâu", "đây", "đến",
                "đi", "đó", "được", "đừng", "em", "gì", "giờ", "gửi",
                "hai", "hay", "hôm", "hơn", "khi", "không", "khỏe", "khác",
                "làm", "lại", "lắm", "lên", "luôn", "mà", "mình", "mới",
                "muốn", "nay", "này", "nên", "nếu", "ngày", "nghe", "ngủ",
                "người", "nhà", "nhắn", "nhiều", "nhớ", "như", "nhưng", "nói",
                "nữa", "ơi", "phải", "quá", "rồi", "sao", "sẽ", "tại",
                "thấy", "thế", "thì", "thích", "thôi", "thời", "tiền", "tôi",
                "trên", "trong", "trước", "từ", "tuyệt", "vào", "vậy", "về",
                "vì", "việc", "với", "vui", "xem", "xin", "xong", "yêu"
        };

        private static final String[] EN_WORDS = {
                "about", "after", "again", "always", "and", "are", "because", "been",
                "before", "best", "better", "can", "come", "could", "day", "did",
                "does", "doing", "done", "down", "even", "every", "find", "first",
                "for", "from", "get", "give", "going", "good", "great", "had",
                "happy", "have", "hello", "here", "home", "how", "just", "know",
                "like", "little", "look", "love", "make", "many", "more", "most",
                "much", "need", "never", "new", "nice", "now", "only", "other",
                "our", "out", "over", "people", "please", "really", "right", "said",
                "same", "see", "should", "some", "soon", "still", "sure", "take",
                "tell", "thank", "thanks", "that", "the", "their", "them", "then",
                "there", "these", "they", "thing", "think", "this", "time", "today",
                "tomorrow", "too", "very", "want", "was", "way", "well", "were",
                "what", "when", "where", "which", "who", "will", "with", "work",
                "would", "year", "yes", "you", "your"
        };

        static String[] predict(String prefix, boolean vi) {
            String low = prefix.toLowerCase();
            String[] dict = vi ? VI_WORDS : EN_WORDS;
            String[] res = new String[3];
            int count = 0;
            for (String w : dict) {
                if (w.startsWith(low) && !w.equals(low)) {
                    res[count++] = w;
                    if (count == 3) break;
                }
            }
            return count > 0 ? res : null;
        }
    }

    static class TelexEngine {
        private static final Map<Character, String> TONE_TABLE = new LinkedHashMap<>();
        static {
            TONE_TABLE.put('a', "aáàảãạ");
            TONE_TABLE.put('ă', "ăắằẳẵặ");
            TONE_TABLE.put('â', "âấầẩẫậ");
            TONE_TABLE.put('e', "eéèẻẽẹ");
            TONE_TABLE.put('ê', "êếềểễệ");
            TONE_TABLE.put('i', "iíìỉĩị");
            TONE_TABLE.put('o', "oóòỏõọ");
            TONE_TABLE.put('ô', "ôốồổỗộ");
            TONE_TABLE.put('ơ', "ơớờởỡợ");
            TONE_TABLE.put('u', "uúùủũụ");
            TONE_TABLE.put('ư', "ưứừửữự");
            TONE_TABLE.put('y', "yýỳỷỹỵ");
        }

        static String apply(String word, char key) {
            char low = Character.toLowerCase(key);
            int len = word.length();
            if (len == 0) return null;

            if (low == 'd') {
                char last = word.charAt(len - 1);
                if (last == 'd') return word.substring(0, len - 1) + 'đ';
                if (last == 'D') return word.substring(0, len - 1) + 'Đ';
                if (last == 'đ') return word.substring(0, len - 1) + "d" + key;
                if (last == 'Đ') return word.substring(0, len - 1) + "D" + key;
                return null;
            }

            if (low == 'w') {
                for (int i = len - 1; i >= 1; i--) {
                    char c1 = word.charAt(i - 1);
                    char c2 = word.charAt(i);
                    char b1 = getBaseChar(Character.toLowerCase(c1));
                    char b2 = getBaseChar(Character.toLowerCase(c2));
                    if ((b1 == 'u' || b1 == 'ư') && b2 == 'o') {
                        int t1 = getToneIndex(Character.toLowerCase(c1));
                        int t2 = getToneIndex(Character.toLowerCase(c2));
                        char r1 = applyTone('ư', t1);
                        char r2 = applyTone('ơ', t2);
                        if (Character.isUpperCase(c1)) r1 = Character.toUpperCase(r1);
                        if (Character.isUpperCase(c2)) r2 = Character.toUpperCase(r2);
                        return word.substring(0, i - 1) + r1 + r2 + word.substring(i + 1);
                    }
                }
            }

            if (low == 'a' || low == 'e' || low == 'o' || low == 'w') {
                for (int i = len - 1; i >= 0; i--) {
                    char c = word.charAt(i);
                    boolean upper = Character.isUpperCase(c);
                    char lc = Character.toLowerCase(c);
                    char base = getBaseChar(lc);
                    int tone = getToneIndex(lc);
                    char nextChar = 0;
                    char undoBase = 0;

                    if (low == 'a') {
                        if (base == 'a') nextChar = 'â';
                        else if (base == 'â') undoBase = 'a';
                    } else if (low == 'e') {
                        if (base == 'e') nextChar = 'ê';
                        else if (base == 'ê') undoBase = 'e';
                    } else if (low == 'o') {
                        if (base == 'o') nextChar = 'ô';
                        else if (base == 'ô') undoBase = 'o';
                    } else {
                        if (base == 'a') nextChar = 'ă';
                        else if (base == 'o') nextChar = 'ơ';
                        else if (base == 'u') nextChar = 'ư';
                        else if (base == 'ă') undoBase = 'a';
                        else if (base == 'ơ') undoBase = 'o';
                        else if (base == 'ư') undoBase = 'u';
                    }

                    if (nextChar != 0) {
                        char replaced = applyTone(nextChar, tone);
                        if (upper) replaced = Character.toUpperCase(replaced);
                        return word.substring(0, i) + replaced + word.substring(i + 1);
                    }
                    if (undoBase != 0) {
                        char restored = applyTone(undoBase, tone);
                        if (upper) restored = Character.toUpperCase(restored);
                        return word.substring(0, i) + restored + word.substring(i + 1) + key;
                    }
                }
                if (low == 'w') {
                    return word + (Character.isUpperCase(key) ? 'Ư' : 'ư');
                }
            }

            int targetTone = -1;
            if (low == 's') targetTone = 1;
            else if (low == 'f') targetTone = 2;
            else if (low == 'r') targetTone = 3;
            else if (low == 'x') targetTone = 4;
            else if (low == 'j') targetTone = 5;
            else if (low == 'z') targetTone = 0;

            if (targetTone != -1) {
                int vowelIdx = findToneTargetIndex(word);
                if (vowelIdx != -1) {
                    char c = word.charAt(vowelIdx);
                    boolean upper = Character.isUpperCase(c);
                    char lc = Character.toLowerCase(c);
                    int currentTone = getToneIndex(lc);
                    if (targetTone != 0 && currentTone == targetTone) {
                        char cleared = applyTone(getBaseChar(lc), 0);
                        if (upper) cleared = Character.toUpperCase(cleared);
                        return word.substring(0, vowelIdx) + cleared + word.substring(vowelIdx + 1) + key;
                    }
                    char accented = applyTone(getBaseChar(lc), targetTone);
                    if (upper) accented = Character.toUpperCase(accented);
                    return word.substring(0, vowelIdx) + accented + word.substring(vowelIdx + 1);
                }
            }
            return null;
        }

        private static int findToneTargetIndex(String word) {
            List<Integer> vowelPositions = new ArrayList<>();
            for (int i = 0; i < word.length(); i++) {
                char lc = Character.toLowerCase(word.charAt(i));
                if (getBaseChar(lc) != 0) {
                    if (lc == 'u' && i > 0 && Character.toLowerCase(word.charAt(i - 1)) == 'q'
                            && i + 1 < word.length() && getBaseChar(Character.toLowerCase(word.charAt(i + 1))) != 0) {
                        continue;
                    }
                    if (lc == 'i' && i > 0 && Character.toLowerCase(word.charAt(i - 1)) == 'g'
                            && i + 1 < word.length() && getBaseChar(Character.toLowerCase(word.charAt(i + 1))) != 0) {
                        continue;
                    }
                    vowelPositions.add(i);
                }
            }
            if (vowelPositions.isEmpty()) return -1;
            if (vowelPositions.size() == 1) return vowelPositions.get(0);

            for (int k = vowelPositions.size() - 1; k >= 0; k--) {
                int pos = vowelPositions.get(k);
                char base = getBaseChar(Character.toLowerCase(word.charAt(pos)));
                if (base == 'â' || base == 'ă' || base == 'ê' || base == 'ô' || base == 'ơ' || base == 'ư') {
                    return pos;
                }
            }
            int lastPos = vowelPositions.get(vowelPositions.size() - 1);
            if (lastPos == word.length() - 1 && vowelPositions.size() == 2) {
                return vowelPositions.get(0);
            }
            return vowelPositions.get(vowelPositions.size() - 1);
        }

        private static char getBaseChar(char c) {
            for (Map.Entry<Character, String> e : TONE_TABLE.entrySet()) {
                if (e.getValue().indexOf(c) >= 0) return e.getKey();
            }
            return 0;
        }

        private static int getToneIndex(char c) {
            for (String group : TONE_TABLE.values()) {
                int idx = group.indexOf(c);
                if (idx >= 0) return idx;
            }
            return 0;
        }

        private static char applyTone(char base, int tone) {
            String group = TONE_TABLE.get(base);
            if (group != null && tone >= 0 && tone < group.length()) {
                return group.charAt(tone);
            }
            return base;
        }
    }
}
