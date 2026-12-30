package net.freyta.smw.rom;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;

/**
 * Turns the player's own Super Mario World (USA) ROM into smw_assets.dat, the only file the game
 * reads. One implementation for every way in: the watch (RomInboxConfig), the phone app
 * (StartActivity) and the computer (build-with-rom.sh, tool/). Plain Java, no Android classes.
 *
 * <p>Accepted: a .sfc/.smc ROM (with or without a 512-byte copier header) or an smw_assets.dat
 * already built with the project's restool.py. The ROM itself is never kept by the apps.
 */
public final class SmwAssets {
    private SmwAssets() {}

    /** File the game reads, in the app's external files folder. */
    public static final String ASSETS_FILE = "smw_assets.dat";
    /** Patch shipped in the APK (no game data, see tools/check_bps.py). */
    public static final String PATCH_ASSET = "smw_assets.bps";
    /** Marker carried only by personal builds (build-with-rom.sh), next to smw_assets.dat. */
    public static final String PERSONAL_MARKER = "PERSONAL_BUILD_DO_NOT_SHARE.txt";
    public static final long MAX_FILE = 16L << 20;

    /** Unheadered Super Mario World (USA) ROM size (src/main.c LoadAssets). */
    static final int ROM_SIZE = 524288;
    /** Header of smw_assets.dat (src/main.c VerifyAssetsFile): kAssets_Sig and 178 assets at +80. */
    static final int ASSET_COUNT = 178;
    /** kAssets_Sig of src/assets/smw_assets.h. */
    static final int[] ASSETS_SIG = {
            83, 109, 119, 95, 118, 48, 32, 32, 32, 32, 32, 32, 32, 32, 10, 0,
            85, 177, 205, 26, 249, 0, 56, 113, 186, 11, 242, 196, 157, 30, 113, 190,
            86, 157, 53, 15, 96, 246, 11, 95, 59, 106, 128, 210, 127, 126, 117, 134};
    /** LoROM internal header title (offset 0x7FC0). */
    private static final String SNES_TITLE = "SUPER MARIOWORLD";

    /** Progress of {@link #build}, 0 to 100. */
    public interface Progress { void update(int percent); }

    /** Why a file was not accepted: notRom, wrongGame, headered (other version), cut, noSpace. */
    public static final class Refused extends Exception {
        public final String key;
        public Refused(String key) { super(key); this.key = key; }
    }

    /** True if the folder already has the assets the game needs. */
    public static boolean ready(File dir) {
        return dir != null && isAssetsFile(new File(dir, ASSETS_FILE));
    }

    /**
     * True if f is a complete assets file for this version of the game: the same checks LoadAssets
     * does in src/main.c, where a bad file only gives a native error dialog.
     */
    public static boolean isAssetsFile(File f) {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            byte[] head = new byte[88 + ASSET_COUNT * 4];
            if (raf.length() < head.length) return false;
            raf.readFully(head);
            for (int i = 0; i < ASSETS_SIG.length; i++) if ((head[i] & 0xFF) != ASSETS_SIG[i]) return false;
            if (le32(head, 80) != ASSET_COUNT) return false;
            long offset = head.length + le32(head, 84);
            for (int i = 0; i < ASSET_COUNT; i++) offset = ((offset + 3) & ~3L) + le32(head, 88 + i * 4);
            return offset <= raf.length();
        } catch (IOException e) {
            return false;
        }
    }

    private static long le32(byte[] b, int o) {
        return (b[o] & 0xFFL) | (b[o + 1] & 0xFFL) << 8 | (b[o + 2] & 0xFFL) << 16 | (b[o + 3] & 0xFFL) << 24;
    }

    /** Rebuilds smw_assets.dat from a ROM file. */
    public static byte[] build(File rom, byte[] patch, Progress p) throws Refused {
        return build(rom, patch, SmwRomExpander.ROM_CRC, p);
    }

    /** Same, for another expected ROM CRC32 (tests use a synthetic ROM and patch). */
    static byte[] build(File f, byte[] patch, long romCrc, Progress p) throws Refused {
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
            throw new Refused("cut");
        }
        boolean smwTitle = hasSmwTitle(rom);
        if (romSize != ROM_SIZE) {
            if (smwTitle) throw new Refused("headered");
            throw new Refused(plausibleSnesSize(romSize) ? "wrongGame" : "notRom");
        }
        p.update(20);
        // Super Mario World of another version/revision, or a modified ROM.
        String mismatch = smwTitle ? "headered" : "wrongGame";
        try {
            if (BpsPatch.crc32(rom, 0, rom.length) != romCrc) throw new Refused(mismatch);
            p.update(30);
            // Bring your own ROM: os gráficos saem da ROM do jogador (descomprimidos aqui), não do patch.
            byte[] source = SmwRomExpander.expand(rom);
            if (BpsPatch.crc32(source, 0, source.length) != BpsPatch.sourceCrc(patch)) throw new Refused(mismatch);
            p.update(40);
            byte[] dat = BpsPatch.apply(source, 0, source.length, patch);
            p.update(80);
            return dat;
        } catch (BpsPatch.SourceMismatch | RuntimeException e) {
            throw new Refused(mismatch);
        } catch (IOException e) {
            throw new Refused("cut");
        }
    }

    /**
     * Installs the picked file (ROM or smw_assets.dat) as dir/smw_assets.dat. The picked file is not
     * touched; callers delete their own copy.
     */
    public static File install(File picked, byte[] patch, File dir, Progress p) throws Refused {
        File dest = new File(dir, ASSETS_FILE);
        if (isAssetsFile(picked)) {
            try (InputStream in = new java.io.FileInputStream(picked)) {
                copyAtomically(in, dest);
            } catch (IOException e) {
                throw new Refused("cut");
            }
        } else {
            copyAtomically(new java.io.ByteArrayInputStream(build(picked, patch, p)), dest);
        }
        p.update(100);
        return dest;
    }

    /** Writes to a temp file next to dest, syncs and renames, so a crash never leaves half a file. */
    public static void copyAtomically(InputStream in, File dest) throws Refused {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.getFD().sync();
        } catch (IOException e) {
            tmp.delete();
            throw new Refused("noSpace");
        }
        if (!tmp.renameTo(dest)) {
            tmp.delete();
            throw new Refused("cut");
        }
    }

    public static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream(32 << 10);
        byte[] buf = new byte[16384];
        int r;
        while ((r = in.read(buf)) > 0) bos.write(buf, 0, r);
        return bos.toByteArray();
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
}
