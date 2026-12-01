package net.freyta.smw.wear;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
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
    static final long MAX_UPLOAD = 16L << 20;
    static final boolean MULTI = false;

    static final String ASSETS_FILE = "smw_assets.dat";
    private static final String PATCH_ASSET = "smw_assets.bps";
    /** Unheadered Super Mario World (USA) ROM size (src/main.c LoadAssets). */
    private static final int ROM_SIZE = 524288;
    /** Header of smw_assets.dat (src/main.c VerifyAssetsFile): "Smw_v0" and 178 assets at +80. */
    private static final int ASSET_COUNT = 178;
    /** LoROM internal header title (offset 0x7FC0). */
    private static final String SNES_TITLE = "SUPER MARIOWORLD";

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
        File dest = new File(targetDir, ASSETS_FILE);
        try {
            if (isAssetsFile(f)) {
                if (!f.renameTo(dest)) throw new RomInbox.Refused("cut");
            } else {
                byte[] dat = rebuildFromRom(f, p);
                writeAtomically(dat, dest);
            }
        } finally {
            // The game only needs the .dat: never keep the ROM (staged copy or one left by older builds).
            f.delete();
            new File(targetDir, "smw.sfc").delete();
        }
        p.update(100);
        return dest;
    }

    /** True if f is a Super Mario World assets file (src/main.c VerifyAssetsFile). */
    private static boolean isAssetsFile(File f) {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            if (raf.length() < 96) return false;
            byte[] sig = new byte[6];
            raf.readFully(sig);
            if (!new String(sig, "US-ASCII").equals("Smw_v0")) return false;
            raf.seek(80);
            int n = raf.read() | raf.read() << 8 | raf.read() << 16 | raf.read() << 24;
            return n == ASSET_COUNT;
        } catch (IOException e) {
            return false;
        }
    }

    private static byte[] rebuildFromRom(File f, RomInbox.Progress p) throws RomInbox.Refused {
        long size = f.length();
        // Copier (SMC/SWC) header: 512 extra bytes in front of a ROM made of 1 KB blocks.
        int header = size % 1024 == 512 ? 512 : 0;
        long romSize = size - header;
        byte[] rom;
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            rom = new byte[(int) Math.min(romSize, ROM_SIZE)];
            raf.seek(header);
            raf.readFully(rom);
        } catch (IOException e) {
            throw new RomInbox.Refused("cut");
        }
        boolean smwTitle = hasSmwTitle(rom);
        if (romSize != ROM_SIZE) {
            if (smwTitle) throw new RomInbox.Refused("headered");
            throw new RomInbox.Refused(plausibleSnesSize(romSize) ? "wrongGame" : "notRom");
        }
        p.update(20);
        byte[] patch;
        try {
            patch = readPatch();
        } catch (IOException e) {
            throw new RomInbox.Refused("cut");
        }
        try {
            if (BpsPatch.crc32(rom, 0, rom.length) != SmwRomExpander.ROM_CRC) {
                // Super Mario World of another version/revision, or a modified ROM.
                throw new RomInbox.Refused(smwTitle ? "headered" : "wrongGame");
            }
            p.update(30);
            // Bring your own ROM: os gráficos saem da ROM do jogador (descomprimidos aqui), não do patch.
            byte[] source = SmwRomExpander.expand(rom);
            if (BpsPatch.crc32(source, 0, source.length) != BpsPatch.sourceCrc(patch)) {
                throw new RomInbox.Refused(smwTitle ? "headered" : "wrongGame");
            }
            p.update(40);
            byte[] dat = BpsPatch.apply(source, 0, source.length, patch);
            p.update(80);
            return dat;
        } catch (BpsPatch.SourceMismatch e) {
            throw new RomInbox.Refused(smwTitle ? "headered" : "wrongGame");
        } catch (IOException e) {
            throw new RomInbox.Refused("cut");
        }
    }

    private static boolean hasSmwTitle(byte[] rom) {
        int at = 0x7FC0;
        if (rom.length < at + SNES_TITLE.length()) return false;
        for (int i = 0; i < SNES_TITLE.length(); i++) {
            if (rom[at + i] != SNES_TITLE.charAt(i)) return false;
        }
        return true;
    }

    /** SNES ROMs are multiples of 32 KB between 256 KB and 8 MB. */
    private static boolean plausibleSnesSize(long n) {
        return n >= (256L << 10) && n <= (8L << 20) && n % (32L << 10) == 0;
    }

    private static byte[] readPatch() throws IOException {
        AssetManager am = assets;
        if (am == null) throw new IOException("RomInboxConfig.init() not called");
        try (InputStream in = am.open(PATCH_ASSET)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(32 << 10);
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) bos.write(buf, 0, r);
            return bos.toByteArray();
        }
    }

    /** Writes to a temp file next to dest, syncs and renames, so a crash never leaves half a file. */
    private static void writeAtomically(byte[] data, File dest) throws RomInbox.Refused {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
            out.getFD().sync();
        } catch (IOException e) {
            tmp.delete();
            throw new RomInbox.Refused("noSpace");
        }
        if (!tmp.renameTo(dest)) {
            tmp.delete();
            throw new RomInbox.Refused("cut");
        }
    }
}
