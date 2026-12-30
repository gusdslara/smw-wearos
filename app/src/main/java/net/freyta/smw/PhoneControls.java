package net.freyta.smw;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import org.libsdl.app.SDLActivity;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * On-screen SNES pad for the phone: d-pad on the left, A/B/X/Y diamond on the right, L/R above them,
 * SELECT/START below, same colors as the watch overlay.
 *
 * <p>Every finger is independent. The areas of neighbouring face buttons overlap on purpose, so one
 * thumb between Y and B holds both (run and jump, as on the real pad), and a finger can slide from one
 * button to another without lifting.
 */
@SuppressWarnings("ViewConstructor")
final class PhoneControls extends View {
    // Keys mapped in smw.ini ([KeyMap] Controls = y, h, g, j, v, n, x, z, s, a, c, b).
    static final int UP = KeyEvent.KEYCODE_Y, DOWN = KeyEvent.KEYCODE_H;
    static final int LEFT = KeyEvent.KEYCODE_G, RIGHT = KeyEvent.KEYCODE_J;
    static final int START = KeyEvent.KEYCODE_N, SELECT = KeyEvent.KEYCODE_V;
    static final int A = KeyEvent.KEYCODE_X, B = KeyEvent.KEYCODE_Z;
    static final int X = KeyEvent.KEYCODE_S, Y = KeyEvent.KEYCODE_A;
    static final int L = KeyEvent.KEYCODE_C, R = KeyEvent.KEYCODE_B;

    interface Host { void onMenu(); }

    /** The native loop polls once per frame: a shorter press would be lost. */
    private static final long MIN_PRESS_MS = 50;
    private static final int[] OPACITY = {25, 50, 75, 100};

    private static final int ROLE_NONE = 0, ROLE_PAD = 1, ROLE_FACE = 2, ROLE_KEY = 3, ROLE_MENU = 4;

    private static final class Finger { int role; int key; float x, y; }

    private static final class Face {
        final int key; final String label; final int color; float x, y;
        Face(int key, String label, int color) { this.key = key; this.label = label; this.color = color; }
    }

    private static final class Pill {
        final int key; final String label; final int color; final RectF box = new RectF();
        Pill(int key, String label, int color) { this.key = key; this.label = label; this.color = color; }
    }

    private final Host host;
    private final SharedPreferences prefs;
    private final Vibrator vibrator;
    private final Map<Integer, Finger> fingers = new HashMap<>();
    private final Map<Integer, Long> held = new HashMap<>();  // key -> time it went down

    private final Face[] faces = {
            new Face(A, "A", 0xFF66F28C), new Face(B, "B", 0xFFFF7366),
            new Face(X, "X", 0xFF73B8FF), new Face(Y, "Y", 0xFFFFD959)};
    private final Pill pillL = new Pill(L, "L", 0xFFFFD959), pillR = new Pill(R, "R", 0xFFFFD959);
    private final Pill pillSelect = new Pill(SELECT, "SELECT", 0xFFD99EFF), pillStart = new Pill(START, "START", 0xFF73B8FF);
    private final Pill[] pills = {pillL, pillR, pillSelect, pillStart};
    private final RectF menuBox = new RectF();
    private float padX, padY, padR, faceX, faceY, faceR, faceStep;
    private final Rect safe = new Rect();
    private float gameBottom;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cross = new Path();
    private int opacity;
    private boolean vibrate;

    PhoneControls(Context c, SharedPreferences prefs, Host host) {
        super(c);
        this.host = host;
        this.prefs = prefs;
        vibrator = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        opacity = prefs.getInt("opacity", 75);
        vibrate = prefs.getBoolean("vibrate", true);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        setContentDescription(Ui.t("Controles do jogo", "Game controls"));
    }

    int opacity() { return opacity; }

    void cycleOpacity() {
        int i = 0;
        while (i < OPACITY.length && OPACITY[i] != opacity) i++;
        opacity = OPACITY[(i + 1) % OPACITY.length];
        prefs.edit().putInt("opacity", opacity).apply();
        invalidate();
    }

    boolean vibrates() { return vibrate; }

    void toggleVibrate() {
        vibrate = !vibrate;
        prefs.edit().putBoolean("vibrate", vibrate).apply();
        buzz();
    }

    /** Safe area (cutouts) and, in portrait, where the game picture ends. */
    void setArea(Rect safe, float gameBottom) {
        this.safe.set(safe);
        this.gameBottom = gameBottom;
        place(getWidth(), getHeight());
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    // ------------------------------------------------------------------ layout

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) { place(w, h); }

    private void place(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float l = safe.left, t = safe.top, r = w - safe.right, b = h - safe.bottom;
        boolean portrait = h > w;
        // Shrinks a little on small screens; never below 48dp targets.
        float k = Math.min(1f, Math.min((r - l) / dp(portrait ? 350 : 560), (portrait ? b - t : (b - t) * 1.45f) / dp(520)));
        padR = dp(78) * Math.max(k, .8f);
        faceR = Math.max(dp(28) * k, dp(24));
        faceStep = dp(51) * Math.max(k, .85f);
        float edge = dp(16), pw = dp(76), ph = dp(48), gap = dp(12);
        float cluster = faceStep + faceR;
        padX = l + edge + padR;
        faceX = r - edge - cluster;
        if (portrait) {
            float bottomRow = b - dp(12) - ph;
            padY = faceY = Math.max(gameBottom + dp(72) + padR, bottomRow - dp(28) - padR);
            float cx = (l + r) / 2;
            pillSelect.box.set(cx - gap / 2 - pw, bottomRow, cx - gap / 2, bottomRow + ph);
            pillStart.box.set(cx + gap / 2, bottomRow, cx + gap / 2 + pw, bottomRow + ph);
            float top = padY - padR - dp(20) - ph;
            pillL.box.set(l + edge, top, l + edge + pw, top + ph);
            pillR.box.set(r - edge - pw, top, r - edge, top + ph);
            menuBox.set(cx - ph / 2, top, cx + ph / 2, top + ph);
        } else {
            float bottomRow = b - dp(8) - ph;
            padY = faceY = Math.max(t + dp(8) + ph + dp(8) + padR, bottomRow - dp(12) - padR);
            pillSelect.box.set(padX - pw / 2, bottomRow, padX + pw / 2, bottomRow + ph);
            pillStart.box.set(faceX - pw / 2, bottomRow, faceX + pw / 2, bottomRow + ph);
            float top = t + dp(8);
            pillL.box.set(l + edge, top, l + edge + pw, top + ph);
            pillR.box.set(r - edge - pw, top, r - edge, top + ph);
            menuBox.set(pillL.box.right + gap, top, pillL.box.right + gap + ph, top + ph);
        }
        for (Face f : faces) {
            f.x = faceX + (f.key == A ? faceStep : f.key == Y ? -faceStep : 0);
            f.y = faceY + (f.key == B ? faceStep : f.key == X ? -faceStep : 0);
        }
        float arm = padR * .30f, len = padR * .84f;
        cross.reset();
        cross.moveTo(padX - arm, padY - len);
        cross.lineTo(padX + arm, padY - len); cross.lineTo(padX + arm, padY - arm);
        cross.lineTo(padX + len, padY - arm); cross.lineTo(padX + len, padY + arm);
        cross.lineTo(padX + arm, padY + arm); cross.lineTo(padX + arm, padY + len);
        cross.lineTo(padX - arm, padY + len); cross.lineTo(padX - arm, padY + arm);
        cross.lineTo(padX - len, padY + arm); cross.lineTo(padX - len, padY - arm);
        cross.lineTo(padX - arm, padY - arm);
        cross.close();
        if (Build.VERSION.SDK_INT >= 29) {  // no "back" gesture from the thumbs
            setSystemGestureExclusionRects(Arrays.asList(
                    new Rect(0, (int) (padY - padR), (int) (padX + padR), (int) (padY + padR)),
                    new Rect((int) (faceX - cluster), (int) (faceY - cluster), w, (int) (faceY + cluster))));
        }
        invalidate();
    }

    // ------------------------------------------------------------------ touch

    private Finger land(float x, float y) {
        Finger f = new Finger();
        float grow = dp(6);
        if (hit(menuBox, x, y, grow)) { f.role = ROLE_MENU; return f; }
        for (Pill p : pills) if (hit(p.box, x, y, grow)) { f.role = ROLE_KEY; f.key = p.key; return f; }
        if (dist(x, y, padX, padY) < padR * 1.35f) f.role = ROLE_PAD;
        else if (dist(x, y, faceX, faceY) < faceStep + faceR * 1.7f) f.role = ROLE_FACE;
        return f;
    }

    private static boolean hit(RectF r, float x, float y, float grow) {
        return x >= r.left - grow && x <= r.right + grow && y >= r.top - grow && y <= r.bottom + grow;
    }

    private static float dist(float x, float y, float x2, float y2) {
        return (float) Math.hypot(x - x2, y - y2);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int i = e.getActionIndex(), id = e.getPointerId(i);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                Finger f = land(e.getX(i), e.getY(i));
                f.x = e.getX(i); f.y = e.getY(i);
                fingers.put(id, f);
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int p = 0; p < e.getPointerCount(); p++) {
                    Finger f = fingers.get(e.getPointerId(p));
                    if (f != null) { f.x = e.getX(p); f.y = e.getY(p); }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                Finger f = fingers.remove(id);
                if (f != null && f.role == ROLE_MENU && hit(menuBox, e.getX(i), e.getY(i), dp(6))) {
                    releaseAll();
                    host.onMenu();
                    return true;
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                fingers.clear();
                break;
            default:
                break;
        }
        apply();
        return true;
    }

    /** Keys wanted by all fingers together, compared with the ones held now. */
    private void apply() {
        Set<Integer> want = new HashSet<>();
        for (Finger f : fingers.values()) {
            if (f.role == ROLE_KEY) want.add(f.key);
            else if (f.role == ROLE_PAD) steer(f.x - padX, f.y - padY, want);
            else if (f.role == ROLE_FACE) press(f.x, f.y, want);
        }
        long now = SystemClock.uptimeMillis();
        boolean fresh = false;
        for (int k : want) {
            if (held.containsKey(k)) continue;
            held.put(k, now);
            SDLActivity.onNativeKeyDown(k);
            fresh |= k != UP && k != DOWN && k != LEFT && k != RIGHT;
        }
        for (Iterator<Map.Entry<Integer, Long>> it = held.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Long> h = it.next();
            if (want.contains(h.getKey())) continue;
            long left = h.getValue() + MIN_PRESS_MS - now;
            if (left > 0) { removeCallbacks(again); postDelayed(again, left); continue; }
            SDLActivity.onNativeKeyUp(h.getKey());
            it.remove();
        }
        if (fresh) buzz();
        invalidate();
    }

    private final Runnable again = this::apply;

    private void press(float x, float y, Set<Integer> want) {
        float reach = faceStep * .80f;  // more than half the way to the neighbour: the middle holds both
        for (Face f : faces) if (dist(x, y, f.x, f.y) <= reach) want.add(f.key);
    }

    /** 8 directions; mostly horizontal never adds up/down (no ducking or climbing while walking). */
    private void steer(float dx, float dy, Set<Integer> want) {
        if (Math.hypot(dx, dy) < padR * .22f) return;
        double ang = Math.toDegrees(Math.atan2(dy, dx));  // 0 = right, 90 = down
        if (ang > -62 && ang < 62) want.add(RIGHT);
        if (ang > 118 || ang < -118) want.add(LEFT);
        if (ang > 30 && ang < 150) want.add(DOWN);
        if (ang < -30 && ang > -150) want.add(UP);
    }

    void releaseAll() {
        fingers.clear();
        removeCallbacks(again);
        for (int k : held.keySet()) SDLActivity.onNativeKeyUp(k);
        held.clear();
        invalidate();
    }

    private void buzz() {
        if (!vibrate || vibrator == null || !vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE));
            else vibrator.vibrate(12);
        } catch (RuntimeException ignored) {}
    }

    // ------------------------------------------------------------------ drawing

    private int alpha(int color, float a) {
        return Color.argb(Math.round(255 * a * opacity / 100f), Color.red(color), Color.green(color), Color.blue(color));
    }

    private int white(float a) { return alpha(Color.WHITE, a); }

    @Override
    protected void onDraw(Canvas c) {
        stroke.setStrokeWidth(dp(2));
        // D-pad
        fill.setColor(alpha(0xFF000000, .30f));
        c.drawCircle(padX, padY, padR, fill);
        stroke.setColor(white(.35f));
        c.drawCircle(padX, padY, padR, stroke);
        fill.setColor(white(.22f));
        c.drawPath(cross, fill);
        stroke.setColor(white(.65f));
        c.drawPath(cross, stroke);
        int dh = held.containsKey(RIGHT) ? 1 : held.containsKey(LEFT) ? -1 : 0;
        int dv = held.containsKey(DOWN) ? 1 : held.containsKey(UP) ? -1 : 0;
        if (dh != 0 || dv != 0) {
            fill.setColor(white(.85f));
            float n = dh != 0 && dv != 0 ? .42f : .57f;
            c.drawCircle(padX + dh * padR * n, padY + dv * padR * n, padR * .2f, fill);
        }
        // Face buttons
        for (Face f : faces) {
            boolean on = held.containsKey(f.key);
            fill.setColor(alpha(f.color, on ? .85f : .32f));
            c.drawCircle(f.x, f.y, faceR, fill);
            stroke.setColor(alpha(f.color, 1f));
            c.drawCircle(f.x, f.y, faceR, stroke);
            label(c, f.label, f.x, f.y, dp(20));
        }
        for (Pill p : pills) {
            boolean on = held.containsKey(p.key);
            box(c, p.box, p.color, on);
            label(c, p.label, p.box.centerX(), p.box.centerY(), p.label.length() > 1 ? dp(13) : dp(18));
        }
        // Menu (Lucide "menu")
        box(c, menuBox, Color.WHITE, false);
        stroke.setColor(white(1f));
        float mx = menuBox.centerX(), my = menuBox.centerY(), u = dp(1);
        for (int i = -1; i <= 1; i++) c.drawLine(mx - 8 * u, my + 6 * u * i, mx + 8 * u, my + 6 * u * i, stroke);
    }

    private void box(Canvas c, RectF r, int color, boolean on) {
        // Drawn a little smaller than the 48dp target.
        float in = dp(5), rad = dp(12);
        RectF d = new RectF(r.left, r.top + in, r.right, r.bottom - in);
        fill.setColor(alpha(0xFF000000, .30f));
        c.drawRoundRect(d, rad, rad, fill);
        fill.setColor(alpha(color, on ? .70f : .18f));
        c.drawRoundRect(d, rad, rad, fill);
        stroke.setColor(alpha(color, .75f));
        c.drawRoundRect(d, rad, rad, stroke);
    }

    private void label(Canvas c, String s, float x, float y, float size) {
        text.setTextSize(size);
        text.setColor(white(1f));
        text.setShadowLayer(dp(2), 0, dp(.5f), alpha(0xFF000000, .8f));
        c.drawText(s, x, y - (text.descent() + text.ascent()) / 2, text);
    }
}
