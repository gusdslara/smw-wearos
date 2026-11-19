package net.freyta.smw.wear;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;

/**
 * Game specific rules for the Wi-Fi transfer. Only smw_assets.dat is accepted: the game can
 * rebuild it from the SNES ROM only with smw_assets.bps, which this app does not ship, so a
 * lone smw.sfc would never start.
 */
final class RomInboxConfig {
    private RomInboxConfig() {}

    static final String GAME = "Super Mario World";
    static final int ACCENT = 0xFFFF4D3D;
    static final String ACCEPT = ".dat,application/octet-stream";
    static final long MAX_UPLOAD = 16L << 20;
    /** Header of smw_assets.dat (src/main.c VerifyAssetsFile): "Smw_v0" and 178 assets at +80. */
    private static final int ASSET_COUNT = 178;

    static String hint(String lang) {
        return "pt".equals(lang)
                ? "Envie o arquivo smw_assets.dat, gerado a partir da sua ROM de Super Mario World (SNES, USA) com o restool.py do projeto. A ROM .sfc sozinha não funciona."
                : "Send smw_assets.dat, built from your Super Mario World (SNES, USA) ROM with the project's restool.py. The .sfc ROM alone does not work.";
    }

    static String destName(String uploadName, long size) {
        return size >= 96 && size <= MAX_UPLOAD ? "smw_assets.dat" : null;
    }

    /** null if the file is a Super Mario World assets file, otherwise a Page text key. */
    static String validate(File f, String uploadName) {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            byte[] sig = new byte[6];
            raf.readFully(sig);
            if (!new String(sig, "US-ASCII").equals("Smw_v0")) return "notRom";
            raf.seek(80);
            int n = raf.read() | raf.read() << 8 | raf.read() << 16 | raf.read() << 24;
            return n == ASSET_COUNT ? null : "notRom";
        } catch (IOException e) {
            return "notRom";
        }
    }
}
