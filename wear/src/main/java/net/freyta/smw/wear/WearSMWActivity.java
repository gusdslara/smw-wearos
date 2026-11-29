package net.freyta.smw.wear;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Environment;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import org.libsdl.app.SDLActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Atividade principal de Super Mario World para Wear OS:
 *
 * 1. 4 Níveis de Zoom via Bezel / Coroa:
 *    - Nível 0 (0.76x): "Totally visible" (tela do SNES inteira sem nenhum corte no círculo).
 *    - Nível 1 (0.88x): "A little bit less zoom" (intermediário confortável).
 *    - Nível 2 (1.00x): "The way it is now" (largura total da tela).
 *    - Nível 3 (1.15x): "No top border" (zoom que encosta e elimina bordas verticais).
 *
 * 2. Movimento de Braço para Pulo Máximo (Arm Jump):
 *    - Detecta sacudida rápida para cima/baixo com o acelerômetro e executa High Jump (B segurado 340ms).
 *
 * 3. Corrida com 2 Dedos (Two Finger Run):
 *    - Deslizar com 2 dedos ativa o Dash / Corrida do Mario e direciona ao mesmo tempo.
 *
 * 4. Botão físico Back -> START.
 */
public class WearSMWActivity extends SDLActivity implements SensorEventListener, WearSmartTouchOverlay.Host {

    // Watch: the screen never rotates. SDL asks for a sensor-driven orientation that follows
    // the game's window shape; ignore it and pin portrait (rotation 0 on a round/square watch;
    // "nosensor" would keep whatever rotation the lock screen left behind).
    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        if (!isWatchDevice()) super.setOrientationBis(w, h, resizable, hint);
    }

    @Override
    public void setRequestedOrientation(int requestedOrientation) {
        super.setRequestedOrientation(isWatchDevice()
                ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : requestedOrientation);
    }

    private boolean isWatchDevice() {
        return getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_WATCH);
    }

    private WearSmartTouchOverlay touchOverlay;
    private float rotaryAccum = 0f;
    private static final float ROTARY_STEP = 0.8f;
    private static final long WHEEL_TOUCH_GUARD_MS = 400; // Guarda de 400ms para evitar zoom acidental ao andar

    // 4 Níveis de Zoom
    private static final float[] ZOOM_LEVELS = new float[]{ 0.76f, 0.88f, 1.00f, 1.15f };
    private int currentZoomIndex = 2; // 1.00x by default; the last one used is restored

    // Wrist flick = high jump (accelerometer).
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private long lastJumpGestureTime = 0;
    private final float[] gravity = new float[3];
    private boolean gravityReady = false;
    private boolean wristJump = true;
    /** Linear acceleration (gravity removed, m/s²) that counts as a deliberate flick. */
    private static final float FLICK_ACCEL = 7.5f;
    private android.content.SharedPreferences controlPrefs;

    // First run: ROM transfer (Wi-Fi + QR, watch network or companion phone app over Bluetooth)
    private RomInbox romInbox;
    private RomTransferView transferView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupWearFiles();
        controlPrefs = getSharedPreferences("controls", MODE_PRIVATE);
        wristJump = controlPrefs.getBoolean("wristJump", true);
        inflateOverlay();
        int savedZoom = controlPrefs.getInt("zoom", 2);
        if (savedZoom != currentZoomIndex) {
            final int z = savedZoom;
            getWindow().getDecorView().post(() -> applyZoom(z));
        }
        checkAndShowRomTransferIfNeeded();

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            // Fused linear acceleration (gyro-assisted, gravity already removed) when the watch has it:
            // turning the wrist does not look like a flick. Plain accelerometer otherwise.
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
            if (accelerometer == null) accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (accelerometer != null) {
                sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME);
            }
        }
    }

    private void checkAndShowRomTransferIfNeeded() {
        File externalDir = getExternalFilesDir(null);
        if (externalDir == null) return;

        File dat = new File(externalDir, RomInboxConfig.ASSETS_FILE);
        new File(externalDir, RomInboxConfig.ASSETS_FILE + ".tmp").delete();  // cut install

        // The game only reads smw_assets.dat; once it exists a ROM is never kept.
        if (dat.isFile() && dat.length() > 0) {
            new File(externalDir, "smw.sfc").delete();
            return;
        }

        final ViewGroup rootView = getWindow().getDecorView().findViewById(android.R.id.content);
        if (rootView == null) return;

        // Without smw_assets.dat the native game would stop in Die() (a blocking dialog over this
        // screen). Keep the SDL surface hidden so its thread never starts until the restart.
        if (SDLActivity.mSurface != null) SDLActivity.mSurface.setVisibility(View.GONE);

        // First run: ROM transfer screen (Wi-Fi QR, watch network or the companion phone app).
        transferView = new RomTransferView(this);
        rootView.addView(transferView, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        transferView.bringToFront();

        RomInboxConfig.init(this);
        romInbox = new RomInbox(this, externalDir, transferView.listener(file -> {
            if (romInbox != null) romInbox.stop();
            // Restart in a fresh process so SDL starts with the new assets (SDL2 cannot be
            // started twice in one process). The delay lets the page/phone see "done" first.
            // With the screen off Android blocks starting an activity from the background:
            // wait for the screen to come back (onResume) and restart then.
            rootView.postDelayed(() -> {
                if (resumed) restartIntoGame(); else restartPending = true;
            }, 1200);
        }));
        transferView.bind(romInbox);
        romInbox.start();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (romInbox != null) romInbox.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    private void setupWearFiles() {
        if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
            return;
        }
        File externalDir = getExternalFilesDir(null);
        if (externalDir != null) {
            File configFile = new File(externalDir, "smw.ini");
            File savesFolder = new File(externalDir, "saves");
            File savesRef = new File(savesFolder, "ref");
            File playthrough = new File(externalDir, "playthrough");

            savesFolder.mkdirs();
            savesRef.mkdirs();
            playthrough.mkdirs();
            // Leftover from older builds that asked for the file by hand.
            new File(externalDir, "PLACE smw_assets.dat HERE").delete();

            // No build ever carries the ROM or smw_assets.dat: they only come from the player.
            try {
                AssetCopyUtil.copyAssetsToExternal(this, "saves/ref", savesRef.getAbsolutePath());

                // Rewrite configs from older builds (their R button was mapped to the SELECT key).
                if (configFile.exists() && !readHead(configFile).startsWith("# smw-wearos ini v2")) configFile.delete();
                if (!configFile.exists()) {
                    try (InputStream in = getAssets().open("smw.ini");
                         FileOutputStream out = new FileOutputStream(configFile)) {
                        byte[] buf = new byte[1024];
                        int len;
                        while ((len = in.read(buf)) > 0) {
                            out.write(buf, 0, len);
                        }
                    }
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    private static String readHead(File f) {
        try (InputStream in = new java.io.FileInputStream(f)) {
            byte[] b = new byte[32];
            int n = in.read(b);
            return n > 0 ? new String(b, 0, n, "UTF-8") : "";
        } catch (IOException e) {
            return "";
        }
    }

    public void inflateOverlay() {
        touchOverlay = new WearSmartTouchOverlay(this);
        touchOverlay.setHost(this);
        ViewGroup rootView = getWindow().getDecorView().findViewById(android.R.id.content);
        if (rootView != null) {
            rootView.addView(touchOverlay, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));
            touchOverlay.bringToFront();
        }
    }

    private void applyZoom(int newIndex) {
        if (newIndex < 0) newIndex = 0;
        if (newIndex >= ZOOM_LEVELS.length) newIndex = ZOOM_LEVELS.length - 1;

        if (newIndex != currentZoomIndex) {
            currentZoomIndex = newIndex;
            if (controlPrefs != null) controlPrefs.edit().putInt("zoom", newIndex).apply();
            float scale = ZOOM_LEVELS[currentZoomIndex];

            View surface = SDLActivity.mSurface;
            if (surface != null) {
                surface.setPivotX(surface.getWidth() / 2f);
                surface.setPivotY(surface.getHeight() / 2f);
                surface.setScaleX(scale);
                surface.setScaleY(scale);
            }

            if (touchOverlay != null) {
                touchOverlay.buzz(25);
            }
        }
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        // Coroa / Bezel rotatório gerencia os 4 níveis de zoom
        if (event.getAction() == MotionEvent.ACTION_SCROLL) {
            // Touch Guard idêntico ao gen1recomp (WatchGestures.lua):
            // Se o usuário está com o dedo na tela andando ou acabou de soltar nos últimos 400ms,
            // o touch-bezel (ex: Galaxy Watch) ou a curvatura do arrasto dispara falsos eventos de coroa.
            // Ignoramos e resetamos o acumulador para evitar zoom acidental.
            if (touchOverlay != null && touchOverlay.isTouchGuarded(WHEEL_TOUCH_GUARD_MS)) {
                rotaryAccum = 0f;
                return true;
            }

            float vScroll = event.getAxisValue(MotionEvent.AXIS_SCROLL);
            if (vScroll != 0) {
                rotaryAccum += vScroll;
                if (Math.abs(rotaryAccum) >= ROTARY_STEP) {
                    if (rotaryAccum > 0) {
                        applyZoom(currentZoomIndex + 1); // Zoom in
                    } else {
                        applyZoom(currentZoomIndex - 1); // Zoom out
                    }
                    rotaryAccum = 0f;
                    return true;
                }
            }
        }
        return super.onGenericMotionEvent(event);
    }

    // ---- WearSmartTouchOverlay.Host (swipe-down menu)
    @Override public int zoomPercent() { return Math.round(ZOOM_LEVELS[currentZoomIndex] * 100); }
    @Override public void cycleZoom() { applyZoom((currentZoomIndex + 1) % ZOOM_LEVELS.length); }
    @Override public boolean wristJump() { return wristJump; }
    @Override public void setWristJump(boolean on) {
        wristJump = on;
        controlPrefs.edit().putBoolean("wristJump", on).apply();
    }

    /**
     * Wrist flick = full jump. Gravity is tracked with a low-pass filter and removed, so the
     * detector reacts to how hard the wrist moves, not to how the watch is tilted. It works while
     * a finger walks or runs (that is the point), but not right after an on-screen button press,
     * whose tap can jolt the watch.
     */
    @Override
    public void onSensorChanged(SensorEvent event) {
        if (transferView != null || !wristJump) return;
        float[] v = event.values;
        float lin;
        if (event.sensor.getType() == Sensor.TYPE_LINEAR_ACCELERATION) {
            lin = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        } else if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            lin = gravityFiltered(v);
            if (lin < 0) return;
        } else {
            return;
        }
        long now = System.currentTimeMillis();
        if (lin > FLICK_ACCEL && now - lastJumpGestureTime > 450
                && (touchOverlay == null || !touchOverlay.buttonPressedWithin(250))) {
            lastJumpGestureTime = now;
            if (touchOverlay != null) touchOverlay.triggerArmHighJump();
        }
    }

    /** Accelerometer fallback: low-pass gravity and remove it. -1 while warming up. */
    private float gravityFiltered(float[] v) {
        if (!gravityReady) {
            System.arraycopy(v, 0, gravity, 0, 3);
            gravityReady = true;
            return -1;
        }
        final float k = 0.9f;
        for (int i = 0; i < 3; i++) gravity[i] = k * gravity[i] + (1 - k) * v[i];
        float lx = v[0] - gravity[0], ly = v[1] - gravity[1], lz = v[2] - gravity[2];
        return (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && transferView == null) {
            SDLActivity.onNativeKeyDown(WearSmartTouchOverlay.KEY_START);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && transferView == null) {
            SDLActivity.onNativeKeyUp(WearSmartTouchOverlay.KEY_START);
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private boolean resumed;
    private boolean restartPending;

    private void restartIntoGame() {
        android.content.Intent restart = android.content.Intent.makeRestartActivityTask(
                new android.content.ComponentName(this, WearSMWActivity.class));
        startActivity(restart);
        finishAffinity();
        Runtime.getRuntime().exit(0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (restartPending) { restartPending = false; restartIntoGame(); return; }
        if (sensorManager != null && accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        if (touchOverlay != null) {
            touchOverlay.reset();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (romInbox != null) {
            romInbox.stop();
            romInbox = null;
        }
    }
}
