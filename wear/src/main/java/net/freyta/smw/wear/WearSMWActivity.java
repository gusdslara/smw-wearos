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
public class WearSMWActivity extends SDLActivity implements SensorEventListener {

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
    private int currentZoomIndex = 2; // Inicia em 1.00x ("the way it is now")

    // Sensor de Acelerômetro para Pulo
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private long lastJumpGestureTime = 0;
    private float lastZ = 9.8f;
    private float lastY = 0f;

    // First run: ROM transfer (Wi-Fi + QR, watch network or companion phone app over Bluetooth)
    private RomInbox romInbox;
    private RomTransferView transferView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupWearFiles();
        inflateOverlay();
        checkAndShowRomTransferIfNeeded();

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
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

    public void inflateOverlay() {
        touchOverlay = new WearSmartTouchOverlay(this);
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

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (transferView != null) return;  // transfer screen: the game is not running
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            // NUNCA disparar pulo por acelerômetro enquanto o usuário estiver tocando na tela
            // ou acabou de tocar (protege contra pulos acidentais ao caminhar)
            if (touchOverlay != null && touchOverlay.isTouchGuarded(600)) {
                return;
            }

            float x = event.values[0];
            float y = event.values[1];
            float z = event.values[2];

            float deltaZ = Math.abs(z - lastZ);
            float deltaY = y - lastY;
            float absDeltaY = Math.abs(deltaY);
            lastZ = z;
            lastY = y;

            long now = System.currentTimeMillis();

            // Pulo por acelerômetro somente em movimento forte e deliberado de braço (sem dedo na tela)
            if (deltaZ > 12.0f || absDeltaY > 11.0f) {
                if (now - lastJumpGestureTime > 500) {
                    lastJumpGestureTime = now;
                    if (touchOverlay != null) {
                        touchOverlay.triggerArmHighJump();
                    }
                }
            }
        }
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
