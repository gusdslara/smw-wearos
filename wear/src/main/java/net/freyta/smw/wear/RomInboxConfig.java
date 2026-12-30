package net.freyta.smw.wear;

import android.content.Context;
import android.content.res.AssetManager;

import net.freyta.smw.rom.SmwAssets;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

/**
 * Game specific rules for the ROM transfer (Wi-Fi, watch network or Bluetooth).
 *
 * The game only reads smw_assets.dat. The player sends either:
 *  - their own Super Mario World (USA) ROM (.sfc/.smc, with or without a 512-byte copier header):
 *    smw_assets.dat is rebuilt on the watch with smw_assets.bps (shipped in the APK, carries no ROM
 *    data; ~97% of its output is copied from the player's ROM). The ROM itself is not kept.
 *  - an smw_assets.dat already built with the project's restool.py.
 */
final class RomInboxConfig {
    private RomInboxConfig() {}

    static final String GAME = "Super Mario World";
    static final int ACCENT = 0xFFFF4D3D;
    static final String ACCEPT = ".sfc,.smc,.dat,application/octet-stream";
    static final long MAX_UPLOAD = SmwAssets.MAX_FILE;
    static final boolean MULTI = false;

    static final String ASSETS_FILE = SmwAssets.ASSETS_FILE;

    private static volatile AssetManager assets;

    /** Call before starting the inbox: install() runs off the UI thread and needs the APK assets. */
    static void init(Context context) {
        assets = context.getApplicationContext().getAssets();
    }

    static String hint(String lang) {
        return "pt".equals(lang)
                ? "Envie a ROM .sfc ou .smc do seu cartucho de Super Mario World (SNES, USA). O smw_assets.dat também é aceito. Arquivos .zip não funcionam: descompacte antes."
                : "Send the .sfc or .smc ROM dumped from your Super Mario World (SNES, USA) cartridge. smw_assets.dat is also accepted. .zip files do not work: extract it first.";
    }

    private static boolean archive(String n) {
        return n.endsWith(".zip") || n.endsWith(".7z") || n.endsWith(".rar");
    }

    static boolean wants(String name, long size) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return size >= 96 && size <= MAX_UPLOAD && !archive(n);
    }

    static String refuseKey(String name, long size) { return "notRom"; }

    /** Room for the rebuilt smw_assets.dat (~860 KB) plus its temp file. */
    static long extraSpace(String name, long size) { return 2L << 20; }

    static File install(List<File> staged, File targetDir, RomInbox.Progress p) throws RomInbox.Refused {
        if (staged.isEmpty()) throw new RomInbox.Refused("notRom");
        File f = staged.get(0);
        try {
            return SmwAssets.install(f, readPatch(), targetDir, p::update);
        } catch (SmwAssets.Refused e) {
            throw new RomInbox.Refused(e.key);
        } catch (IOException e) {
            throw new RomInbox.Refused("cut");
        } finally {
            // The game only needs the .dat: never keep the ROM (staged copy or one left by older builds).
            f.delete();
            new File(targetDir, "smw.sfc").delete();
        }
    }

    private static byte[] readPatch() throws IOException {
        AssetManager am = assets;
        if (am == null) throw new IOException("RomInboxConfig.init() not called");
        try (InputStream in = am.open(SmwAssets.PATCH_ASSET)) {
            return SmwAssets.readAll(in);
        }
    }
}
