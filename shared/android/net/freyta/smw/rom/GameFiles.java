package net.freyta.smw.rom;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Files the native game expects in the external files folder, on the phone and on the watch. */
public final class GameFiles {
    private GameFiles() {}

    private static final String INI = "smw.ini";
    private static final String INI_VERSION = "# smw-wearos ini v2";

    /**
     * Creates the folders and smw.ini. In a personal build (build-with-rom.sh) also puts the assets
     * that came inside the APK in place, so the game opens without importing anything.
     */
    public static void prepare(Context context, File dir) {
        if (dir == null) return;
        new File(dir, "saves/ref").mkdirs();
        new File(dir, "playthrough").mkdirs();
        // Leftover from older builds that asked for the file by hand.
        new File(dir, "PLACE smw_assets.dat HERE").delete();
        new File(dir, SmwAssets.ASSETS_FILE + ".tmp").delete();  // cut install
        AssetManager am = context.getAssets();
        // Rewrite configs from older builds (their R button was mapped to the SELECT key).
        File ini = new File(dir, INI);
        if (!head(ini).startsWith(INI_VERSION)) extract(am, INI, ini);
        if (!SmwAssets.ready(dir)) extract(am, SmwAssets.ASSETS_FILE, new File(dir, SmwAssets.ASSETS_FILE));
        // The game only reads smw_assets.dat; once it exists a ROM is never kept.
        if (SmwAssets.ready(dir)) new File(dir, "smw.sfc").delete();
    }

    /** Public builds have no smw_assets.dat inside: a missing asset is the normal case. */
    private static void extract(AssetManager am, String asset, File dest) {
        try (InputStream in = am.open(asset)) {
            SmwAssets.copyAtomically(in, dest);
        } catch (IOException | SmwAssets.Refused ignored) {
        }
    }

    private static String head(File f) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[32];
            int n = in.read(b);
            return n > 0 ? new String(b, 0, n, "UTF-8") : "";
        } catch (IOException e) {
            return "";
        }
    }
}
