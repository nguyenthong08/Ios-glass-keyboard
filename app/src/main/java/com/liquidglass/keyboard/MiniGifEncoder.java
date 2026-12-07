package com.liquidglass.keyboard;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

public class MiniGifEncoder {

    public static final int STYLE_LIQUID_GLASS = 0;
    public static final int STYLE_NEON_BOUNCE = 1;
    public static final int STYLE_HEART_PULSE = 2;

    // 16-color palette per style (indices 0..15)
    private static final int[][] PALETTES = {
            // 0: Liquid Glass Blue/White
            {
                    0x0F172A, 0x1E293B, 0x334155, 0x0A84FF,
                    0x38BDF8, 0x7DD3FC, 0xBAE6FD, 0xFFFFFF,
                    0x6366F1, 0x818CF8, 0xE2E8F0, 0x94A3B8,
                    0x0284C7, 0x0369A1, 0xCBD5E1, 0xF8FAFC
            },
            // 1: Neon Bounce
            {
                    0x09090B, 0x18181B, 0xF43F5E, 0xFB7185,
                    0xF59E0B, 0xFBBF24, 0x10B981, 0x34D399,
                    0x06B6D4, 0x22D3EE, 0xA855F7, 0xC084FC,
                    0xFFFFFF, 0xE4E4E7, 0x3F3F46, 0xEC4899
            },
            // 2: Heart Pulse
            {
                    0x1F0A14, 0x3B0D22, 0x831843, 0xBE185D,
                    0xDB2777, 0xEC4899, 0xF472B6, 0xFBCFE8,
                    0xFDF2F8, 0xFFFFFF, 0xFB7185, 0xE11D48,
                    0xFDA4AF, 0xFDE047, 0xC084FC, 0x4C0519
            }
    };

    public static File generateTextGif(File cacheDir, String text, int style) throws IOException {
        File gifDir = new File(cacheDir, "gifs");
        if (!gifDir.exists()) gifDir.mkdirs();

        // Clean old cached gifs if > 20 files
        File[] existing = gifDir.listFiles();
        if (existing != null && existing.length > 20) {
            for (int i = 0; i < existing.length - 10; i++) {
                existing[i].delete();
            }
        }

        File outFile = new File(gifDir, "lg_" + System.currentTimeMillis() + ".gif");
        int w = 260;
        int h = 116;
        int frames = 6;
        int[] palette = PALETTES[Math.max(0, Math.min(2, style))];

        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(3f);
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));

        String display = (text == null || text.trim().isEmpty()) ? "Hello!" : text.trim();
        float textSize = display.length() > 14 ? 22f : (display.length() > 8 ? 28f : 34f);
        textPaint.setTextSize(textSize);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeHeader(out, w, h, palette);

        int[] pixels = new int[w * h];
        byte[] indexed = new byte[w * h];
        RectF card = new RectF(6, 6, w - 6, h - 6);

        for (int f = 0; f < frames; f++) {
            float phase = (float) f / frames;
            float wave = (float) Math.sin(phase * Math.PI * 2.0);

            canvas.drawColor(Color.rgb((palette[0] >> 16) & 0xFF, (palette[0] >> 8) & 0xFF, palette[0] & 0xFF));

            int c1 = palette[style == STYLE_LIQUID_GLASS ? 3 : (style == STYLE_NEON_BOUNCE ? (2 + (f % 4) * 2) : 3)] | 0xFF000000;
            int c2 = palette[style == STYLE_LIQUID_GLASS ? 8 : (style == STYLE_NEON_BOUNCE ? (4 + (f % 4) * 2) : 5)] | 0xFF000000;
            bgPaint.setShader(new LinearGradient(0, 0, w, h, c1, c2, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(card, 24f, 24f, bgPaint);

            rimPaint.setColor((palette[7] | 0xFF000000));
            canvas.drawRoundRect(card, 24f, 24f, rimPaint);

            float dy = style == STYLE_NEON_BOUNCE ? wave * 7f : 0f;
            float scale = style == STYLE_HEART_PULSE ? (1f + wave * 0.08f) : 1f;

            canvas.save();
            canvas.translate(w / 2f, h / 2f + dy);
            canvas.scale(scale, scale);
            textPaint.setColor(Color.WHITE);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float textY = -(fm.ascent + fm.descent) / 2f;
            canvas.drawText(display, 0, textY, textPaint);

            if (style == STYLE_HEART_PULSE) {
                textPaint.setTextSize(18f);
                canvas.drawText("♥", -w * 0.36f, -18f + wave * 4f, textPaint);
                canvas.drawText("♥", w * 0.36f, 22f - wave * 4f, textPaint);
                textPaint.setTextSize(textSize);
            } else if (style == STYLE_LIQUID_GLASS) {
                textPaint.setTextSize(16f);
                canvas.drawText("✦", -w * 0.36f, -20f - wave * 4f, textPaint);
                canvas.drawText("✦", w * 0.36f, 20f + wave * 4f, textPaint);
                textPaint.setTextSize(textSize);
            }
            canvas.restore();

            bmp.getPixels(pixels, 0, w, 0, 0, w, h);
            mapToPalette(pixels, indexed, palette);
            writeFrame(out, w, h, indexed, 12);
        }

        out.write(0x3B); // GIF Trailer
        bmp.recycle();

        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(out.toByteArray());
        }
        return outFile;
    }

    private static void mapToPalette(int[] pixels, byte[] indexed, int[] palette) {
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int r = (p >> 16) & 0xFF;
            int g = (p >> 8) & 0xFF;
            int b = p & 0xFF;
            int bestIdx = 0;
            int bestDist = Integer.MAX_VALUE;
            for (int k = 0; k < palette.length; k++) {
                int pr = (palette[k] >> 16) & 0xFF;
                int pg = (palette[k] >> 8) & 0xFF;
                int pb = palette[k] & 0xFF;
                int dr = r - pr;
                int dg = g - pg;
                int db = b - pb;
                int d = dr * dr + dg * dg + db * db;
                if (d < bestDist) {
                    bestDist = d;
                    bestIdx = k;
                }
            }
            indexed[i] = (byte) bestIdx;
        }
    }

    private static void writeHeader(ByteArrayOutputStream out, int w, int h, int[] palette) throws IOException {
        out.write("GIF89a".getBytes("US-ASCII"));
        writeShort(out, w);
        writeShort(out, h);
        out.write(0xB3); // GCT flag=1, 4-bit res, 16 colors (2^(3+1))
        out.write(0x00);
        out.write(0x00);
        for (int c : palette) {
            out.write((c >> 16) & 0xFF);
            out.write((c >> 8) & 0xFF);
            out.write(c & 0xFF);
        }
        // NETSCAPE2.0 infinite loop
        out.write(0x21);
        out.write(0xFF);
        out.write(0x0B);
        out.write("NETSCAPE2.0".getBytes("US-ASCII"));
        out.write(0x03);
        out.write(0x01);
        out.write(0x00);
        out.write(0x00);
        out.write(0x00);
    }

    private static void writeFrame(ByteArrayOutputStream out, int w, int h, byte[] indexed, int delayCs) throws IOException {
        // Graphic Control Extension
        out.write(0x21);
        out.write(0xF9);
        out.write(0x04);
        out.write(0x04);
        writeShort(out, delayCs);
        out.write(0x00);
        out.write(0x00);

        // Image Descriptor
        out.write(0x2C);
        writeShort(out, 0);
        writeShort(out, 0);
        writeShort(out, w);
        writeShort(out, h);
        out.write(0x00);

        // LZW Minimum Code Size = 4 (16 colors -> 5-bit codes with periodic ClearCode)
        out.write(4);
        ByteArrayOutputStream lzw = new ByteArrayOutputStream();
        int bitBuf = 0;
        int bitCount = 0;
        int clearCode = 16;
        int eoiCode = 17;

        bitBuf |= (clearCode << bitCount);
        bitCount += 5;
        while (bitCount >= 8) {
            lzw.write(bitBuf & 0xFF);
            bitBuf >>= 8;
            bitCount -= 8;
        }

        int sinceClear = 0;
        for (byte b : indexed) {
            int code = b & 0x0F;
            bitBuf |= (code << bitCount);
            bitCount += 5;
            while (bitCount >= 8) {
                lzw.write(bitBuf & 0xFF);
                bitBuf >>= 8;
                bitCount -= 8;
            }
            sinceClear++;
            if (sinceClear >= 12) {
                bitBuf |= (clearCode << bitCount);
                bitCount += 5;
                while (bitCount >= 8) {
                    lzw.write(bitBuf & 0xFF);
                    bitBuf >>= 8;
                    bitCount -= 8;
                }
                sinceClear = 0;
            }
        }

        bitBuf |= (eoiCode << bitCount);
        bitCount += 5;
        while (bitCount > 0) {
            lzw.write(bitBuf & 0xFF);
            bitBuf >>= 8;
            bitCount -= 8;
        }

        byte[] raw = lzw.toByteArray();
        int offset = 0;
        while (offset < raw.length) {
            int chunk = Math.min(255, raw.length - offset);
            out.write(chunk);
            out.write(raw, offset, chunk);
            offset += chunk;
        }
        out.write(0x00);
    }

    private static void writeShort(ByteArrayOutputStream out, int val) {
        out.write(val & 0xFF);
        out.write((val >> 8) & 0xFF);
    }
}
