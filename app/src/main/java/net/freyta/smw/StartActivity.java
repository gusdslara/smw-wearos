package net.freyta.smw;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import net.freyta.smw.rom.GameFiles;
import net.freyta.smw.rom.SmwAssets;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * First screen: asks for the player's own ROM once (system file picker, no storage permission),
 * rebuilds smw_assets.dat from it and opens the game. When the assets are already there it goes
 * straight to the game.
 */
public class StartActivity extends Activity {
    private static final int PICK = 1;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Button pick;
    private ProgressBar bar;
    private TextView status, fileLine;
    private static volatile boolean importing;  // survives a rotation in the middle of an import
    private static StartActivity shown;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        shown = this;
        File dir = getExternalFilesDir(null);
        if (!importing) GameFiles.prepare(this, dir);
        if (!importing && SmwAssets.ready(dir)) { play(); return; }
        buildUi();
        if (dir == null) say(t("O armazenamento do aparelho não está disponível.", "The device storage is not available."), "err");
        if (importing) busy(true);
    }

    @Override
    protected void onDestroy() {
        if (shown == this) shown = null;
        super.onDestroy();
    }

    private static String t(String pt, String en) { return Ui.t(pt, en); }

    private int dp(float v) { return Ui.dp(this, v); }

    private void play() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
        overridePendingTransition(0, 0);
    }

    // ------------------------------------------------------------------ UI

    private void buildUi() {
        final int bg = Ui.color(this, "bg"), fg = Ui.color(this, "fg"), muted = Ui.color(this, "muted");
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        scroll.setFillViewport(true);
        FrameLayout frame = new FrameLayout(this);
        scroll.addView(frame, new ViewGroup.LayoutParams(-1, -2));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        // Centered column on tablets and in landscape.
        int width = Math.min(getResources().getDisplayMetrics().widthPixels, dp(560));
        FrameLayout.LayoutParams colLp = new FrameLayout.LayoutParams(width, -1, android.view.Gravity.CENTER_HORIZONTAL);
        frame.addView(col, colLp);
        col.setPadding(dp(20), dp(40), dp(20), dp(24));
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        });
        scroll.setClipToPadding(false);

        TextView eyebrow = Ui.text(this, 13, Ui.night(this) ? Ui.ACCENT : muted, true);
        eyebrow.setText(getString(R.string.app_name).toUpperCase(Locale.ROOT));
        eyebrow.setLetterSpacing(0.08f);
        col.addView(eyebrow);
        TextView h1 = Ui.text(this, 26, fg, true);
        h1.setText(t("Escolha a sua ROM", "Choose your ROM"));
        h1.setPadding(0, dp(4), 0, dp(8));
        col.addView(h1);
        TextView hint = Ui.text(this, 15, muted, false);
        hint.setText(t("O jogo não vem no app. Escolha a ROM .sfc ou .smc do seu cartucho de Super Mario World (SNES, USA). "
                        + "O smw_assets.dat também é aceito. Arquivos .zip não funcionam: descompacte antes.",
                "The game is not included. Choose the .sfc or .smc ROM dumped from your Super Mario World (SNES, USA) "
                        + "cartridge. smw_assets.dat is also accepted. .zip files do not work: extract it first."));
        col.addView(hint);

        pick = Ui.button(this, t("Escolher arquivo", "Choose file"), Ui.ACCENT, 0xFF111111);
        pick.setOnClickListener(v -> openPicker());
        LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(-1, dp(52));
        pickLp.topMargin = dp(24);
        col.addView(pick, pickLp);

        fileLine = Ui.text(this, 14, fg, false);
        fileLine.setPadding(0, dp(14), 0, 0);
        fileLine.setVisibility(View.GONE);
        col.addView(fileLine);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, "line")));
        bar.setVisibility(View.GONE);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(-1, dp(8));
        barLp.topMargin = dp(12);
        col.addView(bar, barLp);

        status = Ui.text(this, 15, fg, true);
        status.setPadding(0, dp(12), 0, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(status);

        col.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        TextView note = Ui.text(this, 13, muted, false);
        note.setText(t("Tudo acontece neste aparelho: a ROM não é enviada para lugar nenhum e o app não guarda cópia dela. "
                        + "O app não baixa nem fornece jogos e não tem ligação com a Nintendo.",
                "Everything happens on this device: the ROM is not sent anywhere and the app keeps no copy of it. "
                        + "This app does not download or provide games and is not affiliated with Nintendo."));
        note.setPadding(0, dp(28), 0, 0);
        col.addView(note);
        setContentView(scroll);
        int light = Ui.night(this) ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (android.os.Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            getWindow().setStatusBarColor(bg);
            scroll.setSystemUiVisibility(light);
        }
        if (android.os.Build.VERSION.SDK_INT >= 26) getWindow().setNavigationBarColor(bg);
    }

    private void say(String text, String token) {
        status.setText(text);
        status.setTextColor(Ui.color(this, token));
    }

    private void busy(boolean on) {
        pick.setEnabled(!on);
        pick.setAlpha(on ? .45f : 1f);
        bar.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) say(t("Preparando o jogo...", "Preparing the game..."), "fg");
    }

    // ------------------------------------------------------------------ picking

    private void openPicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");  // SNES ROMs have no MIME type
        try {
            startActivityForResult(i, PICK);
        } catch (ActivityNotFoundException e) {
            say(t("Este aparelho não tem um seletor de arquivos.", "This device has no file picker."), "err");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK || res != RESULT_OK || data == null || data.getData() == null || importing) return;
        importFrom(data.getData());
    }

    private void importFrom(final Uri uri) {
        importing = true;
        busy(true);
        bar.setProgress(0);
        final android.content.Context app = getApplicationContext();
        final File dir = getExternalFilesDir(null);
        new Thread(() -> {
            String name = "";
            String error = null;
            File copy = new File(app.getCacheDir(), "import.tmp");
            try {
                long size = -1;
                try (Cursor c = app.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
                    if (c != null && c.moveToFirst()) {
                        if (!c.isNull(0)) name = c.getString(0);
                        if (!c.isNull(1)) size = c.getLong(1);
                    }
                } catch (RuntimeException ignored) {}
                String low = name.toLowerCase(Locale.ROOT);
                if (low.endsWith(".zip") || low.endsWith(".7z") || low.endsWith(".rar")) throw new SmwAssets.Refused("archive");
                if (size > SmwAssets.MAX_FILE) throw new SmwAssets.Refused("notRom");
                if (dir == null) throw new SmwAssets.Refused("noSpace");
                copy(app, uri, copy);
                byte[] patch;
                try (InputStream in = app.getAssets().open(SmwAssets.PATCH_ASSET)) { patch = SmwAssets.readAll(in); }
                SmwAssets.install(copy, patch, dir, p -> ui.post(() -> { if (shown != null && shown.bar != null) shown.bar.setProgress(p); }));
            } catch (SmwAssets.Refused e) {
                error = reason(e.key);
            } catch (IOException | RuntimeException e) {
                error = reason("cut");
            } finally {
                copy.delete();  // never keep the ROM
            }
            final String err = error, file = name;
            ui.post(() -> {
                importing = false;
                StartActivity a = shown;
                if (a == null || a.pick == null) return;  // closed meanwhile: the next launch opens the game
                if (err == null) { a.play(); return; }
                a.busy(false);
                a.fileLine.setText(file);
                a.fileLine.setVisibility(file.isEmpty() ? View.GONE : View.VISIBLE);
                a.say(err, "err");
            });
        }, "import").start();
    }

    private static void copy(android.content.Context c, Uri uri, File dest) throws IOException, SmwAssets.Refused {
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("no stream");
        try (InputStream src = in; OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[65536];
            long total = 0;
            int n;
            while ((n = src.read(buf)) > 0) {
                total += n;
                if (total > SmwAssets.MAX_FILE) throw new SmwAssets.Refused("notRom");
                out.write(buf, 0, n);
            }
        }
    }

    private static String reason(String key) {
        switch (key) {
            case "archive": return t("Arquivos compactados não funcionam. Descompacte e escolha o .sfc ou .smc.",
                    "Archives do not work. Extract it and choose the .sfc or .smc file.");
            case "notRom": return t("Esse arquivo não é uma ROM de SNES.", "That file is not a SNES ROM.");
            case "wrongGame": return t("Essa ROM é de outro jogo. É preciso a de Super Mario World (USA).",
                    "That ROM is from another game. Super Mario World (USA) is needed.");
            case "headered": return t("Essa ROM é de outra versão ou foi modificada. Use a original (USA).",
                    "That ROM is another version or was modified. Use the original (USA) one.");
            case "noSpace": return t("Não há espaço livre suficiente no aparelho.", "Not enough free space on the device.");
            default: return t("Não deu para ler o arquivo. Tente de novo.", "Could not read the file. Try again.");
        }
    }
}
