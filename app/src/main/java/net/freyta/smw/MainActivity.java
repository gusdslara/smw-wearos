package net.freyta.smw;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import net.freyta.smw.rom.GameFiles;
import net.freyta.smw.rom.SmwAssets;

import org.libsdl.app.SDLActivity;

import java.io.File;

/**
 * The game (SDL). Opened by {@link StartActivity} once smw_assets.dat is in place. Adds the touch
 * controls and the pause menu; a connected gamepad hides the touch controls until the next touch.
 */
public class MainActivity extends SDLActivity implements PhoneControls.Host {
    private static final int KEY_PAUSE = KeyEvent.KEYCODE_P;
    private static final int KEY_TURBO = KeyEvent.KEYCODE_T;
    private static final int KEY_SAVE = KeyEvent.KEYCODE_Q;
    private static final int KEY_LOAD = KeyEvent.KEYCODE_O;

    private PhoneControls controls;
    private FrameLayout menu;
    private int controlsBeforeMenu;
    private boolean turbo;
    private boolean game;

    @Override
    protected void onCreate(Bundle state) {
        File dir = getExternalFilesDir(null);
        GameFiles.prepare(this, dir);
        super.onCreate(state);
        if (!SmwAssets.ready(dir)) {
            // Assets gone (cleared by hand). The native side would only show an error dialog: keep its
            // thread from starting and go back to the first screen.
            if (mSurface != null) mSurface.setVisibility(View.GONE);
            startActivity(new Intent(this, StartActivity.class));
            finish();
            return;
        }
        game = true;
        SharedPreferences prefs = getSharedPreferences("controls", MODE_PRIVATE);
        controls = new PhoneControls(this, prefs, this);
        addContentView(controls, new ViewGroup.LayoutParams(-1, -1));
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        hideBars();
        controls.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.post(this::arrange));
    }

    /** Follows the device (and its rotation lock) instead of SDL's sensor-only request. */
    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
    }

    /** Portrait: picture on top, controls below. Landscape: picture on the whole screen. */
    private void arrange() {
        if (controls == null || mSurface == null) return;
        int w = controls.getWidth(), h = controls.getHeight();
        if (w <= 0 || h <= 0) return;
        Rect safe = new Rect();
        if (Build.VERSION.SDK_INT >= 28 && controls.getRootWindowInsets() != null
                && controls.getRootWindowInsets().getDisplayCutout() != null) {
            android.view.DisplayCutout c = controls.getRootWindowInsets().getDisplayCutout();
            safe.set(c.getSafeInsetLeft(), c.getSafeInsetTop(), c.getSafeInsetRight(), c.getSafeInsetBottom());
        }
        boolean portrait = h > w;
        int gw = portrait ? w : ViewGroup.LayoutParams.MATCH_PARENT;
        int gh = portrait ? w * 224 / 256 : ViewGroup.LayoutParams.MATCH_PARENT;
        int top = portrait ? safe.top : 0;
        ViewGroup.LayoutParams now = mSurface.getLayoutParams();
        boolean same = now instanceof RelativeLayout.LayoutParams && now.width == gw && now.height == gh
                && ((RelativeLayout.LayoutParams) now).topMargin == top;
        if (!same) {
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(gw, gh);
            lp.topMargin = top;
            mSurface.setLayoutParams(lp);
        }
        controls.setArea(safe, portrait ? top + gh : 0);
    }

    private void hideBars() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onSystemUiVisibilityChange(int visibility) {
        // SDL asks for visible bars when it creates its (windowed) window.
        if (game && (visibility & View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) == 0) getWindow().getDecorView().post(this::hideBars);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (game && focus) hideBars();
    }

    // ------------------------------------------------------------------ input

    private static boolean fromPad(int source) {
        return (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (game && e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) onMenu();
            return true;
        }
        if (menu != null) return getWindow().superDispatchKeyEvent(e);
        if (game && fromPad(e.getSource())) controls.setVisibility(View.INVISIBLE);
        return super.dispatchKeyEvent(e);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (game && menu == null && fromPad(e.getSource())
                && (Math.abs(e.getX()) > .5f || Math.abs(e.getY()) > .5f)) controls.setVisibility(View.INVISIBLE);
        return super.dispatchGenericMotionEvent(e);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (game && controls.getVisibility() != View.VISIBLE) {
            controls.setVisibility(View.VISIBLE);
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private void tap(int key) {
        onNativeKeyDown(key);
        onNativeKeyUp(key);
    }

    // ------------------------------------------------------------------ menu

    @Override
    public void onMenu() {
        if (menu != null) closeMenu(); else openMenu();
    }

    private void openMenu() {
        controls.releaseAll();
        if (turbo) onNativeKeyUp(KEY_TURBO);
        tap(KEY_PAUSE);
        controlsBeforeMenu = controls.getVisibility();
        controls.setVisibility(View.INVISIBLE);
        menu = new FrameLayout(this);
        menu.setBackgroundColor(0xD9000000);
        menu.setOnClickListener(v -> closeMenu());
        buildMenu();
        addContentView(menu, new ViewGroup.LayoutParams(-1, -1));
    }

    private void closeMenu() {
        if (menu == null) return;
        ((ViewGroup) menu.getParent()).removeView(menu);
        controls.setVisibility(controlsBeforeMenu);
        menu = null;
        tap(KEY_PAUSE);
        if (turbo) onNativeKeyDown(KEY_TURBO);
        if (mSurface != null) mSurface.requestFocus();
        hideBars();
    }

    private void buildMenu() {
        menu.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(16), dp(16), dp(16));
        scroll.addView(col, new ViewGroup.LayoutParams(-1, -2));
        int width = Math.min(getResources().getDisplayMetrics().widthPixels, dp(460));
        menu.addView(scroll, new FrameLayout.LayoutParams(width, -2, Gravity.CENTER));

        TextView title = Ui.text(this, 18, 0xFFF2F2F3, true);
        title.setText(Ui.t("Jogo pausado", "Game paused"));
        title.setPadding(dp(6), 0, 0, dp(8));
        col.addView(title);

        Button resume = Ui.button(this, Ui.t("Voltar ao jogo", "Back to game"), Ui.ACCENT, 0xFF111111);
        resume.setOnClickListener(v -> closeMenu());
        row(col, resume);

        Button save = item(Ui.t("Salvar estado", "Save state"));
        save.setOnClickListener(v -> { tap(KEY_SAVE); closeMenu(); });
        Button load = item(Ui.t("Carregar estado", "Load state"));
        File slot = new File(getExternalFilesDir(null), "saves/save0.sav");
        boolean has = slot.isFile();
        load.setEnabled(has);
        load.setAlpha(has ? 1f : .45f);
        load.setOnClickListener(v -> {
            if (v.getTag() == null) {  // loading drops what was played since the save: ask once more
                v.setTag(true);
                ((Button) v).setText(Ui.t("Carregar mesmo?", "Load it?"));
                return;
            }
            tap(KEY_LOAD);
            closeMenu();
        });
        row(col, save, load);

        Button fast = item(Ui.t("Acelerar: ", "Fast forward: ") + onOff(turbo));
        fast.setOnClickListener(v -> { turbo = !turbo; buildMenu(); });
        Button buzz = item(Ui.t("Vibração: ", "Vibration: ") + onOff(controls.vibrates()));
        buzz.setOnClickListener(v -> { controls.toggleVibrate(); buildMenu(); });
        row(col, fast, buzz);

        Button alpha = item(Ui.t("Botões: ", "Buttons: ") + controls.opacity() + "%");
        alpha.setOnClickListener(v -> { controls.cycleOpacity(); buildMenu(); });
        Button quit = item(Ui.t("Sair", "Quit"));
        quit.setOnClickListener(v -> finish());
        row(col, alpha, quit);

        TextView about = Ui.text(this, 13, 0xFFA3A3AB, false);
        about.setText(Ui.t("O jogo guarda o progresso sozinho nos pontos em que o original oferece salvar. "
                        + "\"Salvar estado\" guarda o momento exato. Versão ",
                "The game keeps your progress where the original offers to save. "
                        + "\"Save state\" keeps the exact moment. Version ") + BuildConfig.VERSION_NAME);
        about.setPadding(dp(6), dp(10), dp(6), 0);
        col.addView(about);
        resume.requestFocus();
    }

    private static String onOff(boolean on) { return on ? Ui.t("ligado", "on") : Ui.t("desligado", "off"); }

    private Button item(String label) {
        Button b = Ui.button(this, label, 0xFF26282E, 0xFFF2F2F3);
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
        return b;
    }

    private void row(LinearLayout col, Button... buttons) {
        LinearLayout row = new LinearLayout(this);
        for (Button b : buttons) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(b, lp);
        }
        col.addView(row);
    }

    private int dp(float v) { return Ui.dp(this, v); }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onPause() {
        if (controls != null) controls.releaseAll();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // SDL cannot start twice in one process: the next launch needs a fresh one.
        if (game && isFinishing()) System.exit(0);
    }
}
