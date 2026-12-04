package com.crvoice.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.view.RoundedCorner;
import android.view.View;
import android.view.WindowInsets;

/**
 * Neon border drawn over the whole phone screen (never touchable):
 *   listening  - soft cyan/violet glow that follows your voice, with a light running around the edge
 *   executed   - bright flash + a ring that sweeps inward, and a ripple where the card landed
 *   waiting    - amber pulse (elixir)        error - red flash
 * The bottom edge stays cyan/blue so it never looks like elixir to the screen reader.
 */
public final class GlowView extends View {
    public static final int LISTEN = 0, DONE = 1, WAIT = 2, ERR = 3;
    private static final int[][] PALETTE = {
            {0xffb45cff, 0xff5b7cff, 0xff3fe3ff, 0xff3fe3ff},   // listen: violet top -> cyan bottom
            {0xff22e6a0, 0xff3fe3ff, 0xff3fe3ff, 0xff4f9dff},   // done
            {0xffffc83d, 0xffffb02e, 0xffffc83d, 0xffffd65c},   // wait
            {0xffff5470, 0xffff3d60, 0xffff5470, 0xffff6a80},   // error
    };
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG), bp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path border = new Path(), seg = new Path();
    private PathMeasure pm;
    private float len, radius, dp;
    private final Shader[] shaders = new Shader[4];
    private float level, levelT, flash, comet;
    private int flashKind = DONE, mode = LISTEN;
    private long modeUntil, pillUntil, ringT = -10000, lastT;
    private float ringX, ringY;
    private String pill = "";
    private int pillKind = LISTEN;
    private boolean running;

    public GlowView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        radius = 38 * dp;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        tp.setColor(0xffeef1ff);
        tp.setTextSize(15 * dp);
        tp.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (Build.VERSION.SDK_INT >= 31) {
            WindowInsets in = getRootWindowInsets();
            if (in != null) {
                RoundedCorner rc = in.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT);
                if (rc != null && rc.getRadius() > 0) radius = rc.getRadius();
            }
        }
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        border.reset();
        float i = 1.5f * dp;
        border.addRoundRect(new RectF(i, i, w - i, h - i), radius, radius, Path.Direction.CW);
        pm = new PathMeasure(border, true);
        len = pm.getLength();
        for (int k = 0; k < 4; k++)
            shaders[k] = new LinearGradient(0, 0, 0, h, PALETTE[k], new float[]{0f, .35f, .7f, 1f}, Shader.TileMode.CLAMP);
    }

    private void wake() { if (!running) { running = true; lastT = SystemClock.uptimeMillis(); postInvalidateOnAnimation(); } }

    /** Mic level 0..1 while the voice detector hears speech. */
    public void setLevel(float lvl, boolean voice) {
        levelT = voice ? Math.max(0.35f, lvl) : 0f;
        if (levelT > 0.01f) wake();
    }

    public void flash(int kind) { flash = 1f; flashKind = kind; wake(); }

    public void mode(int m, long ms) { mode = m; modeUntil = SystemClock.uptimeMillis() + ms; wake(); }

    public void pill(String text, int kind, long ms) { pill = text; pillKind = kind; pillUntil = SystemClock.uptimeMillis() + ms; wake(); }

    public void ring(float x, float y) { ringX = x; ringY = y; ringT = SystemClock.uptimeMillis(); wake(); }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - lastT) / 1000f);
        lastT = now;
        level += (levelT - level) * Math.min(1f, dt * (levelT > level ? 14 : 4));
        flash *= (float) Math.pow(0.08, dt);
        boolean held = now < modeUntil;
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 180.0);
        float a = Math.max(level * 0.9f, flash);
        int kind = flash > level ? flashKind : LISTEN;
        if (held && (mode == WAIT || mode == ERR)) { a = Math.max(a, 0.45f + 0.35f * pulse); if (flash < 0.3f) kind = mode; }
        boolean ringOn = now - ringT < 700, pillOn = now < pillUntil;
        if (a < 0.01f && !ringOn && !pillOn && !held) { running = false; return; }

        if (a >= 0.01f && pm != null) {
            p.setShader(shaders[kind]);
            float[][] layers = {{28, .07f}, {16, .16f}, {8, .38f}, {3, 1f}};
            for (float[] L : layers) {
                p.setStrokeWidth(L[0] * dp);
                p.setAlpha((int) (255 * Math.min(1f, L[1] * a)));
                c.drawPath(border, p);
            }
            p.setShader(null);
            // a light running around the edge
            comet = (comet + dt * (0.35f + 0.6f * a)) % 1f;
            float s0 = comet * len, s1 = s0 + 0.14f * len;
            seg.reset();
            pm.getSegment(s0, Math.min(s1, len), seg, true);
            if (s1 > len) pm.getSegment(0, s1 - len, seg, true);
            p.setColor(kind == LISTEN ? 0xffbff6ff : PALETTE[kind][0]);
            p.setStrokeWidth(12 * dp); p.setAlpha((int) (80 * a)); c.drawPath(seg, p);
            p.setStrokeWidth(3.5f * dp); p.setAlpha((int) (255 * a)); c.drawPath(seg, p);
            // inward sweep on execute
            if (flash > 0.05f && flashKind == DONE) {
                float k = 1 - flash, in = k * 90 * dp;
                p.setColor(0xff3fe3ff);
                p.setStrokeWidth(3 * dp);
                p.setAlpha((int) (200 * flash));
                c.drawRoundRect(in, in, getWidth() - in, getHeight() - in, radius, radius, p);
            }
        }
        if (ringOn) {
            float k = (now - ringT) / 700f;
            p.setShader(null);
            p.setColor(0xffffffff);
            p.setStrokeWidth(3 * dp);
            p.setAlpha((int) (255 * (1 - k)));
            c.drawCircle(ringX, ringY, (10 + 46 * k) * dp, p);
            p.setColor(0xff3fe3ff);
            p.setAlpha((int) (160 * (1 - k)));
            c.drawCircle(ringX, ringY, (6 + 24 * k) * dp, p);
        }
        if (pillOn && !pill.isEmpty()) {
            float fade = Math.min(1f, (pillUntil - now) / 300f);
            String t = pill;
            float maxW = getWidth() - 48 * dp;
            while (tp.measureText(t) > maxW - 32 * dp && t.length() > 4) t = t.substring(0, t.length() - 2);
            if (!t.equals(pill)) t = t + "…";
            float tw = tp.measureText(t), w = tw + 36 * dp, h = 38 * dp, x = (getWidth() - w) / 2, y = 34 * dp;
            bp.setStyle(Paint.Style.FILL);
            bp.setColor(0xe0101436);
            bp.setAlpha((int) (224 * fade));
            c.drawRoundRect(x, y, x + w, y + h, h / 2, h / 2, bp);
            bp.setStyle(Paint.Style.STROKE);
            bp.setStrokeWidth(1.6f * dp);
            bp.setColor(PALETTE[pillKind][pillKind == LISTEN ? 2 : 0]);
            bp.setAlpha((int) (255 * fade));
            c.drawRoundRect(x, y, x + w, y + h, h / 2, h / 2, bp);
            tp.setAlpha((int) (255 * fade));
            c.drawText(t, x + 18 * dp, y + h / 2 + tp.getTextSize() * 0.36f, tp);
        }
        postInvalidateOnAnimation();
    }
}
