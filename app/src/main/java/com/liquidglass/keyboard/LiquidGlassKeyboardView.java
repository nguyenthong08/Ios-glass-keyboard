package com.liquidglass.keyboard;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LiquidGlassKeyboardView extends View {

    public interface OnKeyboardActionListener {
        void onKeyCommit(String text);
        void onBackspace();
        void onDeleteWord();
        void onReturn();
        void onGlobe();
        void onMoveCursor(int delta);
        void onToggleTelex(boolean isTelex);
        void onClearClipboard();
        void onSendGif(String text, int style);
        String applyTelexToBuffer(String currentWord, char ch);
        void onApplySuggestion(String word);
    }

    private static final int MODE_KEYBOARD = 0;
    private static final int MODE_EMOJI = 1;
    private static final int MODE_CLIPBOARD = 2;
    private static final int MODE_NUMPAD = 3;

    private static final int LAYER_ALPHA = 0;
    private static final int LAYER_NUM = 1;
    private static final int LAYER_SYM = 2;

    private static final int SHIFT_OFF = 0;
    private static final int SHIFT_ONCE = 1;
    private static final int SHIFT_CAPS = 2;

    private static final String[][] ALPHA_ROWS = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {"SHIFT", "z", "x", "c", "v", "b", "n", "m", "DEL"},
            {"123", "GLOBE", "SPACE", "RETURN"}
    };

    private static final String[][] NUM_ROWS = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"-", "/", ":", ";", "(", ")", "$", "&", "@", "\""},
            {"#+=", ".", ",", "?", "!", "'", "DEL"},
            {"ABC", "GLOBE", "SPACE", "RETURN"}
    };

    private static final String[][] SYM_ROWS = {
            {"[", "]", "{", "}", "#", "%", "^", "*", "+", "="},
            {"_", "\\", "|", "~", "<", ">", "€", "£", "¥", "•"},
            {"123", ".", ",", "?", "!", "'", "DEL"},
            {"ABC", "GLOBE", "SPACE", "RETURN"}
    };

    private static final String[][] NUMPAD_ROWS = {
            {"1", "2", "3"},
            {"4", "5", "6"},
            {"7", "8", "9"},
            {".", "0", "DEL"},
            {"RETURN"}
    };

    private static final String[] EMOJI_STICKERS = {
            "😂", "❤️", "😭", "🥰", "👍", "🔥", "✨",
            "🙏", "😎", "🤔", "🥺", "🎉", "💯", "👀",
            "🤣", "😘", "🥳", "😴", "🫶", "💔", "👏",
            "😮", "😡", "🤩", "😇", "🤗", "🤭", "💀",
            "(づ｡◕‿‿◕｡)づ", "¯\\_(ツ)_/¯", "(つ✧ω✧)つ", "(｡♥‿♥｡)"
    };

    private static final Map<String, String[]> ACCENTS = new HashMap<>();
    static {
        ACCENTS.put("a", new String[]{"a", "á", "à", "ả", "ã", "ạ", "â", "ă"});
        ACCENTS.put("e", new String[]{"e", "é", "è", "ẻ", "ẽ", "ẹ", "ê"});
        ACCENTS.put("o", new String[]{"o", "ó", "ò", "ỏ", "õ", "ọ", "ô", "ơ"});
        ACCENTS.put("u", new String[]{"u", "ú", "ù", "ủ", "ũ", "ụ", "ư"});
        ACCENTS.put("i", new String[]{"i", "í", "ì", "ỉ", "ĩ", "ị"});
        ACCENTS.put("y", new String[]{"y", "ý", "ỳ", "ỷ", "ỹ", "ỵ"});
        ACCENTS.put("d", new String[]{"d", "đ"});
    }

    private static class KeyRect {
        String code;
        final RectF rect = new RectF();
        final RectF shadowRect = new RectF();
        boolean isSpecial;
        boolean isNumRow;
        Shader normalShader;
        Shader pressedShader;
        Shader rimShader;
    }

    private final List<KeyRect> toolbarButtons = new ArrayList<>();
    private final List<KeyRect> gifBarButtons = new ArrayList<>();
    private final List<KeyRect> suggestionButtons = new ArrayList<>();
    private final List<KeyRect> keys = new ArrayList<>();
    private final List<KeyRect> panelItems = new ArrayList<>();
    private List<String> clipboardHistory = new ArrayList<>();
    private String[] activeSuggestions = null;

    private static final int MAX_POINTERS = 5;
    private final int[] pointerIds = {-1, -1, -1, -1, -1};
    private final KeyRect[] pointerKeys = new KeyRect[MAX_POINTERS];

    private OnKeyboardActionListener listener;

    private int viewMode = MODE_KEYBOARD;
    private int currentLayer = LAYER_ALPHA;
    private int shiftState = SHIFT_OFF;
    private boolean isTelexMode = true;
    private boolean isLargeMode = false;
    private boolean isGifBarOpen = false;
    private boolean hapticEnabled = false;
    private int glassAlpha = 215;
    private final StringBuilder gifQuery = new StringBuilder();
    private long lastShiftTime = 0L;
    private String returnLabel = "nhập";

    private KeyRect pressedKey = null;
    private float spaceStartX = 0f;
    private boolean spaceTrackpadMode = false;
    private float delStartX = 0f;
    private boolean delSwipeTriggered = false;

    private String[] activeAccents = null;
    private int selectedAccentIdx = 0;
    private float accentPopupX = 0f;
    private float accentPopupY = 0f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable repeatDeleteRunnable = new Runnable() {
        @Override
        public void run() {
            if (pressedKey != null && "DEL".equals(pressedKey.code) && !delSwipeTriggered) {
                if (isGifBarOpen) {
                    if (gifQuery.length() > 0) {
                        gifQuery.deleteCharAt(gifQuery.length() - 1);
                        invalidate();
                    }
                } else if (listener != null) {
                    listener.onBackspace();
                }
                handler.postDelayed(this, 55);
            }
        }
    };
    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (pressedKey == null || viewMode != MODE_KEYBOARD) return;
            if ("SPACE".equals(pressedKey.code)) {
                spaceTrackpadMode = true;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                invalidate();
                return;
            }
            String lower = pressedKey.code.toLowerCase();
            if (currentLayer == LAYER_ALPHA && ACCENTS.containsKey(lower)) {
                activeAccents = ACCENTS.get(lower);
                selectedAccentIdx = 0;
                accentPopupX = pressedKey.rect.centerX();
                accentPopupY = pressedKey.rect.top;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                invalidate();
            }
        }
    };

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint keyFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint keySpecularPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint keyShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint popupPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path iconPath = new Path();

    private final RectF containerRect = new RectF();
    private final RectF containerRimRect = new RectF();
    private final RectF tempBubbleRect = new RectF();
    private final RectF tempAccentBarRect = new RectF();
    private final RectF tempAccentCellRect = new RectF();
    private final RectF tempGlobeOval = new RectF();
    private Shader containerBgShader;
    private Shader containerRimShader;
    private Shader activeToolbarShader;

    private Typeface sfLightTypeface;
    private Typeface sfRegularTypeface;
    private Typeface sfMediumTypeface;
    private float offsetLightY;
    private float offsetLightLargeY;
    private float offsetRegularY;
    private float offsetNumRowY;
    private float offsetNumpadY;
    private float offsetMediumY;
    private float offsetBubbleY;
    private boolean isDarkMode;
    private float density;
    private float containerRadius;
    private float keyRadius;

    public LiquidGlassKeyboardView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        containerRadius = 24f * density;
        keyRadius = 11f * density;
        isDarkMode = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        loadFonts(context);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setLetterSpacing(-0.025f);
        textPaint.setFontFeatureSettings("tnum");

        recomputeBaselineOffsets();

        keySpecularPaint.setStyle(Paint.Style.STROKE);
        keySpecularPaint.setStrokeWidth(1.1f * density);

        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        iconPaint.setStrokeWidth(1.75f * density);

        keyShadowPaint.setColor(isDarkMode ? Color.argb(75, 0, 0, 0) : Color.argb(38, 15, 23, 42));
    }

    private void recomputeBaselineOffsets() {
        offsetLightY = computeBaselineOffset(sfLightTypeface, 23f * density);
        offsetLightLargeY = computeBaselineOffset(sfLightTypeface, 26f * density);
        offsetRegularY = computeBaselineOffset(sfRegularTypeface, 20.5f * density);
        offsetNumRowY = computeBaselineOffset(sfRegularTypeface, 21.5f * density);
        offsetNumpadY = computeBaselineOffset(sfRegularTypeface, 28f * density);
        offsetMediumY = computeBaselineOffset(sfMediumTypeface, 14.5f * density);
        offsetBubbleY = computeBaselineOffset(sfRegularTypeface, 28f * density);
    }

    private float computeBaselineOffset(Typeface tf, float sizePx) {
        textPaint.setTypeface(tf);
        textPaint.setTextSize(sizePx);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        return -(fm.ascent + fm.descent) / 2f;
    }

    private void loadFonts(Context context) {
        File custom = new File(context.getFilesDir(), "custom_font.ttf");
        if (custom.exists()) {
            try {
                Typeface tf = Typeface.createFromFile(custom);
                sfRegularTypeface = tf;
                sfLightTypeface = tf;
                sfMediumTypeface = tf;
                return;
            } catch (Exception ignored) {
            }
        }
        sfRegularTypeface = tryLoadAssetFont(context,
                "fonts/SF-Pro-Display-Regular.ttf",
                "fonts/SF-Pro-Text-Regular.ttf",
                "fonts/SF-Pro.ttf");
        sfLightTypeface = tryLoadAssetFont(context,
                "fonts/SF-Pro-Display-Light.ttf",
                "fonts/SF-Pro-Display-Regular.ttf",
                "fonts/SF-Pro.ttf");
        sfMediumTypeface = tryLoadAssetFont(context,
                "fonts/SF-Pro-Display-Medium.ttf",
                "fonts/SF-Pro-Text-Medium.ttf",
                "fonts/SF-Pro.ttf");

        if (sfRegularTypeface == null) sfRegularTypeface = Typeface.create("sans-serif", Typeface.NORMAL);
        if (sfLightTypeface == null) sfLightTypeface = Typeface.create("sans-serif-light", Typeface.NORMAL);
        if (sfMediumTypeface == null) sfMediumTypeface = Typeface.create("sans-serif", Typeface.NORMAL);
    }

    public void reloadCustomFont(Context context) {
        loadFonts(context);
        recomputeBaselineOffsets();
    }

    public void applyPreferences(int alpha, boolean haptic) {
        boolean alphaChanged = (this.glassAlpha != alpha);
        this.glassAlpha = Math.max(130, Math.min(250, alpha));
        this.hapticEnabled = haptic;
        if (alphaChanged && getWidth() > 0 && getHeight() > 0) {
            rebuildContainerShaders(getWidth(), getHeight());
            invalidate();
        }
    }

    private Typeface tryLoadAssetFont(Context context, String... paths) {
        for (String p : paths) {
            try {
                return Typeface.createFromAsset(context.getAssets(), p);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    public void setOnKeyboardActionListener(OnKeyboardActionListener listener) {
        this.listener = listener;
    }

    public void setReturnLabel(String label) {
        if (!this.returnLabel.equals(label)) {
            this.returnLabel = label;
            invalidate();
        }
    }

    public void setTelexMode(boolean telex) {
        if (this.isTelexMode != telex) {
            this.isTelexMode = telex;
            invalidate();
        }
    }

    public void setSuggestions(String[] suggestions) {
        this.activeSuggestions = suggestions;
        invalidate();
    }

    public void setInputLayoutMode(boolean isNumberInput, boolean isPassword) {
        int targetMode = isNumberInput ? MODE_NUMPAD : MODE_KEYBOARD;
        boolean changed = (this.viewMode != targetMode) || (this.isLargeMode != isPassword);
        this.viewMode = targetMode;
        this.isLargeMode = isPassword;
        if (isNumberInput || isPassword) {
            currentLayer = LAYER_ALPHA;
            isGifBarOpen = false;
            activeSuggestions = null;
        }
        if (changed) {
            requestLayout();
            if (getWidth() > 0 && getHeight() > 0) {
                layoutAll(getWidth(), getHeight());
            }
            invalidate();
        }
    }

    public void setClipboardHistory(List<String> history) {
        this.clipboardHistory = history != null ? new ArrayList<>(history) : new ArrayList<>();
        if (viewMode == MODE_CLIPBOARD && getWidth() > 0 && getHeight() > 0) {
            layoutPanels(getWidth(), getHeight());
            invalidate();
        }
    }

    public void setAutoShift(boolean cap) {
        if (shiftState != SHIFT_CAPS) {
            int next = cap ? SHIFT_ONCE : SHIFT_OFF;
            if (shiftState != next) {
                shiftState = next;
                invalidate();
            }
        }
    }

    public void cancelPendingTimers() {
        handler.removeCallbacksAndMessages(null);
        clearAllPointers();
        pressedKey = null;
        activeAccents = null;
        spaceTrackpadMode = false;
        delSwipeTriggered = false;
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelPendingTimers();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int dpHeight;
        if (viewMode == MODE_NUMPAD) {
            dpHeight = 316;
        } else if (isLargeMode) {
            dpHeight = 372;
        } else {
            dpHeight = 348;
        }
        setMeasuredDimension(width, Math.round(dpHeight * density));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        containerRect.set(0, 0, w, h);
        containerRimRect.set(1, 1, w - 1, h - 1);
        rebuildContainerShaders(w, h);
        layoutAll(w, h);
    }

    private void rebuildContainerShaders(int w, int h) {
        int a1 = glassAlpha;
        int a2 = Math.min(255, glassAlpha + 18);
        int topBg = isDarkMode ? Color.argb(a1, 28, 30, 36) : Color.argb(a1, 226, 232, 242);
        int botBg = isDarkMode ? Color.argb(a2, 16, 18, 22) : Color.argb(a2, 206, 214, 228);
        containerBgShader = new LinearGradient(0, 0, 0, h, topBg, botBg, Shader.TileMode.CLAMP);
        containerRimShader = new LinearGradient(0, 0, 0, 8 * density,
                isDarkMode ? Color.argb(90, 255, 255, 255) : Color.argb(190, 255, 255, 255),
                Color.TRANSPARENT, Shader.TileMode.CLAMP);
        activeToolbarShader = new LinearGradient(0, 8 * density, 0, 38 * density,
                Color.argb(225, 10, 132, 255), Color.argb(235, 0, 108, 240), Shader.TileMode.CLAMP);
    }

    private void cacheKeyShaders(KeyRect kr) {
        RectF r = kr.rect;
        kr.shadowRect.set(r.left, r.top + 1.2f * density, r.right, r.bottom + 1.5f * density);
        boolean isReturn = "RETURN".equals(kr.code) || "GIF_STYLE_0".equals(kr.code);

        int nTop, nBot, pTop, pBot;
        if (isReturn) {
            nTop = Color.argb(215, 10, 132, 255);
            nBot = Color.argb(235, 0, 108, 240);
            pTop = Color.argb(235, 30, 120, 255);
            pBot = Color.argb(245, 0, 95, 225);
        } else if (kr.isSpecial) {
            if (isDarkMode) {
                nTop = Color.argb(135, 72, 76, 86);
                nBot = Color.argb(120, 54, 57, 66);
                pTop = Color.argb(175, 110, 115, 128);
                pBot = Color.argb(165, 90, 95, 108);
            } else {
                nTop = Color.argb(180, 188, 196, 210);
                nBot = Color.argb(165, 168, 178, 195);
                pTop = Color.argb(225, 245, 248, 255);
                pBot = Color.argb(205, 225, 232, 245);
            }
        } else {
            if (isDarkMode) {
                nTop = Color.argb(160, 96, 100, 112);
                nBot = Color.argb(140, 74, 78, 88);
                pTop = Color.argb(200, 135, 140, 154);
                pBot = Color.argb(185, 110, 115, 128);
            } else {
                nTop = Color.argb(228, 255, 255, 255);
                nBot = Color.argb(195, 242, 246, 252);
                pTop = Color.argb(245, 255, 255, 255);
                pBot = Color.argb(220, 240, 245, 255);
            }
        }

        kr.normalShader = new LinearGradient(r.left, r.top, r.left, r.bottom, nTop, nBot, Shader.TileMode.CLAMP);
        kr.pressedShader = new LinearGradient(r.left, r.top, r.left, r.bottom, pTop, pBot, Shader.TileMode.CLAMP);

        int rimTop = isDarkMode ? Color.argb(115, 255, 255, 255) : Color.argb(235, 255, 255, 255);
        int rimBot = isDarkMode ? Color.argb(24, 255, 255, 255) : Color.argb(85, 255, 255, 255);
        kr.rimShader = new LinearGradient(r.left, r.top, r.right, r.bottom, rimTop, rimBot, Shader.TileMode.CLAMP);
    }

    private void layoutAll(int w, int h) {
        layoutToolbar(w);
        layoutGifBar(w);
        layoutSuggestionBar(w);
        layoutKeys(w, h);
        layoutPanels(w, h);
    }

    private void layoutToolbar(int w) {
        toolbarButtons.clear();
        if (viewMode == MODE_NUMPAD) return;
        float padX = 8f * density;
        float top = 8f * density;
        float barH = 30f * density;
        float gap = 6f * density;
        float btnW = (w - padX * 2 - gap * 3) / 4f;

        String[] ids = {"BTN_EMOJI", "BTN_GIF", "BTN_CLIP", "BTN_LANG"};
        for (int i = 0; i < 4; i++) {
            KeyRect kr = new KeyRect();
            kr.code = ids[i];
            kr.isSpecial = true;
            float left = padX + i * (btnW + gap);
            kr.rect.set(left, top, left + btnW, top + barH);
            cacheKeyShaders(kr);
            toolbarButtons.add(kr);
        }
    }

    private void layoutSuggestionBar(int w) {
        suggestionButtons.clear();
        if (viewMode == MODE_NUMPAD) return;
        float padX = 8f * density;
        float top = 8f * density;
        float barH = 30f * density;
        float gap = 6f * density;
        float closeW = 34f * density;
        float btnW = (w - padX * 2 - closeW - gap * 3) / 3f;

        for (int i = 0; i < 3; i++) {
            KeyRect kr = new KeyRect();
            kr.code = "SUG_" + i;
            kr.isSpecial = false;
            float left = padX + i * (btnW + gap);
            kr.rect.set(left, top, left + btnW, top + barH);
            cacheKeyShaders(kr);
            suggestionButtons.add(kr);
        }
        KeyRect close = new KeyRect();
        close.code = "SUG_CLOSE";
        close.isSpecial = true;
        close.rect.set(w - padX - closeW, top, w - padX, top + barH);
        cacheKeyShaders(close);
        suggestionButtons.add(close);
    }

    private void layoutGifBar(int w) {
        gifBarButtons.clear();
        if (viewMode == MODE_NUMPAD) return;
        float padX = 8f * density;
        float top = 8f * density;
        float barH = 30f * density;
        float gap = 5f * density;

        float closeW = 30f * density;
        float styleW = 54f * density;
        float inputW = w - padX * 2 - closeW - styleW * 3 - gap * 4;

        float x = padX;
        KeyRect input = new KeyRect();
        input.code = "GIF_INPUT";
        input.isSpecial = false;
        input.rect.set(x, top, x + inputW, top + barH);
        cacheKeyShaders(input);
        gifBarButtons.add(input);
        x += inputW + gap;

        String[] styles = {"GIF_STYLE_0", "GIF_STYLE_1", "GIF_STYLE_2"};
        for (String st : styles) {
            KeyRect kr = new KeyRect();
            kr.code = st;
            kr.isSpecial = true;
            kr.rect.set(x, top, x + styleW, top + barH);
            cacheKeyShaders(kr);
            gifBarButtons.add(kr);
            x += styleW + gap;
        }

        KeyRect close = new KeyRect();
        close.code = "GIF_CLOSE";
        close.isSpecial = true;
        close.rect.set(x, top, x + closeW, top + barH);
        cacheKeyShaders(close);
        gifBarButtons.add(close);
    }

    private void layoutKeys(int w, int h) {
        keys.clear();
        if (viewMode == MODE_NUMPAD) {
            layoutNumpad(w, h);
            return;
        }

        String[][] rows = currentLayer == LAYER_ALPHA ? ALPHA_ROWS
                : (currentLayer == LAYER_NUM ? NUM_ROWS : SYM_ROWS);

        float sidePad = 4f * density;
        float topPad = 46f * density;
        float bottomPad = 12f * density;
        float rowGap = 8f * density;
        float keyGap = 5.5f * density;

        boolean hasNumRow = (currentLayer == LAYER_ALPHA && rows.length == 5);
        float numRowH = hasNumRow ? 46f * density : 0f;
        float numRowSpace = hasNumRow ? (numRowH + rowGap) : 0f;
        int mainRowCount = hasNumRow ? 4 : rows.length;

        float usableH = h - topPad - bottomPad - numRowSpace - rowGap * (mainRowCount - 1);
        float rowH = usableH / mainRowCount;
        float unitW = (w - sidePad * 2 - keyGap * 9) / 10f;

        float currentY = topPad;
        for (int r = 0; r < rows.length; r++) {
            String[] row = rows[r];
            float thisRowH = (hasNumRow && r == 0) ? numRowH : rowH;
            boolean isBottomRow = (r == rows.length - 1);
            boolean isShiftRow = (r == rows.length - 2);

            if (isBottomRow) {
                float[] weights = {1.3f, 1.2f, 5.0f, 2.5f};
                float totalGap = keyGap * (row.length - 1);
                float availW = w - sidePad * 2 - totalGap;
                float x = sidePad;
                for (int c = 0; c < row.length; c++) {
                    float kw = availW * (weights[c] / 10f);
                    KeyRect kr = new KeyRect();
                    kr.code = row[c];
                    kr.isSpecial = !"SPACE".equals(kr.code);
                    kr.rect.set(x, currentY, x + kw, currentY + thisRowH);
                    cacheKeyShaders(kr);
                    keys.add(kr);
                    x += kw + keyGap;
                }
            } else if (isShiftRow) {
                float specialW = unitW * 1.38f;
                int midCount = row.length - 2;
                float midTotalW = w - sidePad * 2 - specialW * 2 - keyGap * (row.length - 1);
                float midW = midTotalW / midCount;
                float x = sidePad;
                for (int c = 0; c < row.length; c++) {
                    float kw = (c == 0 || c == row.length - 1) ? specialW : midW;
                    KeyRect kr = new KeyRect();
                    kr.code = row[c];
                    kr.isSpecial = (c == 0 || c == row.length - 1);
                    kr.rect.set(x, currentY, x + kw, currentY + thisRowH);
                    cacheKeyShaders(kr);
                    keys.add(kr);
                    x += kw + keyGap;
                }
            } else {
                float totalW = row.length * unitW + (row.length - 1) * keyGap;
                float x = (w - totalW) / 2f;
                for (String code : row) {
                    KeyRect kr = new KeyRect();
                    kr.code = code;
                    kr.isSpecial = false;
                    kr.isNumRow = (hasNumRow && r == 0);
                    kr.rect.set(x, currentY, x + unitW, currentY + thisRowH);
                    cacheKeyShaders(kr);
                    keys.add(kr);
                    x += unitW + keyGap;
                }
            }
            currentY += thisRowH + rowGap;
        }
    }

    private void layoutNumpad(int w, int h) {
        float sidePad = 10f * density;
        float topPad = 12f * density;
        float bottomPad = 14f * density;
        float gap = 8f * density;

        int rows = NUMPAD_ROWS.length;
        float usableH = h - topPad - bottomPad - gap * (rows - 1);
        float rowH = usableH / rows;
        float colW = (w - sidePad * 2 - gap * 2) / 3f;

        for (int r = 0; r < rows; r++) {
            float y = topPad + r * (rowH + gap);
            String[] row = NUMPAD_ROWS[r];
            if (row.length == 1) {
                KeyRect kr = new KeyRect();
                kr.code = row[0];
                kr.isSpecial = true;
                kr.rect.set(sidePad, y, w - sidePad, y + rowH);
                cacheKeyShaders(kr);
                keys.add(kr);
            } else {
                for (int c = 0; c < row.length; c++) {
                    KeyRect kr = new KeyRect();
                    kr.code = row[c];
                    kr.isSpecial = "DEL".equals(kr.code) || ".".equals(kr.code);
                    float x = sidePad + c * (colW + gap);
                    kr.rect.set(x, y, x + colW, y + rowH);
                    cacheKeyShaders(kr);
                    keys.add(kr);
                }
            }
        }
    }

    private void layoutPanels(int w, int h) {
        panelItems.clear();
        float topPad = 48f * density;
        float bottomPad = 12f * density;
        float sidePad = 8f * density;
        float footerH = 40f * density;

        if (viewMode == MODE_EMOJI) {
            float gridH = h - topPad - bottomPad - footerH - 8f * density;
            int cols = 7;
            int rows = 4;
            float gap = 5f * density;
            float cellW = (w - sidePad * 2 - gap * (cols - 1)) / cols;
            float cellH = (gridH - gap * (rows - 1)) / rows;
            for (int i = 0; i < 28; i++) {
                int r = i / cols;
                int c = i % cols;
                KeyRect kr = new KeyRect();
                kr.code = EMOJI_STICKERS[i];
                float x = sidePad + c * (cellW + gap);
                float y = topPad + r * (cellH + gap);
                kr.rect.set(x, y, x + cellW, y + cellH);
                cacheKeyShaders(kr);
                panelItems.add(kr);
            }
            float fy = h - bottomPad - footerH;
            float abcW = 64f * density;
            float delW = 64f * density;
            float stickerArea = w - sidePad * 2 - abcW - delW - gap * 5;
            float sw = stickerArea / 4f;

            KeyRect abc = new KeyRect();
            abc.code = "BACK_ABC";
            abc.isSpecial = true;
            abc.rect.set(sidePad, fy, sidePad + abcW, fy + footerH);
            cacheKeyShaders(abc);
            panelItems.add(abc);

            for (int s = 0; s < 4; s++) {
                KeyRect st = new KeyRect();
                st.code = EMOJI_STICKERS[28 + s];
                float sx = sidePad + abcW + gap + s * (sw + gap);
                st.rect.set(sx, fy, sx + sw, fy + footerH);
                cacheKeyShaders(st);
                panelItems.add(st);
            }

            KeyRect del = new KeyRect();
            del.code = "DEL";
            del.isSpecial = true;
            del.rect.set(w - sidePad - delW, fy, w - sidePad, fy + footerH);
            cacheKeyShaders(del);
            panelItems.add(del);
        } else if (viewMode == MODE_CLIPBOARD) {
            float listH = h - topPad - bottomPad - footerH - 8f * density;
            int maxShow = Math.min(4, clipboardHistory.size());
            float gap = 6f * density;
            float itemH = (listH - gap * 3) / 4f;
            for (int i = 0; i < maxShow; i++) {
                KeyRect kr = new KeyRect();
                kr.code = "CLIP_" + i;
                float y = topPad + i * (itemH + gap);
                kr.rect.set(sidePad, y, w - sidePad, y + itemH);
                cacheKeyShaders(kr);
                panelItems.add(kr);
            }
            float fy = h - bottomPad - footerH;
            KeyRect abc = new KeyRect();
            abc.code = "BACK_ABC";
            abc.isSpecial = true;
            abc.rect.set(sidePad, fy, sidePad + 90f * density, fy + footerH);
            cacheKeyShaders(abc);
            panelItems.add(abc);

            KeyRect clr = new KeyRect();
            clr.code = "CLEAR_CLIP";
            clr.isSpecial = true;
            clr.rect.set(w - sidePad - 110f * density, fy, w - sidePad, fy + footerH);
            cacheKeyShaders(clr);
            panelItems.add(clr);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        bgPaint.setShader(containerBgShader);
        canvas.drawRoundRect(containerRect, containerRadius, containerRadius, bgPaint);

        keySpecularPaint.setShader(containerRimShader);
        canvas.drawRoundRect(containerRimRect, containerRadius, containerRadius, keySpecularPaint);

        if (viewMode != MODE_NUMPAD) {
            if (isGifBarOpen) {
                drawGifBar(canvas);
            } else if (activeSuggestions != null && !isLargeMode && viewMode == MODE_KEYBOARD) {
                drawSuggestionBar(canvas);
            } else {
                drawToolbar(canvas);
            }
        }

        if (viewMode == MODE_KEYBOARD || viewMode == MODE_NUMPAD) {
            for (int i = 0, n = keys.size(); i < n; i++) {
                KeyRect kr = keys.get(i);
                drawLiquidGlassKey(canvas, kr, isKeyActive(kr));
            }
            if (viewMode == MODE_KEYBOARD) {
                if (activeAccents != null && activeAccents.length > 0) {
                    drawAccentPopup(canvas);
                } else if (pressedKey != null && !pressedKey.isSpecial && !"SPACE".equals(pressedKey.code)) {
                    drawKeyPreviewBubble(canvas, pressedKey);
                }
            }
        } else if (viewMode == MODE_EMOJI) {
            drawEmojiPanel(canvas);
        } else if (viewMode == MODE_CLIPBOARD) {
            drawClipboardPanel(canvas);
        }
    }

    private boolean isKeyActive(KeyRect kr) {
        if (kr == pressedKey) return true;
        for (int i = 0; i < MAX_POINTERS; i++) {
            if (pointerIds[i] != -1 && pointerKeys[i] == kr) return true;
        }
        return false;
    }

    private void drawSuggestionBar(Canvas canvas) {
        textPaint.setTypeface(sfMediumTypeface);
        textPaint.setTextSize(13f * density);
        float dy = -((textPaint.ascent() + textPaint.descent()) / 2f);

        for (int i = 0, n = suggestionButtons.size(); i < n; i++) {
            KeyRect sb = suggestionButtons.get(i);
            keyFillPaint.setShader(sb == pressedKey ? sb.pressedShader : sb.normalShader);
            canvas.drawRoundRect(sb.rect, 15f * density, 15f * density, keyFillPaint);

            keySpecularPaint.setShader(sb.rimShader);
            canvas.drawRoundRect(sb.rect, 15f * density, 15f * density, keySpecularPaint);

            String label = "";
            if ("SUG_CLOSE".equals(sb.code)) {
                label = "⚡";
            } else {
                int idx = Integer.parseInt(sb.code.substring(4));
                if (activeSuggestions != null && idx < activeSuggestions.length && activeSuggestions[idx] != null) {
                    label = activeSuggestions[idx];
                }
            }
            textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(18, 20, 26));
            canvas.drawText(label, sb.rect.centerX(), sb.rect.centerY() + dy, textPaint);
        }
    }

    private void drawToolbar(Canvas canvas) {
        textPaint.setTypeface(sfMediumTypeface);
        textPaint.setTextSize(11.5f * density);
        float toolbarOffsetY = -((textPaint.ascent() + textPaint.descent()) / 2f);

        for (int i = 0, n = toolbarButtons.size(); i < n; i++) {
            KeyRect tb = toolbarButtons.get(i);
            boolean active = ("BTN_EMOJI".equals(tb.code) && viewMode == MODE_EMOJI)
                    || ("BTN_CLIP".equals(tb.code) && viewMode == MODE_CLIPBOARD);
            keyFillPaint.setShader(active ? activeToolbarShader : (tb == pressedKey ? tb.pressedShader : tb.normalShader));
            canvas.drawRoundRect(tb.rect, 15f * density, 15f * density, keyFillPaint);

            keySpecularPaint.setShader(tb.rimShader);
            canvas.drawRoundRect(tb.rect, 15f * density, 15f * density, keySpecularPaint);

            String label;
            if ("BTN_EMOJI".equals(tb.code)) label = "😊 Nhãn";
            else if ("BTN_GIF".equals(tb.code)) label = "🎞️ GIF";
            else if ("BTN_CLIP".equals(tb.code)) label = "📋 Nhớ tạm";
            else label = isTelexMode ? "Việt" : "Anh";

            textPaint.setColor(active ? Color.WHITE : (isDarkMode ? Color.rgb(240, 242, 248) : Color.rgb(22, 24, 30)));
            canvas.drawText(label, tb.rect.centerX(), tb.rect.centerY() + toolbarOffsetY, textPaint);
        }
    }

    private void drawGifBar(Canvas canvas) {
        textPaint.setTypeface(sfMediumTypeface);
        textPaint.setTextSize(11.5f * density);
        float dy = -((textPaint.ascent() + textPaint.descent()) / 2f);

        for (int i = 0, n = gifBarButtons.size(); i < n; i++) {
            KeyRect gb = gifBarButtons.get(i);
            keyFillPaint.setShader(gb == pressedKey ? gb.pressedShader : gb.normalShader);
            canvas.drawRoundRect(gb.rect, 15f * density, 15f * density, keyFillPaint);

            keySpecularPaint.setShader(gb.rimShader);
            canvas.drawRoundRect(gb.rect, 15f * density, 15f * density, keySpecularPaint);

            String label;
            if ("GIF_INPUT".equals(gb.code)) {
                label = gifQuery.length() == 0 ? "🔍 Gõ chữ tạo GIF..." : ("🔍 " + gifQuery);
                textPaint.setColor(gifQuery.length() == 0
                        ? (isDarkMode ? Color.argb(160, 220, 224, 232) : Color.argb(160, 40, 44, 52))
                        : (isDarkMode ? Color.WHITE : Color.rgb(18, 20, 26)));
            } else if ("GIF_STYLE_0".equals(gb.code)) {
                label = "✨ Kính";
                textPaint.setColor(Color.WHITE);
            } else if ("GIF_STYLE_1".equals(gb.code)) {
                label = "🔥 Nhảy";
                textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(18, 20, 26));
            } else if ("GIF_STYLE_2".equals(gb.code)) {
                label = "💖 Tim";
                textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(18, 20, 26));
            } else {
                label = "✕";
                textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(18, 20, 26));
            }
            canvas.drawText(label, gb.rect.centerX(), gb.rect.centerY() + dy, textPaint);
        }
    }

    private void drawEmojiPanel(Canvas canvas) {
        for (int i = 0, n = panelItems.size(); i < n; i++) {
            KeyRect kr = panelItems.get(i);
            if ("BACK_ABC".equals(kr.code) || "DEL".equals(kr.code)) {
                drawLiquidGlassKey(canvas, kr, kr == pressedKey);
            } else {
                keyFillPaint.setShader(kr == pressedKey ? kr.pressedShader : kr.normalShader);
                canvas.drawRoundRect(kr.rect, 10f * density, 10f * density, keyFillPaint);

                textPaint.setTypeface(sfRegularTypeface);
                textPaint.setTextSize(kr.code.length() > 3 ? 10.5f * density : 22f * density);
                textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(20, 22, 28));
                float dy = -(textPaint.ascent() + textPaint.descent()) / 2f;
                canvas.drawText(kr.code, kr.rect.centerX(), kr.rect.centerY() + dy, textPaint);
            }
        }
    }

    private void drawClipboardPanel(Canvas canvas) {
        if (clipboardHistory.isEmpty()) {
            textPaint.setTypeface(sfRegularTypeface);
            textPaint.setTextSize(14f * density);
            textPaint.setColor(isDarkMode ? Color.argb(180, 220, 224, 232) : Color.argb(180, 40, 44, 52));
            canvas.drawText("Chưa có nội dung sao chép gần đây", getWidth() / 2f, getHeight() / 2f, textPaint);
        }
        for (int i = 0, n = panelItems.size(); i < n; i++) {
            KeyRect kr = panelItems.get(i);
            if ("BACK_ABC".equals(kr.code) || "CLEAR_CLIP".equals(kr.code)) {
                drawLiquidGlassKey(canvas, kr, kr == pressedKey);
            } else if (kr.code.startsWith("CLIP_")) {
                int idx = Integer.parseInt(kr.code.substring(5));
                String text = idx < clipboardHistory.size() ? clipboardHistory.get(idx) : "";
                if (text.length() > 38) text = text.substring(0, 38) + "...";

                keyFillPaint.setShader(kr == pressedKey ? kr.pressedShader : kr.normalShader);
                canvas.drawRoundRect(kr.rect, keyRadius, keyRadius, keyFillPaint);

                keySpecularPaint.setShader(kr.rimShader);
                canvas.drawRoundRect(kr.rect, keyRadius, keyRadius, keySpecularPaint);

                textPaint.setTypeface(sfRegularTypeface);
                textPaint.setTextSize(14f * density);
                textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(20, 22, 28));
                float dy = -(textPaint.ascent() + textPaint.descent()) / 2f;
                canvas.drawText(text, kr.rect.centerX(), kr.rect.centerY() + dy, textPaint);
            }
        }
    }

    private void drawLiquidGlassKey(Canvas canvas, KeyRect kr, boolean isPressed) {
        RectF r = kr.rect;
        boolean isReturn = "RETURN".equals(kr.code);
        boolean isShiftActive = "SHIFT".equals(kr.code) && shiftState != SHIFT_OFF;
        float rad = (viewMode == MODE_NUMPAD) ? 14f * density : keyRadius;

        canvas.drawRoundRect(kr.shadowRect, rad, rad, keyShadowPaint);

        if (isShiftActive) {
            keyFillPaint.setShader(null);
            keyFillPaint.setColor(isDarkMode ? Color.argb(230, 240, 244, 250) : Color.WHITE);
        } else {
            keyFillPaint.setShader(isPressed ? kr.pressedShader : kr.normalShader);
        }
        canvas.drawRoundRect(r, rad, rad, keyFillPaint);

        keySpecularPaint.setShader(kr.rimShader);
        canvas.drawRoundRect(r, rad, rad, keySpecularPaint);

        int fgColor;
        if (isReturn) {
            fgColor = Color.WHITE;
        } else if (isShiftActive && isDarkMode) {
            fgColor = Color.rgb(20, 22, 28);
        } else {
            fgColor = isDarkMode ? Color.rgb(246, 248, 252) : Color.rgb(18, 20, 26);
        }

        if ("SHIFT".equals(kr.code)) {
            drawShiftIcon(canvas, r.centerX(), r.centerY(), fgColor);
            return;
        }
        if ("DEL".equals(kr.code)) {
            drawBackspaceIcon(canvas, r.centerX(), r.centerY(), fgColor);
            return;
        }
        if ("GLOBE".equals(kr.code)) {
            drawGlobeIcon(canvas, r.centerX(), r.centerY(), fgColor);
            return;
        }

        String label = getDisplayLabel(kr.code);
        boolean isWord = label.length() > 1 && !"SPACE".equals(kr.code);
        boolean isLowerAlpha = currentLayer == LAYER_ALPHA && !isWord && !kr.isNumRow
                && shiftState == SHIFT_OFF && !"SPACE".equals(kr.code);

        float offsetY;
        if (viewMode == MODE_NUMPAD && !isWord) {
            textPaint.setTypeface(sfRegularTypeface);
            textPaint.setTextSize(28f * density);
            offsetY = offsetNumpadY;
        } else if (isWord || "SPACE".equals(kr.code)) {
            textPaint.setTypeface(sfMediumTypeface);
            textPaint.setTextSize(viewMode == MODE_NUMPAD ? 17.5f * density : 14.5f * density);
            offsetY = offsetMediumY;
        } else if (kr.isNumRow) {
            textPaint.setTypeface(sfRegularTypeface);
            textPaint.setTextSize(21.5f * density);
            offsetY = offsetNumRowY;
        } else if (isLowerAlpha) {
            textPaint.setTypeface(sfLightTypeface);
            textPaint.setTextSize(isLargeMode ? 26f * density : 23f * density);
            offsetY = isLargeMode ? offsetLightLargeY : offsetLightY;
        } else {
            textPaint.setTypeface(sfRegularTypeface);
            textPaint.setTextSize(isLargeMode ? 23f * density : 20.5f * density);
            offsetY = offsetRegularY;
        }

        textPaint.setColor(fgColor);
        canvas.drawText(label, r.centerX(), r.centerY() + offsetY, textPaint);
    }

    private void drawShiftIcon(Canvas canvas, float cx, float cy, int color) {
        iconPaint.setColor(color);
        iconPaint.setStyle(shiftState == SHIFT_OFF ? Paint.Style.STROKE : Paint.Style.FILL_AND_STROKE);
        float s = 8.5f * density;
        iconPath.reset();
        iconPath.moveTo(cx, cy - s);
        iconPath.lineTo(cx + s, cy + 0.5f * density);
        iconPath.lineTo(cx + 4.2f * density, cy + 0.5f * density);
        iconPath.lineTo(cx + 4.2f * density, cy + s * 0.72f);
        iconPath.lineTo(cx - 4.2f * density, cy + s * 0.72f);
        iconPath.lineTo(cx - 4.2f * density, cy + 0.5f * density);
        iconPath.lineTo(cx - s, cy + 0.5f * density);
        iconPath.close();
        canvas.drawPath(iconPath, iconPaint);

        if (shiftState == SHIFT_CAPS) {
            iconPaint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(cx - 4.5f * density, cy + s * 1.05f, cx + 4.5f * density, cy + s * 1.05f, iconPaint);
        }
    }

    private void drawBackspaceIcon(Canvas canvas, float cx, float cy, int color) {
        iconPaint.setColor(color);
        iconPaint.setStyle(Paint.Style.STROKE);
        float w = 10.5f * density;
        float h = 7.2f * density;
        iconPath.reset();
        iconPath.moveTo(cx - w, cy);
        iconPath.lineTo(cx - w * 0.35f, cy - h);
        iconPath.lineTo(cx + w, cy - h);
        iconPath.lineTo(cx + w, cy + h);
        iconPath.lineTo(cx - w * 0.35f, cy + h);
        iconPath.close();
        canvas.drawPath(iconPath, iconPaint);

        float xOff = 2.6f * density;
        float xSize = 3.2f * density;
        canvas.drawLine(cx + xOff - xSize, cy - xSize, cx + xOff + xSize, cy + xSize, iconPaint);
        canvas.drawLine(cx + xOff + xSize, cy - xSize, cx + xOff - xSize, cy + xSize, iconPaint);
    }

    private void drawGlobeIcon(Canvas canvas, float cx, float cy, int color) {
        iconPaint.setColor(color);
        iconPaint.setStyle(Paint.Style.STROKE);
        float r = 9f * density;
        canvas.drawCircle(cx, cy, r, iconPaint);
        tempGlobeOval.set(cx - r * 0.45f, cy - r, cx + r * 0.45f, cy + r);
        canvas.drawOval(tempGlobeOval, iconPaint);
        canvas.drawLine(cx - r, cy, cx + r, cy, iconPaint);
        canvas.drawLine(cx - r * 0.85f, cy - r * 0.45f, cx + r * 0.85f, cy - r * 0.45f, iconPaint);
        canvas.drawLine(cx - r * 0.85f, cy + r * 0.45f, cx + r * 0.85f, cy + r * 0.45f, iconPaint);
    }

    private void drawKeyPreviewBubble(Canvas canvas, KeyRect kr) {
        float bw = kr.rect.width() * 1.32f;
        float bh = kr.rect.height() * 1.25f;
        float cx = kr.rect.centerX();
        float top = Math.max(2f * density, kr.rect.top - bh - 6f * density);
        tempBubbleRect.set(cx - bw / 2f, top, cx + bw / 2f, top + bh);

        popupPaint.setColor(isDarkMode ? Color.argb(245, 78, 82, 92) : Color.argb(250, 255, 255, 255));
        canvas.drawRoundRect(tempBubbleRect, 14f * density, 14f * density, popupPaint);

        keySpecularPaint.setShader(kr.rimShader);
        canvas.drawRoundRect(tempBubbleRect, 14f * density, 14f * density, keySpecularPaint);

        textPaint.setTypeface(sfRegularTypeface);
        textPaint.setTextSize(28f * density);
        textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(18, 20, 26));
        canvas.drawText(getDisplayLabel(kr.code), tempBubbleRect.centerX(),
                tempBubbleRect.centerY() + offsetBubbleY, textPaint);
    }

    private void drawAccentPopup(Canvas canvas) {
        float cellW = 34f * density;
        float cellH = 44f * density;
        float totalW = activeAccents.length * cellW + 12f * density;
        float left = Math.max(8f * density, Math.min(getWidth() - totalW - 8f * density, accentPopupX - totalW / 2f));
        float top = Math.max(4f * density, accentPopupY - cellH - 8f * density);

        tempAccentBarRect.set(left, top, left + totalW, top + cellH);
        popupPaint.setColor(isDarkMode ? Color.argb(248, 56, 60, 70) : Color.argb(252, 255, 255, 255));
        canvas.drawRoundRect(tempAccentBarRect, 14f * density, 14f * density, popupPaint);

        textPaint.setTypeface(sfRegularTypeface);
        textPaint.setTextSize(20f * density);
        float dy = -(textPaint.ascent() + textPaint.descent()) / 2f;

        for (int i = 0; i < activeAccents.length; i++) {
            float cx = left + 6f * density + i * cellW;
            tempAccentCellRect.set(cx, top + 4f * density, cx + cellW, top + cellH - 4f * density);
            if (i == selectedAccentIdx) {
                popupPaint.setColor(Color.rgb(10, 132, 255));
                canvas.drawRoundRect(tempAccentCellRect, 9f * density, 9f * density, popupPaint);
                textPaint.setColor(Color.WHITE);
            } else {
                textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(18, 20, 26));
            }
            String ch = (shiftState != SHIFT_OFF) ? activeAccents[i].toUpperCase() : activeAccents[i];
            canvas.drawText(ch, tempAccentCellRect.centerX(), tempAccentCellRect.centerY() + dy, textPaint);
        }
    }

    private String getDisplayLabel(String code) {
        switch (code) {
            case "SPACE":
                if (spaceTrackpadMode) return "‹  con trỏ  ›";
                if (isGifBarOpen) return "dấu cách (GIF)";
                if (isLargeMode) return "dấu cách • Mật khẩu";
                return isTelexMode ? "dấu cách • Việt" : "dấu cách • Anh";
            case "RETURN":
                return isGifBarOpen ? "tạo GIF" : returnLabel;
            case "BACK_ABC":
                return "ABC";
            case "CLEAR_CLIP":
                return "Xóa hết";
            default:
                if (currentLayer == LAYER_ALPHA && code.length() == 1 && shiftState != SHIFT_OFF) {
                    return code.toUpperCase();
                }
                return code;
        }
    }

    private void setPointerKey(int pointerId, KeyRect kr) {
        for (int i = 0; i < MAX_POINTERS; i++) {
            if (pointerIds[i] == pointerId || pointerIds[i] == -1) {
                pointerIds[i] = pointerId;
                pointerKeys[i] = kr;
                return;
            }
        }
        pointerIds[0] = pointerId;
        pointerKeys[0] = kr;
    }

    private KeyRect popPointerKey(int pointerId) {
        for (int i = 0; i < MAX_POINTERS; i++) {
            if (pointerIds[i] == pointerId) {
                KeyRect kr = pointerKeys[i];
                pointerIds[i] = -1;
                pointerKeys[i] = null;
                return kr;
            }
        }
        return null;
    }

    private void clearAllPointers() {
        for (int i = 0; i < MAX_POINTERS; i++) {
            pointerIds[i] = -1;
            pointerKeys[i] = null;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int idx = event.getActionIndex();
        int pointerId = event.getPointerId(idx);
        float x = event.getX(idx);
        float y = event.getY(idx);

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                clearAllPointers();
                activeAccents = null;
                spaceTrackpadMode = false;
                delSwipeTriggered = false;
            case MotionEvent.ACTION_POINTER_DOWN:
                handler.removeCallbacks(longPressRunnable);
                handler.removeCallbacks(repeatDeleteRunnable);

                KeyRect hit = findTouchTarget(x, y);
                if (hit != null) {
                    setPointerKey(pointerId, hit);
                    pressedKey = hit;
                    if (hapticEnabled) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    }
                    if ("DEL".equals(hit.code)) {
                        delStartX = x;
                        delSwipeTriggered = false;
                        if (isGifBarOpen) {
                            if (gifQuery.length() > 0) gifQuery.deleteCharAt(gifQuery.length() - 1);
                        } else if (listener != null) {
                            listener.onBackspace();
                        }
                        handler.postDelayed(repeatDeleteRunnable, 320);
                    } else if (action == MotionEvent.ACTION_DOWN && viewMode == MODE_KEYBOARD) {
                        if ("SPACE".equals(hit.code) && !isGifBarOpen) {
                            spaceStartX = x;
                            handler.postDelayed(longPressRunnable, 300);
                        } else if (!hit.isSpecial && !hit.isNumRow) {
                            handler.postDelayed(longPressRunnable, 320);
                        }
                    }
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (pressedKey != null && "DEL".equals(pressedKey.code) && !delSwipeTriggered && !isGifBarOpen) {
                    float mx = event.getX(0);
                    if (delStartX - mx > 38f * density) {
                        delSwipeTriggered = true;
                        handler.removeCallbacks(repeatDeleteRunnable);
                        if (listener != null) listener.onDeleteWord();
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        return true;
                    }
                }
                if (spaceTrackpadMode && listener != null) {
                    float mx = event.getX(0);
                    float dx = mx - spaceStartX;
                    float step = 18f * density;
                    if (Math.abs(dx) >= step) {
                        int delta = (int) (dx / step);
                        listener.onMoveCursor(delta);
                        spaceStartX += delta * step;
                    }
                    return true;
                }
                if (activeAccents != null) {
                    float mx = event.getX(0);
                    float cellW = 34f * density;
                    float totalW = activeAccents.length * cellW + 12f * density;
                    float left = Math.max(8f * density, Math.min(getWidth() - totalW - 8f * density, accentPopupX - totalW / 2f));
                    int aIdx = Math.max(0, Math.min(activeAccents.length - 1, (int) ((mx - left - 6f * density) / cellW)));
                    if (aIdx != selectedAccentIdx) {
                        selectedAccentIdx = aIdx;
                        invalidate();
                    }
                    return true;
                }
                return true;

            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
                handler.removeCallbacks(longPressRunnable);
                handler.removeCallbacks(repeatDeleteRunnable);

                KeyRect released = popPointerKey(pointerId);
                if (activeAccents != null) {
                    String chosen = activeAccents[selectedAccentIdx];
                    if (shiftState != SHIFT_OFF) chosen = chosen.toUpperCase();
                    commitTextTarget(chosen);
                    if (shiftState == SHIFT_ONCE) shiftState = SHIFT_OFF;
                    activeAccents = null;
                } else if (!spaceTrackpadMode && !delSwipeTriggered && released != null) {
                    handleTargetRelease(released);
                }

                if (action == MotionEvent.ACTION_UP) {
                    clearAllPointers();
                    pressedKey = null;
                    spaceTrackpadMode = false;
                    delSwipeTriggered = false;
                } else if (pressedKey == released) {
                    pressedKey = null;
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressRunnable);
                handler.removeCallbacks(repeatDeleteRunnable);
                clearAllPointers();
                pressedKey = null;
                activeAccents = null;
                spaceTrackpadMode = false;
                delSwipeTriggered = false;
                invalidate();
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void commitTextTarget(String out) {
        if (isGifBarOpen) {
            if (out.length() == 1 && Character.isLetter(out.charAt(0)) && listener != null && isTelexMode) {
                int spaceIdx = gifQuery.lastIndexOf(" ");
                String word = spaceIdx >= 0 ? gifQuery.substring(spaceIdx + 1) : gifQuery.toString();
                if (!word.isEmpty()) {
                    String res = listener.applyTelexToBuffer(word, out.charAt(0));
                    if (res != null) {
                        gifQuery.delete(spaceIdx + 1, gifQuery.length());
                        gifQuery.append(res);
                        return;
                    }
                }
            }
            if (gifQuery.length() < 24) {
                gifQuery.append(out);
            }
        } else if (listener != null) {
            listener.onKeyCommit(out);
        }
    }

    private void handleTargetRelease(KeyRect kr) {
        String code = kr.code;
        if ("SUG_CLOSE".equals(code)) {
            activeSuggestions = null;
            return;
        }
        if (code.startsWith("SUG_")) {
            int idx = Integer.parseInt(code.substring(4));
            if (activeSuggestions != null && idx < activeSuggestions.length && activeSuggestions[idx] != null && listener != null) {
                listener.onApplySuggestion(activeSuggestions[idx]);
            }
            return;
        }
        if ("BTN_EMOJI".equals(code)) {
            viewMode = (viewMode == MODE_EMOJI) ? MODE_KEYBOARD : MODE_EMOJI;
            layoutAll(getWidth(), getHeight());
            return;
        }
        if ("BTN_GIF".equals(code)) {
            isGifBarOpen = true;
            viewMode = MODE_KEYBOARD;
            layoutAll(getWidth(), getHeight());
            return;
        }
        if ("GIF_CLOSE".equals(code)) {
            isGifBarOpen = false;
            gifQuery.setLength(0);
            return;
        }
        if ("GIF_INPUT".equals(code)) {
            return;
        }
        if (code.startsWith("GIF_STYLE_")) {
            int style = Integer.parseInt(code.substring(10));
            if (listener != null) {
                listener.onSendGif(gifQuery.toString(), style);
            }
            isGifBarOpen = false;
            gifQuery.setLength(0);
            return;
        }
        if ("BTN_CLIP".equals(code)) {
            viewMode = (viewMode == MODE_CLIPBOARD) ? MODE_KEYBOARD : MODE_CLIPBOARD;
            layoutAll(getWidth(), getHeight());
            return;
        }
        if ("BTN_LANG".equals(code)) {
            isTelexMode = !isTelexMode;
            if (listener != null) listener.onToggleTelex(isTelexMode);
            return;
        }
        if ("BACK_ABC".equals(code)) {
            viewMode = MODE_KEYBOARD;
            layoutAll(getWidth(), getHeight());
            return;
        }
        if ("CLEAR_CLIP".equals(code)) {
            if (listener != null) listener.onClearClipboard();
            return;
        }
        if (code.startsWith("CLIP_")) {
            int idx = Integer.parseInt(code.substring(5));
            if (idx < clipboardHistory.size() && listener != null) {
                listener.onKeyCommit(clipboardHistory.get(idx));
            }
            return;
        }
        if (viewMode == MODE_EMOJI && !"DEL".equals(code)) {
            if (listener != null) listener.onKeyCommit(code);
            return;
        }

        switch (code) {
            case "SHIFT":
                long now = System.currentTimeMillis();
                if (shiftState == SHIFT_OFF) {
                    shiftState = SHIFT_ONCE;
                    lastShiftTime = now;
                } else if (shiftState == SHIFT_ONCE) {
                    shiftState = (now - lastShiftTime < 350) ? SHIFT_CAPS : SHIFT_OFF;
                } else {
                    shiftState = SHIFT_OFF;
                }
                break;

            case "DEL":
                break;

            case "123":
                currentLayer = LAYER_NUM;
                layoutKeys(getWidth(), getHeight());
                break;

            case "#+=":
                currentLayer = LAYER_SYM;
                layoutKeys(getWidth(), getHeight());
                break;

            case "ABC":
                currentLayer = LAYER_ALPHA;
                layoutKeys(getWidth(), getHeight());
                break;

            case "GLOBE":
                if (listener != null) listener.onGlobe();
                break;

            case "RETURN":
                if (isGifBarOpen) {
                    if (listener != null) listener.onSendGif(gifQuery.toString(), MiniGifEncoder.STYLE_LIQUID_GLASS);
                    isGifBarOpen = false;
                    gifQuery.setLength(0);
                } else if (listener != null) {
                    listener.onReturn();
                }
                break;

            case "SPACE":
                commitTextTarget(" ");
                break;

            default:
                String out = (currentLayer == LAYER_ALPHA && shiftState != SHIFT_OFF)
                        ? code.toUpperCase() : code;
                commitTextTarget(out);
                if (shiftState == SHIFT_ONCE) shiftState = SHIFT_OFF;
                break;
        }
    }

    private KeyRect findTouchTarget(float x, float y) {
        if (viewMode != MODE_NUMPAD) {
            List<KeyRect> bar;
            if (isGifBarOpen) bar = gifBarButtons;
            else if (activeSuggestions != null && !isLargeMode && viewMode == MODE_KEYBOARD) bar = suggestionButtons;
            else bar = toolbarButtons;

            for (int i = 0, n = bar.size(); i < n; i++) {
                KeyRect tb = bar.get(i);
                if (tb.rect.contains(x, y)) return tb;
            }
        }
        List<KeyRect> list = (viewMode == MODE_KEYBOARD || viewMode == MODE_NUMPAD) ? keys : panelItems;
        for (int i = 0, n = list.size(); i < n; i++) {
            KeyRect kr = list.get(i);
            if (kr.rect.contains(x, y)) return kr;
        }
        if ((viewMode == MODE_KEYBOARD || viewMode == MODE_NUMPAD) && !keys.isEmpty()) {
            if (viewMode == MODE_KEYBOARD && y < 42f * density) return null;
            KeyRect best = null;
            float bestDist = Float.MAX_VALUE;
            for (int i = 0, n = keys.size(); i < n; i++) {
                KeyRect kr = keys.get(i);
                float dx = Math.max(0f, Math.max(kr.rect.left - x, x - kr.rect.right));
                float dy = Math.max(0f, Math.max(kr.rect.top - y, y - kr.rect.bottom));
                float d2 = dx * dx + dy * dy;
                if (d2 < bestDist) {
                    bestDist = d2;
                    best = kr;
                }
            }
            if (bestDist <= 28f * density * 28f * density) {
                return best;
            }
        }
        return null;
    }
}
