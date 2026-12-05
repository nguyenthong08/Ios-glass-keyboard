package com.liquidglass.keyboard;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LiquidGlassKeyboardView extends View {

    public interface OnKeyboardActionListener {
        void onKeyCommit(String text);
        void onBackspace();
        void onReturn();
        void onGlobe();
        void onMoveCursor(int delta);
        void onToggleTelex(boolean isTelex);
        void onClearClipboard();
    }

    private static final int MODE_KEYBOARD = 0;
    private static final int MODE_EMOJI = 1;
    private static final int MODE_CLIPBOARD = 2;

    private static final int LAYER_ALPHA = 0;
    private static final int LAYER_NUM = 1;
    private static final int LAYER_SYM = 2;

    private static final int SHIFT_OFF = 0;
    private static final int SHIFT_ONCE = 1;
    private static final int SHIFT_CAPS = 2;

    private static final String[][] ALPHA_ROWS = {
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
        RectF rect = new RectF();
        boolean isSpecial;
    }

    private final List<KeyRect> toolbarButtons = new ArrayList<>();
    private final List<KeyRect> keys = new ArrayList<>();
    private final List<KeyRect> panelItems = new ArrayList<>();
    private List<String> clipboardHistory = new ArrayList<>();

    private OnKeyboardActionListener listener;

    private int viewMode = MODE_KEYBOARD;
    private int currentLayer = LAYER_ALPHA;
    private int shiftState = SHIFT_OFF;
    private boolean isTelexMode = true;
    private long lastShiftTime = 0L;
    private String returnLabel = "return";

    private KeyRect pressedKey = null;
    private float touchX = -1f, touchY = -1f;
    private float spaceStartX = 0f;
    private boolean spaceTrackpadMode = false;

    private String[] activeAccents = null;
    private int selectedAccentIdx = 0;
    private float accentPopupX = 0f;
    private float accentPopupY = 0f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable repeatDeleteRunnable = new Runnable() {
        @Override
        public void run() {
            if (pressedKey != null && "DEL".equals(pressedKey.code) && listener != null) {
                listener.onBackspace();
                handler.postDelayed(this, 65);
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
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint popupPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path iconPath = new Path();

    private Typeface sfLightTypeface;
    private Typeface sfRegularTypeface;
    private Typeface sfMediumTypeface;
    private boolean isDarkMode;
    private float density;

    public LiquidGlassKeyboardView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        isDarkMode = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        loadFonts(context);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setLetterSpacing(-0.025f);
        textPaint.setFontFeatureSettings("tnum");

        keySpecularPaint.setStyle(Paint.Style.STROKE);
        keySpecularPaint.setStrokeWidth(1.1f * density);

        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        iconPaint.setStrokeWidth(1.75f * density);
    }

    private void loadFonts(Context context) {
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

        if (sfRegularTypeface == null) {
            sfRegularTypeface = Typeface.create("sans-serif", Typeface.NORMAL);
        }
        if (sfLightTypeface == null) {
            sfLightTypeface = Typeface.create("sans-serif-light", Typeface.NORMAL);
        }
        if (sfMediumTypeface == null) {
            sfMediumTypeface = Typeface.create("sans-serif", Typeface.NORMAL);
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
        this.returnLabel = label;
        invalidate();
    }

    public void setTelexMode(boolean telex) {
        this.isTelexMode = telex;
        invalidate();
    }

    public void setClipboardHistory(List<String> history) {
        this.clipboardHistory = history != null ? new ArrayList<>(history) : new ArrayList<>();
        if (viewMode == MODE_CLIPBOARD && getWidth() > 0 && getHeight() > 0) {
            layoutPanels(getWidth(), getHeight());
        }
        invalidate();
    }

    public void setAutoShift(boolean cap) {
        if (shiftState != SHIFT_CAPS) {
            shiftState = cap ? SHIFT_ONCE : SHIFT_OFF;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = Math.round(296 * density);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutAll(w, h);
    }

    private void layoutAll(int w, int h) {
        layoutToolbar(w);
        layoutKeys(w, h);
        layoutPanels(w, h);
    }

    private void layoutToolbar(int w) {
        toolbarButtons.clear();
        float padX = 10f * density;
        float top = 8f * density;
        float barH = 30f * density;
        float gap = 8f * density;
        float btnW = (w - padX * 2 - gap * 2) / 3f;

        String[] ids = {"BTN_EMOJI", "BTN_CLIP", "BTN_LANG"};
        for (int i = 0; i < 3; i++) {
            KeyRect kr = new KeyRect();
            kr.code = ids[i];
            kr.isSpecial = true;
            float left = padX + i * (btnW + gap);
            kr.rect.set(left, top, left + btnW, top + barH);
            toolbarButtons.add(kr);
        }
    }

    private void layoutKeys(int w, int h) {
        keys.clear();
        String[][] rows = currentLayer == LAYER_ALPHA ? ALPHA_ROWS
                : (currentLayer == LAYER_NUM ? NUM_ROWS : SYM_ROWS);

        float sidePad = 4f * density;
        float topPad = 46f * density;
        float bottomPad = 12f * density;
        float rowGap = 10f * density;
        float keyGap = 5.5f * density;

        float usableH = h - topPad - bottomPad - rowGap * (rows.length - 1);
        float rowH = usableH / rows.length;
        float unitW = (w - sidePad * 2 - keyGap * 9) / 10f;

        for (int r = 0; r < rows.length; r++) {
            String[] row = rows[r];
            float y = topPad + r * (rowH + rowGap);

            if (r == 3) {
                float[] weights = {1.3f, 1.2f, 5.0f, 2.5f};
                float totalGap = keyGap * (row.length - 1);
                float availW = w - sidePad * 2 - totalGap;
                float x = sidePad;
                for (int c = 0; c < row.length; c++) {
                    float kw = availW * (weights[c] / 10f);
                    KeyRect kr = new KeyRect();
                    kr.code = row[c];
                    kr.isSpecial = !"SPACE".equals(kr.code);
                    kr.rect.set(x, y, x + kw, y + rowH);
                    keys.add(kr);
                    x += kw + keyGap;
                }
            } else if (r == 2) {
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
                    kr.rect.set(x, y, x + kw, y + rowH);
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
                    kr.rect.set(x, y, x + unitW, y + rowH);
                    keys.add(kr);
                    x += unitW + keyGap;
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
                panelItems.add(kr);
            }
            // Sticker row (4 kaomoji stickers) + ABC & DEL
            float fy = h - bottomPad - footerH;
            float abcW = 64f * density;
            float delW = 64f * density;
            float stickerArea = w - sidePad * 2 - abcW - delW - gap * 5;
            float sw = stickerArea / 4f;
            KeyRect abc = new KeyRect();
            abc.code = "BACK_ABC";
            abc.isSpecial = true;
            abc.rect.set(sidePad, fy, sidePad + abcW, fy + footerH);
            panelItems.add(abc);

            for (int s = 0; s < 4; s++) {
                KeyRect st = new KeyRect();
                st.code = EMOJI_STICKERS[28 + s];
                float sx = sidePad + abcW + gap + s * (sw + gap);
                st.rect.set(sx, fy, sx + sw, fy + footerH);
                panelItems.add(st);
            }

            KeyRect del = new KeyRect();
            del.code = "DEL";
            del.isSpecial = true;
            del.rect.set(w - sidePad - delW, fy, w - sidePad, fy + footerH);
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
                panelItems.add(kr);
            }
            float fy = h - bottomPad - footerH;
            KeyRect abc = new KeyRect();
            abc.code = "BACK_ABC";
            abc.isSpecial = true;
            abc.rect.set(sidePad, fy, sidePad + 90f * density, fy + footerH);
            panelItems.add(abc);

            KeyRect clr = new KeyRect();
            clr.code = "CLEAR_CLIP";
            clr.isSpecial = true;
            clr.rect.set(w - sidePad - 110f * density, fy, w - sidePad, fy + footerH);
            panelItems.add(clr);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        float containerRadius = 24f * density;

        int topBg = isDarkMode ? Color.argb(215, 28, 30, 36) : Color.argb(215, 226, 232, 242);
        int botBg = isDarkMode ? Color.argb(232, 16, 18, 22) : Color.argb(230, 206, 214, 228);
        bgPaint.setShader(new LinearGradient(0, 0, 0, h, topBg, botBg, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(new RectF(0, 0, w, h), containerRadius, containerRadius, bgPaint);

        keySpecularPaint.setShader(new LinearGradient(0, 0, 0, 8 * density,
                isDarkMode ? Color.argb(90, 255, 255, 255) : Color.argb(190, 255, 255, 255),
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(new RectF(1, 1, w - 1, h - 1), containerRadius, containerRadius, keySpecularPaint);

        drawToolbar(canvas);

        if (viewMode == MODE_KEYBOARD) {
            float keyRadius = 11f * density;
            for (KeyRect kr : keys) {
                drawLiquidGlassKey(canvas, kr, keyRadius, kr == pressedKey);
            }
            if (pressedKey != null && touchX >= 0 && touchY >= 0) {
                glowPaint.setShader(new RadialGradient(touchX, touchY, 56f * density,
                        isDarkMode ? Color.argb(55, 255, 255, 255) : Color.argb(80, 255, 255, 255),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP));
                canvas.drawCircle(touchX, touchY, 56f * density, glowPaint);
            }
            if (activeAccents != null && activeAccents.length > 0) {
                drawAccentPopup(canvas);
            } else if (pressedKey != null && !pressedKey.isSpecial && !"SPACE".equals(pressedKey.code)) {
                drawKeyPreviewBubble(canvas, pressedKey);
            }
        } else if (viewMode == MODE_EMOJI) {
            drawEmojiPanel(canvas);
        } else if (viewMode == MODE_CLIPBOARD) {
            drawClipboardPanel(canvas);
        }
    }

    private void drawToolbar(Canvas canvas) {
        for (KeyRect tb : toolbarButtons) {
            boolean active = ("BTN_EMOJI".equals(tb.code) && viewMode == MODE_EMOJI)
                    || ("BTN_CLIP".equals(tb.code) && viewMode == MODE_CLIPBOARD);
            int fillTop = active
                    ? Color.argb(225, 10, 132, 255)
                    : (isDarkMode ? Color.argb(135, 72, 76, 86) : Color.argb(190, 255, 255, 255));
            int fillBot = active
                    ? Color.argb(235, 0, 108, 240)
                    : (isDarkMode ? Color.argb(120, 54, 57, 66) : Color.argb(165, 232, 238, 248));
            keyFillPaint.setShader(new LinearGradient(tb.rect.left, tb.rect.top, tb.rect.left, tb.rect.bottom,
                    fillTop, fillBot, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(tb.rect, 15f * density, 15f * density, keyFillPaint);

            keySpecularPaint.setShader(new LinearGradient(tb.rect.left, tb.rect.top, tb.rect.right, tb.rect.bottom,
                    isDarkMode ? Color.argb(95, 255, 255, 255) : Color.argb(220, 255, 255, 255),
                    Color.argb(25, 255, 255, 255), Shader.TileMode.CLAMP));
            canvas.drawRoundRect(tb.rect, 15f * density, 15f * density, keySpecularPaint);

            String label;
            if ("BTN_EMOJI".equals(tb.code)) label = "😊 Sticker";
            else if ("BTN_CLIP".equals(tb.code)) label = "📋 Clipboard";
            else label = isTelexMode ? "VN • Telex" : "EN • US";

            textPaint.setTypeface(sfMediumTypeface);
            textPaint.setTextSize(12.5f * density);
            textPaint.setColor(active ? Color.WHITE : (isDarkMode ? Color.rgb(240, 242, 248) : Color.rgb(22, 24, 30)));
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            canvas.drawText(label, tb.rect.centerX(), tb.rect.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
        }
    }

    private void drawEmojiPanel(Canvas canvas) {
        for (KeyRect kr : panelItems) {
            if ("BACK_ABC".equals(kr.code) || "DEL".equals(kr.code)) {
                drawLiquidGlassKey(canvas, kr, 11f * density, kr == pressedKey);
            } else {
                boolean isPressed = (kr == pressedKey);
                keyFillPaint.setShader(new LinearGradient(kr.rect.left, kr.rect.top, kr.rect.left, kr.rect.bottom,
                        isPressed ? Color.argb(200, 140, 145, 160) : (isDarkMode ? Color.argb(120, 72, 76, 86) : Color.argb(190, 255, 255, 255)),
                        isDarkMode ? Color.argb(100, 54, 57, 66) : Color.argb(165, 236, 240, 248),
                        Shader.TileMode.CLAMP));
                canvas.drawRoundRect(kr.rect, 10f * density, 10f * density, keyFillPaint);

                textPaint.setTypeface(sfRegularTypeface);
                textPaint.setTextSize(kr.code.length() > 3 ? 10.5f * density : 22f * density);
                textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(20, 22, 28));
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                canvas.drawText(kr.code, kr.rect.centerX(), kr.rect.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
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
        for (KeyRect kr : panelItems) {
            if ("BACK_ABC".equals(kr.code) || "CLEAR_CLIP".equals(kr.code)) {
                drawLiquidGlassKey(canvas, kr, 11f * density, kr == pressedKey);
            } else if (kr.code.startsWith("CLIP_")) {
                int idx = Integer.parseInt(kr.code.substring(5));
                String text = idx < clipboardHistory.size() ? clipboardHistory.get(idx) : "";
                if (text.length() > 38) text = text.substring(0, 38) + "...";

                keyFillPaint.setShader(new LinearGradient(kr.rect.left, kr.rect.top, kr.rect.left, kr.rect.bottom,
                        isDarkMode ? Color.argb(145, 78, 82, 94) : Color.argb(215, 255, 255, 255),
                        isDarkMode ? Color.argb(125, 58, 62, 72) : Color.argb(190, 236, 240, 248),
                        Shader.TileMode.CLAMP));
                canvas.drawRoundRect(kr.rect, 11f * density, 11f * density, keyFillPaint);

                keySpecularPaint.setShader(new LinearGradient(kr.rect.left, kr.rect.top, kr.rect.right, kr.rect.bottom,
                        isDarkMode ? Color.argb(95, 255, 255, 255) : Color.argb(220, 255, 255, 255),
                        Color.argb(25, 255, 255, 255), Shader.TileMode.CLAMP));
                canvas.drawRoundRect(kr.rect, 11f * density, 11f * density, keySpecularPaint);

                textPaint.setTypeface(sfRegularTypeface);
                textPaint.setTextSize(14f * density);
                textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(20, 22, 28));
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                canvas.drawText(text, kr.rect.centerX(), kr.rect.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
            }
        }
    }

    private void drawLiquidGlassKey(Canvas canvas, KeyRect kr, float radius, boolean isPressed) {
        RectF r = kr.rect;
        boolean isReturn = "RETURN".equals(kr.code);
        boolean isShiftActive = "SHIFT".equals(kr.code) && shiftState != SHIFT_OFF;

        keyShadowPaint.setColor(isDarkMode ? Color.argb(75, 0, 0, 0) : Color.argb(38, 15, 23, 42));
        canvas.drawRoundRect(new RectF(r.left, r.top + 1.2f * density, r.right, r.bottom + 1.5f * density),
                radius, radius, keyShadowPaint);

        int fillTop, fillBot;
        if (isReturn) {
            fillTop = isPressed ? Color.argb(235, 30, 120, 255) : Color.argb(215, 10, 132, 255);
            fillBot = isPressed ? Color.argb(245, 0, 95, 225) : Color.argb(235, 0, 108, 240);
        } else if (isShiftActive) {
            fillTop = isDarkMode ? Color.argb(220, 245, 247, 250) : Color.argb(245, 255, 255, 255);
            fillBot = isDarkMode ? Color.argb(190, 215, 220, 230) : Color.argb(225, 235, 240, 248);
        } else if (kr.isSpecial) {
            if (isDarkMode) {
                fillTop = isPressed ? Color.argb(175, 110, 115, 128) : Color.argb(135, 72, 76, 86);
                fillBot = isPressed ? Color.argb(165, 90, 95, 108) : Color.argb(120, 54, 57, 66);
            } else {
                fillTop = isPressed ? Color.argb(225, 245, 248, 255) : Color.argb(180, 188, 196, 210);
                fillBot = isPressed ? Color.argb(205, 225, 232, 245) : Color.argb(165, 168, 178, 195);
            }
        } else {
            if (isDarkMode) {
                fillTop = isPressed ? Color.argb(200, 135, 140, 154) : Color.argb(160, 96, 100, 112);
                fillBot = isPressed ? Color.argb(185, 110, 115, 128) : Color.argb(140, 74, 78, 88);
            } else {
                fillTop = isPressed ? Color.argb(245, 255, 255, 255) : Color.argb(228, 255, 255, 255);
                fillBot = isPressed ? Color.argb(220, 240, 245, 255) : Color.argb(195, 242, 246, 252);
            }
        }

        keyFillPaint.setShader(new LinearGradient(r.left, r.top, r.left, r.bottom,
                fillTop, fillBot, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(r, radius, radius, keyFillPaint);

        int rimTop = isDarkMode ? Color.argb(115, 255, 255, 255) : Color.argb(235, 255, 255, 255);
        int rimBot = isDarkMode ? Color.argb(24, 255, 255, 255) : Color.argb(85, 255, 255, 255);
        keySpecularPaint.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                rimTop, rimBot, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(r, radius, radius, keySpecularPaint);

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
        boolean isLowerAlpha = currentLayer == LAYER_ALPHA && !isWord && shiftState == SHIFT_OFF && !"SPACE".equals(kr.code);

        if (isWord || "SPACE".equals(kr.code)) {
            textPaint.setTypeface(sfMediumTypeface);
            textPaint.setTextSize(15f * density);
            textPaint.setLetterSpacing(-0.02f);
        } else if (isLowerAlpha) {
            textPaint.setTypeface(sfLightTypeface);
            textPaint.setTextSize(23.5f * density);
            textPaint.setLetterSpacing(-0.03f);
        } else {
            textPaint.setTypeface(sfRegularTypeface);
            textPaint.setTextSize(21f * density);
            textPaint.setLetterSpacing(-0.02f);
        }

        textPaint.setColor(fgColor);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float textY = r.centerY() - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(label, r.centerX(), textY, textPaint);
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
        canvas.drawOval(new RectF(cx - r * 0.45f, cy - r, cx + r * 0.45f, cy + r), iconPaint);
        canvas.drawLine(cx - r, cy, cx + r, cy, iconPaint);
        canvas.drawLine(cx - r * 0.85f, cy - r * 0.45f, cx + r * 0.85f, cy - r * 0.45f, iconPaint);
        canvas.drawLine(cx - r * 0.85f, cy + r * 0.45f, cx + r * 0.85f, cy + r * 0.45f, iconPaint);
    }

    private void drawKeyPreviewBubble(Canvas canvas, KeyRect kr) {
        float bw = kr.rect.width() * 1.32f;
        float bh = kr.rect.height() * 1.25f;
        float cx = kr.rect.centerX();
        float top = kr.rect.top - bh - 6f * density;
        RectF bubble = new RectF(cx - bw / 2f, top, cx + bw / 2f, top + bh);

        popupPaint.setColor(isDarkMode ? Color.argb(245, 78, 82, 92) : Color.argb(250, 255, 255, 255));
        canvas.drawRoundRect(bubble, 14f * density, 14f * density, popupPaint);

        keySpecularPaint.setShader(new LinearGradient(bubble.left, bubble.top, bubble.right, bubble.bottom,
                Color.argb(200, 255, 255, 255), Color.argb(50, 255, 255, 255), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bubble, 14f * density, 14f * density, keySpecularPaint);

        textPaint.setTypeface(sfRegularTypeface);
        textPaint.setTextSize(28f * density);
        textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(18, 20, 26));
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        canvas.drawText(getDisplayLabel(kr.code), bubble.centerX(),
                bubble.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
    }

    private void drawAccentPopup(Canvas canvas) {
        float cellW = 34f * density;
        float cellH = 44f * density;
        float totalW = activeAccents.length * cellW + 12f * density;
        float left = Math.max(8f * density, Math.min(getWidth() - totalW - 8f * density, accentPopupX - totalW / 2f));
        float top = Math.max(4f * density, accentPopupY - cellH - 8f * density);

        RectF bar = new RectF(left, top, left + totalW, top + cellH);
        popupPaint.setColor(isDarkMode ? Color.argb(248, 56, 60, 70) : Color.argb(252, 255, 255, 255));
        canvas.drawRoundRect(bar, 14f * density, 14f * density, popupPaint);

        for (int i = 0; i < activeAccents.length; i++) {
            float cx = left + 6f * density + i * cellW;
            RectF cell = new RectF(cx, top + 4f * density, cx + cellW, top + cellH - 4f * density);
            if (i == selectedAccentIdx) {
                keyShadowPaint.setColor(Color.rgb(10, 132, 255));
                canvas.drawRoundRect(cell, 9f * density, 9f * density, keyShadowPaint);
                textPaint.setColor(Color.WHITE);
            } else {
                textPaint.setColor(isDarkMode ? Color.WHITE : Color.rgb(18, 20, 26));
            }
            textPaint.setTypeface(sfRegularTypeface);
            textPaint.setTextSize(20f * density);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            String ch = (shiftState != SHIFT_OFF) ? activeAccents[i].toUpperCase() : activeAccents[i];
            canvas.drawText(ch, cell.centerX(), cell.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
        }
    }

    private String getDisplayLabel(String code) {
        switch (code) {
            case "SPACE":
                if (spaceTrackpadMode) return "‹  trackpad  ›";
                return isTelexMode ? "space • VN" : "space • US";
            case "RETURN":
                return returnLabel;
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

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touchX = x;
                touchY = y;
                pressedKey = findTouchTarget(x, y);
                activeAccents = null;
                spaceTrackpadMode = false;

                if (pressedKey != null) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if ("DEL".equals(pressedKey.code)) {
                        if (listener != null) listener.onBackspace();
                        handler.postDelayed(repeatDeleteRunnable, 360);
                    } else if (viewMode == MODE_KEYBOARD && "SPACE".equals(pressedKey.code)) {
                        spaceStartX = x;
                        handler.postDelayed(longPressRunnable, 320);
                    } else if (viewMode == MODE_KEYBOARD && !pressedKey.isSpecial) {
                        handler.postDelayed(longPressRunnable, 340);
                    }
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                touchX = x;
                touchY = y;
                if (spaceTrackpadMode && listener != null) {
                    float dx = x - spaceStartX;
                    float step = 18f * density;
                    if (Math.abs(dx) >= step) {
                        int delta = (int) (dx / step);
                        listener.onMoveCursor(delta);
                        spaceStartX += delta * step;
                    }
                    return true;
                }
                if (activeAccents != null) {
                    float cellW = 34f * density;
                    float totalW = activeAccents.length * cellW + 12f * density;
                    float left = Math.max(8f * density, Math.min(getWidth() - totalW - 8f * density, accentPopupX - totalW / 2f));
                    int idx = (int) ((x - left - 6f * density) / cellW);
                    selectedAccentIdx = Math.max(0, Math.min(activeAccents.length - 1, idx));
                    invalidate();
                    return true;
                }
                KeyRect movedKey = findTouchTarget(x, y);
                if (movedKey != pressedKey) {
                    handler.removeCallbacks(longPressRunnable);
                    handler.removeCallbacks(repeatDeleteRunnable);
                    pressedKey = movedKey;
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressRunnable);
                handler.removeCallbacks(repeatDeleteRunnable);

                if (activeAccents != null && listener != null) {
                    String chosen = activeAccents[selectedAccentIdx];
                    if (shiftState != SHIFT_OFF) chosen = chosen.toUpperCase();
                    listener.onKeyCommit(chosen);
                    if (shiftState == SHIFT_ONCE) shiftState = SHIFT_OFF;
                } else if (!spaceTrackpadMode && pressedKey != null && event.getActionMasked() == MotionEvent.ACTION_UP) {
                    handleTargetRelease(pressedKey);
                }

                pressedKey = null;
                activeAccents = null;
                spaceTrackpadMode = false;
                touchX = -1f;
                touchY = -1f;
                invalidate();
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void handleTargetRelease(KeyRect kr) {
        String code = kr.code;
        if ("BTN_EMOJI".equals(code)) {
            viewMode = (viewMode == MODE_EMOJI) ? MODE_KEYBOARD : MODE_EMOJI;
            layoutAll(getWidth(), getHeight());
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
                if (listener != null) listener.onReturn();
                break;

            case "SPACE":
                if (listener != null) listener.onKeyCommit(" ");
                break;

            default:
                if (listener != null) {
                    String out = (currentLayer == LAYER_ALPHA && shiftState != SHIFT_OFF)
                            ? code.toUpperCase() : code;
                    listener.onKeyCommit(out);
                    if (shiftState == SHIFT_ONCE) shiftState = SHIFT_OFF;
                }
                break;
        }
    }

    private KeyRect findTouchTarget(float x, float y) {
        for (KeyRect tb : toolbarButtons) {
            if (tb.rect.contains(x, y)) return tb;
        }
        List<KeyRect> list = (viewMode == MODE_KEYBOARD) ? keys : panelItems;
        for (KeyRect kr : list) {
            if (kr.rect.contains(x, y)) return kr;
        }
        return null;
    }
}
