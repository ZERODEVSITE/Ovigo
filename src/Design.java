package com.ovigo.video;

import android.content.res.AssetManager;
import android.graphics.*;
import java.io.IOException;
import java.util.Random;

/** The OVIGO frame design (1080x1920). */
final class Design {
    static final int W = 1080, H = 1920, FPS = 30, CX = 540, CY = 1160, R = 390;
    static final int INK = 0xFF1B1322, PURPLE = 0xFF8626E0, CYAN = 0xFF00A6C8, PAPER = 0xFFFFFAEE;

    private final Audio audio;
    private final Random rng = new Random(7);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Typeface black, bold;
    private final Bitmap bg, disc, sheen, scratch, label, shadow, halo, cyanT, purpleT, inkT;
    private final Bitmap[] sprites = new Bitmap[34];
    private final float[][] parts = new float[34][5];

    Design(AssetManager am, String name, Audio audio) throws IOException {
        this.audio = audio;
        black = Typeface.createFromAsset(am, "cairo_black.ttf");
        bold = Typeface.createFromAsset(am, "cairo_bold.ttf");
        bg = background();
        disc = disc();
        sheen = sheen();
        scratch = scratches();
        label = label(am);
        Bitmap[] t = title(name);
        shadow = t[0]; halo = t[1]; cyanT = t[2]; purpleT = t[3]; inkT = t[4];
        particles();
    }

    private static int mix(float t) {
        t = Math.max(0, Math.min(1, t));
        return Color.rgb((int) (134 - 134 * t), (int) (38 + 128 * t), (int) (224 - 24 * t));
    }
    private static int alpha(int c, int a) { return (c & 0xFFFFFF) | (a << 24); }
    private static float ease(float t) {
        float u = 1 - Math.max(0, Math.min(1, t));
        return 1 - u * u * u;
    }
    private static Bitmap bmp(int w, int h) { return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); }
    private static Paint paint(int color) {
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setColor(color);
        return q;
    }
    private static Paint stroke(int color, float width) {
        Paint q = paint(color);
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(width);
        return q;
    }

    private float[] grid(int cell) {
        float[] g = new float[(W / cell + 2) * (H / cell + 2)];
        for (int i = 0; i < g.length; i++) g[i] = (float) rng.nextGaussian();
        return g;
    }
    private static float sample(float[] g, int cell, int x, int y) {
        int cols = W / cell + 2, i = x / cell, j = y / cell, k = j * cols + i;
        float fx = (x % cell) / (float) cell, fy = (y % cell) / (float) cell;
        float a = g[k] + (g[k + 1] - g[k]) * fx;
        float b = g[k + cols] + (g[k + cols + 1] - g[k + cols]) * fx;
        return a + (b - a) * fy;
    }

    private Bitmap background() {
        float[] g1 = grid(160), g2 = grid(24), g3 = grid(5);
        float[][] glows = {{0, 130, 760, PURPLE, .20f}, {W, 1660, 820, CYAN, .22f},
                {W, 200, 520, CYAN, .12f}, {0, 1700, 560, PURPLE, .13f}};
        int[] colors = {PURPLE, CYAN, CYAN, PURPLE};
        int[] px = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float n = sample(g1, 160, x, y) * 2.5f + sample(g2, 24, x, y) * 3
                        + sample(g3, 5, x, y) * 3.5f + (float) rng.nextGaussian() * 3;
                float r = 241 + n, g = 231 + n, b = 208 + n;
                for (int i = 0; i < 4; i++) {
                    float[] s = glows[i];
                    float k = 1 - (float) Math.hypot(x - s[0], y - s[1]) / s[2];
                    if (k <= 0) continue;
                    k = (float) Math.pow(k, 1.6) * s[4] * 1.5f;
                    r += (Color.red(colors[i]) - r) * k;
                    g += (Color.green(colors[i]) - g) * k;
                    b += (Color.blue(colors[i]) - b) * k;
                }
                float v = (float) Math.hypot((x - W / 2f) / W, (y - H / 2f) / H);
                float m = 1 - Math.max(0, Math.min(1, v - .32f)) * .38f;
                px[y * W + x] = Color.rgb(clamp(r * m), clamp(g * m), clamp(b * m));
            }
        }
        Bitmap out = bmp(W, H);
        out.setPixels(px, 0, W, 0, 0, W, H);
        Canvas c = new Canvas(out);
        for (int r = 450; r < 1150; r += 62) c.drawCircle(CX, CY, r, stroke(alpha(INK, 13), 2));
        for (int side = 0; side < 2; side++) {
            int ox = side == 0 ? 48 : W - 48, sx = side == 0 ? 1 : -1;
            for (int i = 0; i < 9; i++)
                for (int j = 0; j < 9 - i; j++)
                    c.drawCircle(ox + sx * i * 22, 48 + j * 22, Math.max(1, 6 - (i + j) * .65f),
                            paint(alpha(mix(side), 110)));
        }
        Paint corner = stroke(alpha(INK, 210), 5);
        for (int i = 0; i < 4; i++) {
            int x = i % 2 == 0 ? 30 : W - 30, sx = i % 2 == 0 ? 1 : -1;
            int y = i < 2 ? 30 : H - 30, sy = i < 2 ? 1 : -1;
            c.drawLine(x, y, x + sx * 90, y, corner);
            c.drawLine(x, y, x, y + sy * 90, corner);
        }
        return out;
    }
    private static int clamp(float v) { return v < 0 ? 0 : v > 255 ? 255 : (int) v; }

    private Bitmap disc() {
        int n = (R + 60) * 2;
        float c0 = n / 2f;
        Bitmap b = bmp(n, n);
        Canvas c = new Canvas(b);
        Paint sh = paint(0x782D1937);
        sh.setMaskFilter(new BlurMaskFilter(30, BlurMaskFilter.Blur.NORMAL));
        c.drawCircle(c0 + 14, c0 + 24, R, sh);
        c.drawCircle(c0, c0, R, paint(0xFF140E19));
        c.drawCircle(c0, c0, R - 1.5f, stroke(0xFF08050A, 3));
        for (int r = 205; r < R - 8; r += 6) {
            int v = 36 + rng.nextInt(17) - 5;
            if (r == 265 || r == 325) v = 12;
            c.drawCircle(c0, c0, r, stroke(Color.rgb(v, v - 6, v + 8), 1.2f));
        }
        c.drawCircle(c0, c0, R - 3, stroke(0xFF504260, 1.5f));
        return b;
    }

    private Bitmap sheen() {
        int m = (R + 60) * 2;
        int[] px = new int[m * m];
        for (int y = 0; y < m; y++) {
            for (int x = 0; x < m; x++) {
                float dx = x - m / 2f, dy = y - m / 2f, rad = (float) Math.hypot(dx, dy);
                if (rad <= 200 || rad >= R - 6) continue;
                double k = Math.pow(Math.abs(Math.cos(Math.atan2(dy, dx) - Math.toRadians(-62))), 22)
                        * (.8 + .2 * Math.sin(rad * 1.05));
                int col = mix((Math.max(-1, Math.min(1, dx / R)) + 1) / 2);
                px[y * m + x] = Color.argb(Math.max(0, (int) (k * 75)),
                        (int) (Color.red(col) * .45f + 140), (int) (Color.green(col) * .45f + 140),
                        (int) (Color.blue(col) * .45f + 140));
            }
        }
        Bitmap b = bmp(m, m);
        b.setPixels(px, 0, m, 0, 0, m, m);
        return b;
    }

    private Bitmap scratches() {
        int m = (R + 60) * 2;
        Bitmap b = bmp(m, m);
        Canvas c = new Canvas(b);
        for (int i = 0; i < 110; i++) {
            float r = 210 + rng.nextFloat() * (R - 224);
            c.drawArc(new RectF(m / 2f - r, m / 2f - r, m / 2f + r, m / 2f + r), rng.nextFloat() * 360,
                    4 + rng.nextFloat() * 24, false, stroke(Color.argb(30 + rng.nextInt(65), 190, 175, 215), 1));
        }
        return b;
    }

    private Bitmap label(AssetManager am) throws IOException {
        int n = 406;
        Bitmap b = bmp(n, n);
        Canvas c = new Canvas(b);
        c.drawCircle(203, 203, 195, paint(0xFF000000));
        Paint ring = stroke(PURPLE, 13);
        ring.setShader(new LinearGradient(8, 0, 398, 0, PURPLE, CYAN, Shader.TileMode.CLAMP));
        c.drawCircle(203, 203, 188.5f, ring);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        Bitmap logo = BitmapFactory.decodeStream(am.open("logo.jpg"), null, o);
        float k = logo.getWidth() / 1024f;
        Rect src = new Rect((int) (80 * k), (int) (345 * k), (int) (945 * k), (int) (680 * k));
        float h = 330f * src.height() / src.width();
        Paint screen = new Paint(Paint.FILTER_BITMAP_FLAG);
        screen.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        c.drawBitmap(logo, src, new RectF(38, 203 - h / 2, 368, 203 + h / 2), screen);
        return b;
    }

    private Bitmap[] title(String text) {
        Paint t = paint(INK);
        t.setTypeface(black);
        Rect r = new Rect();
        for (float size = 360; ; size -= 6) {
            t.setTextSize(size);
            t.getTextBounds(text, 0, text.length(), r);
            if ((r.width() <= 800 && r.height() <= 370) || size <= 40) break;
        }
        int w = r.width() + 140, h = r.height() + 140;
        float x = 70 - r.left, y = 70 - r.top;
        int[] colors = {alpha(INK, 85), PAPER, CYAN, PURPLE, INK};
        Bitmap[] out = new Bitmap[5];
        for (int i = 0; i < 5; i++) {
            out[i] = bmp(w, h);
            Paint q = new Paint(t);
            q.setColor(colors[i]);
            if (i == 0) q.setMaskFilter(new BlurMaskFilter(34, BlurMaskFilter.Blur.NORMAL));
            if (i == 1) {
                q.setStyle(Paint.Style.FILL_AND_STROKE);
                q.setStrokeWidth(32);
                q.setStrokeJoin(Paint.Join.ROUND);
                q.setMaskFilter(new BlurMaskFilter(5, BlurMaskFilter.Blur.NORMAL));
            }
            new Canvas(out[i]).drawText(text, x + (i == 0 ? 8 : 0), y + (i == 0 ? 34 : 0), q);
        }
        return out;
    }

    private void particles() {
        for (int i = 0; i < parts.length; i++) {
            sprites[i] = bmp(64, 64);
            Canvas c = new Canvas(sprites[i]);
            int col = mix(rng.nextFloat());
            if (i % 3 == 0) {
                c.drawOval(new RectF(10, 38, 30, 54), paint(col));
                c.drawLine(28, 46, 28, 10, stroke(col, 5));
                c.drawLine(28, 10, 46, 22, stroke(col, 7));
            } else {
                c.drawCircle(32, 32, 4 + rng.nextInt(5), paint(col));
            }
            parts[i] = new float[]{30 + rng.nextFloat() * (W - 60), rng.nextFloat() * H,
                    18 + rng.nextFloat() * 42, rng.nextFloat() * 6.3f, .22f + rng.nextFloat() * .33f};
        }
    }

    private void centre(Canvas c, Bitmap b, float x, float y, float a, float scale, float deg) {
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        c.scale(scale, scale);
        p.setAlpha((int) (255 * Math.max(0, Math.min(1, a))));
        c.drawBitmap(b, -b.getWidth() / 2f, -b.getHeight() / 2f, p);
        p.setAlpha(255);
        c.restore();
    }

    private void text(Canvas c, String s, float x, float y, float size, Typeface face, int color) {
        Paint q = paint(color);
        q.setTypeface(face);
        q.setTextSize(size);
        c.drawText(s, x, y - (q.ascent() + q.descent()) / 2, q);
    }

    private static String clock(int s) { return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60); }

    void draw(Canvas c, int i) {
        float t = i / (float) FPS, b = audio.bass[i], intro = ease(t / .9f);
        float[] bands = audio.bands[i];
        c.drawBitmap(bg, 0, 0, null);
        for (int k = 0; k < parts.length; k++) {
            float[] s = parts[k];
            float y = ((s[1] - t * s[2] * 1.6f) % (H + 80) + (H + 80)) % (H + 80) - 40;
            centre(c, sprites[k], s[0] + (float) Math.sin(t * .9f + s[3]) * 18, y, s[4], 1, 0);
        }
        Paint bar = stroke(PURPLE, 7);
        bar.setStrokeCap(Paint.Cap.ROUND);
        for (int k = 0; k < 96; k++) {
            float v = bands[k < 48 ? k : 95 - k];
            double a = Math.toRadians(-90 + (k + .5) * 3.75);
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            float r0 = R + 22, r1 = r0 + 8 + (float) Math.pow(v, 1.4) * 82 * intro;
            bar.setColor(mix((cos + 1) / 2));
            c.drawLine(CX + cos * r0, CY + sin * r0, CX + cos * r1, CY + sin * r1, bar);
        }
        for (int j = 0; j < 5; j++) {
            Path path = new Path();
            for (int k = 0; k < 190; k++) {
                float x = 70 + 940f * k / 189, at = 47f * k / 189;
                int lo = (int) at, hi = Math.min(47, lo + 1);
                float amp = bands[lo] + (bands[hi] - bands[lo]) * (at - lo);
                float y = 628 + j * 12 + (float) (Math.sin(Math.PI * k / 189) * amp * 15
                        * Math.sin(x * .045f - t * 9 + j * .5f));
                if (k == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            c.drawPath(path, stroke(j % 2 == 1 ? mix(j / 4f) : INK, 2));
        }
        float deg = t * 200;
        centre(c, disc, CX, CY, 1, 1, 0);
        centre(c, scratch, CX, CY, 1, 1, deg);
        centre(c, sheen, CX, CY, .85f + .15f * b, 1, 0);
        float ax = (float) Math.cos(Math.toRadians(deg)) * 232, ay = (float) Math.sin(Math.toRadians(deg)) * 232;
        c.drawCircle(CX + ax, CY + ay, 7, paint(CYAN));
        c.drawCircle(CX - ax, CY - ay, 7, paint(PURPLE));
        centre(c, label, CX, CY, 1, 1 + .035f * b, 0);
        tonearm(c, t);
        float sc = (1.14f - .14f * intro) * (1 + .028f * b), off = 9 + 18 * Math.max(b - .5f, 0);
        float ty = 385 + (float) Math.sin(t * 1.7f) * 6;
        centre(c, shadow, CX, ty, 1, sc, 0);
        centre(c, halo, CX, ty, .8f, sc, 0);
        centre(c, cyanT, CX - off, ty + 4, 1, sc, 0);
        centre(c, purpleT, CX + off, ty + 12, 1, sc, 0);
        centre(c, inkT, CX, ty, 1, sc, 0);

        float x0 = 150, x1 = 930, y = 1708;
        float xe = x0 + (x1 - x0) * Math.min((i + 1f) / audio.frames, 1);
        c.drawLine(x0, y, x1, y, stroke(0xFFBEB0AC, 8));
        Paint done = stroke(PURPLE, 8);
        done.setShader(new LinearGradient(x0, 0, x1, 0, PURPLE, CYAN, Shader.TileMode.CLAMP));
        c.drawLine(x0, y, xe, y, done);
        c.drawCircle(xe, y, 15, paint(INK));
        c.drawCircle(xe, y, 7, paint(PAPER));
        text(c, clock((int) t), x0 + 8, 1752, 30, bold, INK);
        text(c, clock(Math.round(audio.duration)), x1 - 68, 1752, 30, bold, INK);
        text(c, "Powered ", 56, H - 82, 30, black, INK);
        Paint m = paint(INK);
        m.setTypeface(black);
        m.setTextSize(30);
        text(c, "VIGO Ai", 56 + m.measureText("Powered "), H - 82, 30, black, PURPLE);
    }

    private void tonearm(Canvas c, float t) {
        float px = 968, py = 780, prog = t / audio.duration, k = ease((t - .1f) / .8f);
        float tx = CX + 285 - 50 * prog, ty = CY - 185 + 50 * prog;
        tx = 1012 + (tx - 1012) * k;
        ty = 1090 + (ty - 1090) * k;
        float ex = px + (tx - px) * .55f + 34, ey = py + (ty - py) * .55f + 10;
        arm(c, px + 7, py + 12, ex + 7, ey + 12, tx + 7, ty + 12, 0xFF46344C, 14);
        arm(c, px, py, ex, ey, tx, ty, 0xFF5C526C, 15);
        arm(c, px - 2, py - 2, ex - 2, ey - 2, tx - 2, ty - 2, 0xFFB9B0C8, 4);
        float len = (float) Math.hypot(tx - ex, ty - ey), ux = (tx - ex) / len, uy = (ty - ey) / len;
        Path head = new Path();
        head.moveTo(tx - ux * 20 - uy * 18, ty - uy * 20 + ux * 18);
        head.lineTo(tx + ux * 34 - uy * 14, ty + uy * 34 + ux * 14);
        head.lineTo(tx + ux * 34 + uy * 14, ty + uy * 34 - ux * 14);
        head.lineTo(tx - ux * 20 + uy * 18, ty - uy * 20 - ux * 18);
        head.close();
        c.drawPath(head, paint(INK));
        c.drawPath(head, stroke(PURPLE, 4));
        c.drawCircle(px, py, 43, paint(INK));
        c.drawCircle(px, py, 30, paint(PURPLE));
        c.drawCircle(px, py, 19, paint(0xFFDCD4E8));
        c.drawCircle(px, py, 8, paint(INK));
    }

    private void arm(Canvas c, float ax, float ay, float bx, float by, float cx, float cy, int color, float w) {
        Path path = new Path();
        path.moveTo(ax, ay);
        path.lineTo(bx, by);
        path.lineTo(cx, cy);
        Paint q = stroke(color, w);
        q.setStrokeCap(Paint.Cap.ROUND);
        q.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(path, q);
    }
}
