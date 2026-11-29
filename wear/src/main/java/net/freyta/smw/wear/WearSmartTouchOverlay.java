package net.freyta.smw.wear;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import org.libsdl.app.SDLActivity;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Touch controls for Super Mario World on a round watch. Two layouts, picked in the swipe-down
 * menu; the last one used is restored on the next launch.
 *
 * <b>Gestures</b> (one finger does everything):
 * <ul>
 *   <li>Drag anywhere = d-pad (the anchor follows the finger). Drag to the edge = run (Y held).</li>
 *   <li>Tap: right half = B (jump), left half = A (spin jump); top = L / SELECT / R; bottom = START.</li>
 *   <li>While one finger walks or runs, a second finger presses B (right) or A (left) at once and
 *       holds it for as long as it touches (hold = higher jump).</li>
 * </ul>
 * <b>Joystick</b>: a floating stick appears wherever the thumb lands on the left side (push it to
 * the edge = run). A and B sit on the right rim like a SNES pad (A outer, B below) with a gap
 * between them. L / START / R on the top rim, SELECT on the bottom rim; rim labels only show
 * when touched. Every finger works independently, so walk + run + jump + spin can be combined.
 *
 * <b>Menu</b>: swipe up from the bottom edge, or hold the top centre (Galaxy watches keep a
 * swipe down from the top for their quick settings). Control layout, zoom, wrist jump on/off, SELECT.
 * The game is paused while it is open.
 */
public class WearSmartTouchOverlay extends View {

    public static boolean SHOW_CONTROLS_FOR_PRINT = false;

    // Keys mapped in smw.ini ([KeyMap] Controls = y, h, g, j, v, n, x, z, s, a, c, b).
    public static final int KEY_UP = KeyEvent.KEYCODE_Y;
    public static final int KEY_DOWN = KeyEvent.KEYCODE_H;
    public static final int KEY_LEFT = KeyEvent.KEYCODE_G;
    public static final int KEY_RIGHT = KeyEvent.KEYCODE_J;
    public static final int KEY_START = KeyEvent.KEYCODE_N;
    public static final int KEY_SELECT = KeyEvent.KEYCODE_V;
    public static final int KEY_A = KeyEvent.KEYCODE_X;  // spin jump
    public static final int KEY_B = KeyEvent.KEYCODE_Z;  // jump / confirm
    public static final int KEY_X = KeyEvent.KEYCODE_S;
    public static final int KEY_Y = KeyEvent.KEYCODE_A;  // run / fireball / carry
    public static final int KEY_L = KeyEvent.KEYCODE_C;
    public static final int KEY_R = KeyEvent.KEYCODE_B;
    public static final int KEY_PAUSE = KeyEvent.KEYCODE_P;

    public static final int MODE_GESTURES = 0;
    public static final int MODE_JOYSTICK = 1;

    /** Activity side of the menu: zoom and wrist jump live there. */
    public interface Host {
        int zoomPercent();
        void cycleZoom();
        boolean wristJump();
        void setWristJump(boolean on);
    }

    private static final String PREFS = "controls";
    private static final float SWIPE = 0.12f;          // fraction of R before a drag counts
    private static final float STICK_MAX = 0.25f;      // gesture d-pad: anchor follows beyond this
    private static final float RUN_AT = 0.85f;         // deflection (0..1) that holds Y
    private static final float RUN_RELEASE = 0.70f;
    private static final float TOP_BAND = 0.62f;       // y < cy - TOP_BAND*R: top buttons / menu
    private static final float BOTTOM_BAND = 0.62f;    // gesture mode: START
    private static final float MENU_PULL = 0.30f;      // drag this far from the top/bottom edge = menu
    private static final float MENU_EDGE = 0.80f;      // y > cy + MENU_EDGE*R: bottom edge, swipe up = menu
    private static final long MENU_HOLD_MS = 550;      // hold the top centre this long = menu
    private static final long TAP_HOLD_MS = 90;
    private static final long FLASH_MS = 280;

    // Joystick layout (fractions of R from the centre).
    private static final float JOY_R = 0.28f;          // floating stick radius
    private static final float B_X = 0.45f, B_Y = 0.50f;
    private static final float A_X = 0.76f, A_Y = 0.02f;
    private static final float BTN_R = 0.20f;          // drawn radius
    private static final float BTN_HIT = 0.24f;        // hit radius (the gap between B and A stays dead)

    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Vibrator vibrator;
    private Host host;

    private int mode;
    private boolean menuOpen;
    private boolean menuDownSeen;  // ignore the lift of the finger that opened the menu
    private long lastTouchEndTime;
    private long lastButtonTime;

    private static final int K_PENDING = 0, K_DIR = 1, K_BTN = 2, K_STICK = 3, K_TOP = 4, K_IGNORED = 5, K_MENU = 6;

    private static final class Touch {
        int kind;
        float x0, y0, x, y;   // x0/y0: anchor (gesture d-pad) or start
        long t0;
        int key;              // K_BTN: held key
        String label;
        float sx, sy;         // where the finger first touched
        boolean fromBottom;   // started on the bottom edge: a swipe up opens the menu
    }

    private final Map<Integer, Touch> touches = new HashMap<>();

    // Direction state (one d-pad shared by the gesture finger or the stick).
    private int dirH, dirV;          // held horizontal / vertical keys (0 = none)
    private boolean running;         // Y held by deflection
    private float knobX, knobY;      // joystick knob offset for drawing (fraction of JOY_R)
    private float stickX, stickY;    // floating stick centre while a finger holds it

    private final Map<String, Long> flashes = new HashMap<>();
    private boolean isArmJumpHolding;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final RectF row = new RectF();

    public WearSmartTouchOverlay(Context context) {
        super(context);
        vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        mode = prefs.getInt("mode", MODE_GESTURES);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        fill.setStyle(Paint.Style.FILL);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        text.setColor(Color.WHITE);
        text.setShadowLayer(4f, 0, 1.5f, Color.argb(220, 0, 0, 0));
        setWillNotDraw(false);
        setElevation(100f);
    }

    public void setHost(Host host) { this.host = host; }

    public int getMode() { return mode; }

    private static boolean pt() { return Locale.getDefault().getLanguage().equals("pt"); }

    // ------------------------------------------------------------------ feedback

    public void buzz(long millis) {
        if (vibrator == null) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(millis, VibrationEffect.DEFAULT_AMPLITUDE));
            else vibrator.vibrate(millis);
        } catch (Exception ignored) {}
    }

    private void flash(String label) {
        flashes.put(label, System.currentTimeMillis());
        postInvalidateOnAnimation();
    }

    /** Wrist flick: full-height jump (B held 340 ms). Also used while walking/running. */
    public void triggerArmHighJump() {
        if (isArmJumpHolding || menuOpen) return;
        isArmJumpHolding = true;
        buzz(35);
        flash("B");
        pressKey(KEY_B);
        handler.postDelayed(() -> { releaseKey(KEY_B); isArmJumpHolding = false; }, 340);
    }

    /** True while a finger is down or for guardMs after the last one lifted (crown/bezel guard). */
    public boolean isTouchGuarded(long guardMs) {
        return !touches.isEmpty() || System.currentTimeMillis() - lastTouchEndTime < guardMs;
    }

    /** A button was pressed in the last ms milliseconds (a tap shakes the watch a little). */
    public boolean buttonPressedWithin(long ms) {
        return System.currentTimeMillis() - lastButtonTime < ms;
    }

    // ------------------------------------------------------------------ keys

    private void pressKey(int key) { if (key != 0) SDLActivity.onNativeKeyDown(key); }
    private void releaseKey(int key) { if (key != 0) SDLActivity.onNativeKeyUp(key); }

    private void tapKey(final int key, String label) {
        if (key == 0) return;
        pressKey(key);
        flash(label);
        lastButtonTime = System.currentTimeMillis();
        if (!"B".equals(label) && !"A".equals(label)) buzz(20);
        handler.postDelayed(() -> releaseKey(key), TAP_HOLD_MS);
    }

    private static int keyFor(String label) {
        switch (label) {
            case "A": return KEY_A;
            case "B": return KEY_B;
            case "START": return KEY_START;
            case "SELECT": return KEY_SELECT;
            case "L": return KEY_L;
            case "R": return KEY_R;
            default: return 0;
        }
    }

    /**
     * Sets the d-pad from a deflection (dx, dy in px, full = max px). Diagonals are allowed (SMW uses
     * down+left/right to duck-slide, up+direction for vines). Deflection past RUN_AT holds Y.
     */
    private void steer(float dx, float dy, float max) {
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        float n = max > 0 ? Math.min(1f, d / max) : 0f;
        int h = 0, v = 0;
        if (n > 0.30f) {
            double ang = Math.toDegrees(Math.atan2(dy, dx));  // 0 = right, 90 = down
            // 8 sectors, horizontal ones a bit wider: walking is what matters most.
            if (ang > -67.5 && ang < 67.5) h = KEY_RIGHT;
            if (ang > 112.5 || ang < -112.5) h = KEY_LEFT;
            if (ang > 22.5 && ang < 157.5) v = KEY_DOWN;
            if (ang < -22.5 && ang > -157.5) v = KEY_UP;
            // Mostly horizontal: no accidental up/down (no climbing/ducking while walking).
            if (h != 0 && Math.abs(dy) < Math.abs(dx) * 0.55f) v = 0;
        }
        if (h != dirH) { releaseKey(dirH); dirH = h; pressKey(h); }
        if (v != dirV) { releaseKey(dirV); dirV = v; pressKey(v); }
        boolean run = h != 0 && (running ? n > RUN_RELEASE : n >= RUN_AT);
        if (run != running) {
            running = run;
            if (run) { pressKey(KEY_Y); flash("RUN"); } else releaseKey(KEY_Y);
        }
        postInvalidateOnAnimation();
    }

    private void releaseDirection() {
        releaseKey(dirH); releaseKey(dirV);
        dirH = dirV = 0;
        if (running) { releaseKey(KEY_Y); running = false; }
        knobX = knobY = 0;
        postInvalidateOnAnimation();
    }

    // ------------------------------------------------------------------ hit tests

    private String topButtonAt(float x, float cx, float R) {
        if (x <= cx - 0.30f * R) return "L";
        if (x >= cx + 0.30f * R) return "R";
        return mode == MODE_JOYSTICK ? "START" : "SELECT";
    }

    /** Joystick mode: B / A circles, or null (the gap between them is dead on purpose). */
    private String joyButtonAt(float x, float y, float cx, float cy, float R) {
        float db = dist(x, y, cx + B_X * R, cy + B_Y * R);
        float da = dist(x, y, cx + A_X * R, cy + A_Y * R);
        if (db <= BTN_HIT * R && db <= da) return "B";
        if (da <= BTN_HIT * R) return "A";
        return null;
    }

    private static float dist(float x, float y, float x2, float y2) {
        float dx = x - x2, dy = y - y2;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        int id = e.getPointerId(idx);
        long now = System.currentTimeMillis();
        float cx = getWidth() / 2f, cy = getHeight() / 2f, R = Math.min(cx, cy);

        if (menuOpen) {
            if (action == MotionEvent.ACTION_DOWN) menuDownSeen = true;
            if (action == MotionEvent.ACTION_UP && menuDownSeen) {
                menuDownSeen = false;
                menuTap(e.getX(idx), e.getY(idx), cx, cy, R);
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) lastTouchEndTime = now;
            return true;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                float x = e.getX(idx), y = e.getY(idx);
                Touch t = new Touch();
                t.x0 = t.x = t.sx = x; t.y0 = t.y = t.sy = y; t.t0 = now;
                touches.put(id, t);
                if (y < cy - TOP_BAND * R) {  // top rim: button, or hold the centre for the menu
                    t.kind = K_TOP;
                    if (Math.abs(x - cx) < 0.30f * R) {
                        handler.postDelayed(() -> {
                            if (touches.get(id) == t && t.kind == K_TOP && !menuOpen
                                    && Math.abs(t.y - t.y0) < SWIPE * R && Math.abs(t.x - t.x0) < SWIPE * R) {
                                openMenu();
                            }
                        }, MENU_HOLD_MS);
                    }
                    break;
                }
                t.fromBottom = y > cy + MENU_EDGE * R && Math.abs(x - cx) < 0.45f * R;
                if (t.fromBottom && mode == MODE_JOYSTICK) { t.kind = K_TOP; break; }  // SELECT, or pull up = menu
                if (mode == MODE_JOYSTICK) {
                    String b = joyButtonAt(x, y, cx, cy, R);
                    if (b != null) { holdButton(t, b); break; }
                    boolean stickFree = true;
                    for (Touch o : touches.values()) if (o.kind == K_STICK) stickFree = false;
                    if (stickFree && x < cx + 0.05f * R) {
                        t.kind = K_STICK;  // floating: the stick is centred where the thumb lands
                        stickX = x; stickY = y;
                        stickTo(t, cx, cy, R);
                    } else {
                        t.kind = K_IGNORED;
                    }
                } else {
                    boolean walking = false;
                    for (Touch o : touches.values()) if (o != t && (o.kind == K_DIR || o.kind == K_PENDING)) walking = true;
                    if (walking) {
                        // Second finger while walking: jump (right) / spin (left) right away, held.
                        holdButton(t, x >= cx ? "B" : "A");
                    } else {
                        t.kind = K_PENDING;
                    }
                }
                break;
            }

            case MotionEvent.ACTION_MOVE: {
                for (int i = 0; i < e.getPointerCount(); i++) {
                    Touch t = touches.get(e.getPointerId(i));
                    if (t == null) continue;
                    t.x = e.getX(i); t.y = e.getY(i);
                    if (t.fromBottom && t.sy - t.y > MENU_PULL * R
                            && Math.abs(t.x - t.sx) < t.sy - t.y) {  // swipe up from the bottom edge
                        openMenu();
                        return true;
                    }
                    if (t.kind == K_TOP) {
                        if (t.y - t.y0 > MENU_PULL * R) { openMenu(); return true; }
                    } else if (t.kind == K_STICK) {
                        stickTo(t, cx, cy, R);
                    } else if (t.kind == K_PENDING || t.kind == K_DIR) {
                        float dx = t.x - t.x0, dy = t.y - t.y0;
                        float d = (float) Math.sqrt(dx * dx + dy * dy), max = STICK_MAX * R;
                        if (d > max) {  // anchor follows the finger: reversing is always quick
                            t.x0 = t.x - dx / d * max; t.y0 = t.y - dy / d * max;
                            dx = t.x - t.x0; dy = t.y - t.y0;
                        }
                        if (t.kind == K_PENDING && d >= SWIPE * R) t.kind = K_DIR;
                        if (t.kind == K_DIR) steer(dx, dy, max);
                    }
                }
                break;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                Touch t = touches.remove(id);
                if (t != null) finish(t, now, cx, cy, R);
                lastTouchEndTime = now;
                break;
            }

            case MotionEvent.ACTION_CANCEL:
                lastTouchEndTime = now;
                reset();
                break;
        }
        return true;
    }

    private void holdButton(Touch t, String label) {
        t.kind = K_BTN;
        t.label = label;
        t.key = keyFor(label);
        pressKey(t.key);
        lastButtonTime = System.currentTimeMillis();
        flash(label);
    }

    private void stickTo(Touch t, float cx, float cy, float R) {
        float max = JOY_R * R;
        float dx = t.x - stickX, dy = t.y - stickY;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d > max) {  // the stick follows the thumb past its rim, so reversing stays quick
            stickX = t.x - dx / d * max; stickY = t.y - dy / d * max;
            dx = t.x - stickX; dy = t.y - stickY;
        }
        knobX = dx / max; knobY = dy / max;
        steer(dx, dy, max);
    }

    private void finish(Touch t, long now, float cx, float cy, float R) {
        switch (t.kind) {
            case K_BTN: {
                final int key = t.key;
                long held = now - t.t0;
                if (held < TAP_HOLD_MS) handler.postDelayed(() -> releaseKey(key), TAP_HOLD_MS - held);
                else releaseKey(key);
                break;
            }
            case K_STICK:
            case K_DIR:
                releaseDirection();
                break;
            case K_TOP:
                if (Math.abs(t.y - t.y0) < SWIPE * R && Math.abs(t.x - t.x0) < SWIPE * R) {
                    String b = t.fromBottom ? "SELECT" : topButtonAt(t.x0, cx, R);
                    tapKey(keyFor(b), b);
                }
                break;
            case K_PENDING: {
                float dx = t.x - t.x0, dy = t.y - t.y0;
                if (Math.sqrt(dx * dx + dy * dy) >= SWIPE * R * 0.65f) {
                    // Quick flick: one step in that direction.
                    steer(dx, dy, SWIPE * R);
                    handler.postDelayed(this::releaseDirection, 140);
                } else if (t.y0 > cy + BOTTOM_BAND * R) {
                    tapKey(KEY_START, "START");
                } else {
                    String b = t.x0 >= cx ? "B" : "A";
                    tapKey(keyFor(b), b);
                }
                break;
            }
            default:
                break;
        }
    }

    public void reset() {
        for (Touch t : touches.values()) if (t.kind == K_BTN) releaseKey(t.key);
        touches.clear();
        releaseDirection();
    }

    // ------------------------------------------------------------------ menu

    private void openMenu() {
        reset();
        menuOpen = true;
        menuDownSeen = false;
        buzz(20);
        tapKey(KEY_PAUSE, "");
        invalidate();
    }

    private void closeMenu() {
        menuOpen = false;
        tapKey(KEY_PAUSE, "");
        invalidate();
    }

    private String[] menuRows() {
        boolean pt = pt();
        String ctl = mode == MODE_JOYSTICK ? (pt ? "Controle: Joystick" : "Controls: Joystick")
                                           : (pt ? "Controle: Gestos" : "Controls: Gestures");
        String zoom = "Zoom: " + (host != null ? host.zoomPercent() : 100) + "%";
        boolean wrist = host != null && host.wristJump();
        String w = (pt ? "Pulo de pulso: " : "Wrist jump: ") + (wrist ? (pt ? "ligado" : "on") : (pt ? "desligado" : "off"));
        return new String[]{ctl, zoom, w, pt ? "SELECT (item reserva)" : "SELECT (reserve item)", pt ? "Voltar ao jogo" : "Back to game"};
    }

    private float rowTop(int i, float cy, float R) { return cy - 0.62f * R + i * 0.26f * R; }

    private void menuTap(float x, float y, float cx, float cy, float R) {
        String[] rows = menuRows();
        for (int i = 0; i < rows.length; i++) {
            float top = rowTop(i, cy, R);
            if (y >= top && y < top + 0.24f * R) {
                buzz(15);
                switch (i) {
                    case 0:
                        mode = mode == MODE_JOYSTICK ? MODE_GESTURES : MODE_JOYSTICK;
                        prefs.edit().putInt("mode", mode).apply();
                        break;
                    case 1: if (host != null) host.cycleZoom(); break;
                    case 2: if (host != null) host.setWristJump(!host.wristJump()); break;
                    case 3: closeMenu(); handler.postDelayed(() -> tapKey(KEY_SELECT, "SELECT"), 120); return;
                    default: closeMenu(); return;
                }
                invalidate();
                return;
            }
        }
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float cx = w / 2f, cy = h / 2f, R = Math.min(cx, cy);
        long now = System.currentTimeMillis();
        boolean animating = false;

        if (menuOpen) { drawMenu(c, cx, cy, R); return; }

        // Menu handle: a short bar at the bottom rim (swipe up from it), always faintly visible.
        stroke.setStrokeWidth(Math.max(3f, R * 0.025f));
        stroke.setColor(Color.argb(90, 255, 255, 255));
        c.drawLine(cx - R * 0.08f, cy + R * 0.94f, cx + R * 0.08f, cy + R * 0.94f, stroke);

        if (mode == MODE_JOYSTICK) {
            // Stick base + knob.
            // Floating stick: only drawn while a thumb holds it.
            boolean stickHeld = false;
            for (Touch t : touches.values()) if (t.kind == K_STICK) stickHeld = true;
            if (stickHeld) {
                float bx = stickX, by = stickY, jr = JOY_R * R;
                fill.setColor(Color.argb(55, 255, 255, 255));
                c.drawCircle(bx, by, jr, fill);
                stroke.setStrokeWidth(Math.max(2f, R * 0.012f));
                stroke.setColor(running ? Color.argb(200, 255, 180, 0) : Color.argb(110, 255, 255, 255));
                c.drawCircle(bx, by, jr, stroke);
                fill.setColor(Color.argb(150, 255, 255, 255));
                c.drawCircle(bx + knobX * jr, by + knobY * jr, jr * 0.42f, fill);
            }
            animating |= drawRound(c, "B", cx + B_X * R, cy + B_Y * R, BTN_R * R, Color.rgb(255, 115, 102), now);
            animating |= drawRound(c, "A", cx + A_X * R, cy + A_Y * R, BTN_R * R, Color.rgb(102, 242, 140), now);
        }

        // Rim arcs: flash on press (always visible for promo shots).
        String[] labels = mode == MODE_JOYSTICK ? new String[]{"L", "START", "R", "SELECT"} : new String[]{"L", "SELECT", "R", "A", "B", "START", "RUN"};
        for (String label : labels) animating |= drawArc(c, label, cx, cy, R, now);

        // Gesture mode: direction arc while walking.
        if (mode == MODE_GESTURES && (dirH != 0 || dirV != 0)) {
            float ang = (float) Math.toDegrees(Math.atan2(dirV == KEY_DOWN ? 1 : dirV == KEY_UP ? -1 : 0,
                    dirH == KEY_RIGHT ? 1 : dirH == KEY_LEFT ? -1 : 0));
            float lw = Math.max(4f, R * 0.04f);
            stroke.setStrokeWidth(lw);
            stroke.setColor(running ? Color.argb(230, 255, 180, 0) : Color.argb(220, 255, 255, 255));
            oval.set(cx - (R - lw), cy - (R - lw), cx + (R - lw), cy + (R - lw));
            c.drawArc(oval, ang - 28, 56, false, stroke);
        }
        if (animating || SHOW_CONTROLS_FOR_PRINT) postInvalidateOnAnimation();
    }

    private int flashAlpha(String label, long now, int base) {
        Long t = flashes.get(label);
        int a = base;
        if (t != null && now - t < FLASH_MS) a = Math.max(a, (int) (140 + (1f - (now - t) / (float) FLASH_MS) * 115));
        if (SHOW_CONTROLS_FOR_PRINT) a = Math.max(a, 235);
        return a;
    }

    private boolean drawRound(Canvas c, String label, float x, float y, float r, int color, long now) {
        boolean held = false;
        for (Touch t : touches.values()) if (t.kind == K_BTN && label.equals(t.label)) held = true;
        int a = held ? 235 : flashAlpha(label, now, 85);
        fill.setColor(Color.argb((int) (a * 0.55f), Color.red(color), Color.green(color), Color.blue(color)));
        c.drawCircle(x, y, r, fill);
        stroke.setStrokeWidth(Math.max(2f, r * 0.08f));
        stroke.setColor(Color.argb(a, Color.red(color), Color.green(color), Color.blue(color)));
        c.drawCircle(x, y, r, stroke);
        text.setTextSize(r * 0.85f);
        text.setColor(Color.argb(Math.min(255, a + 60), 255, 255, 255));
        c.drawText(label, x, y + r * 0.30f, text);
        Long t = flashes.get(label);
        return t != null && now - t < FLASH_MS;
    }

    private boolean drawArc(Canvas c, String label, float cx, float cy, float R, long now) {
        float angle; int color;
        switch (label) {
            case "L": angle = -135; color = Color.rgb(255, 217, 89); break;
            case "R": angle = -45; color = Color.rgb(255, 217, 89); break;
            case "SELECT": angle = mode == MODE_JOYSTICK ? 90 : -90; color = Color.rgb(217, 158, 255); break;
            case "START": angle = mode == MODE_JOYSTICK ? -90 : 90; color = Color.rgb(115, 184, 255); break;
            case "B": angle = 0; color = Color.rgb(255, 115, 102); break;
            case "A": angle = 180; color = Color.rgb(102, 242, 140); break;
            case "RUN": angle = 0; color = Color.rgb(255, 180, 0); break;
            default: return false;
        }
        int a = flashAlpha(label, now, 0);
        if (a <= 0) return false;
        float lw = Math.max(4f, R * 0.04f);
        oval.set(cx - (R - lw), cy - (R - lw), cx + (R - lw), cy + (R - lw));
        float span = label.length() > 1 ? 38 : 26;
        stroke.setStrokeWidth(lw);
        stroke.setColor(Color.argb(a, Color.red(color), Color.green(color), Color.blue(color)));
        c.drawArc(oval, angle - span / 2, span, false, stroke);
        if (!"RUN".equals(label)) {
            double rad = Math.toRadians(angle);
            float d = R - lw * 3.2f;
            text.setTextSize(R * 0.085f);
            text.setColor(Color.argb(Math.min(255, a + 35), 255, 255, 255));
            c.drawText(label, cx + (float) Math.cos(rad) * d, cy + (float) Math.sin(rad) * d + R * 0.03f, text);
        }
        return true;
    }

    private void drawMenu(Canvas c, float cx, float cy, float R) {
        c.drawColor(Color.argb(215, 0, 0, 0));
        String[] rows = menuRows();
        text.setTextSize(R * 0.085f);
        for (int i = 0; i < rows.length; i++) {
            float top = rowTop(i, cy, R);
            float half = (float) Math.sqrt(Math.max(0, R * R - Math.pow(Math.max(Math.abs(top - cy), Math.abs(top + 0.22f * R - cy)), 2))) * 0.86f;
            row.set(cx - half, top, cx + half, top + 0.22f * R);
            fill.setColor(i == rows.length - 1 ? Color.argb(255, 46, 125, 50) : Color.argb(255, 38, 40, 46));
            c.drawRoundRect(row, R * 0.11f, R * 0.11f, fill);
            text.setColor(Color.WHITE);
            c.drawText(rows[i], cx, top + 0.145f * R, text);
        }
    }
}
