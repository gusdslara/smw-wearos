package net.freyta.smw.rom;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

/**
 * A made-up 512 KB "ROM" and a made-up patch, with nothing from the game: only the title, the two
 * graphics pointers and LZ2 streams the importer follows. Also a command line for the script test
 * (scripts/test-personal-build.sh): writes rom.sfc and patch.bps and prints the ROM's CRC32.
 */
public final class SyntheticRom {
    final byte[] rom = new byte[SmwAssets.ROM_SIZE];
    final byte[] gfx32;
    final byte[] gfx33;
    final byte[] dat;
    final byte[] patch;

    SyntheticRom() {
        for (int i = 0; i < rom.length; i++) rom[i] = (byte) (i * 31 >> 3);
        byte[] title = "SUPER MARIOWORLD     ".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(title, 0, rom, 0x7FC0, title.length);
        // 00:B8D8 and 00:B88B hold the low 16 bits of the streams, both in bank 08.
        word(0x38D8, 0x9000);
        word(0x388B, 0x9100);
        // literal "ABCD", memset 5x7, memset16 (1,2) x5, increment from 9 x3, copy 4 bytes from 0
        int bank = 8 * 0x8000;
        put(bank + 0x1000, 0x03, 'A', 'B', 'C', 'D', 0x24, 7, 0x44, 1, 2, 0x62, 9, 0x83, 0, 0, 0xFF);
        gfx32 = new byte[] {'A', 'B', 'C', 'D', 7, 7, 7, 7, 7, 1, 2, 1, 2, 1, 9, 10, 11, 'A', 'B', 'C', 'D'};
        // long form: memset of 0x101 bytes
        put(bank + 0x1100, 0xE5, 0x00, 0x55, 0xFF);
        gfx33 = new byte[0x101];
        Arrays.fill(gfx33, (byte) 0x55);
        dat = assets();
        patch = patch();
    }

    private void word(int at, int v) { rom[at] = (byte) v; rom[at + 1] = (byte) (v >> 8); }
    private void put(int at, int... v) { for (int i = 0; i < v.length; i++) rom[at + i] = (byte) v[i]; }

    byte[] source() {
        byte[] s = Arrays.copyOf(rom, rom.length + gfx32.length + gfx33.length);
        System.arraycopy(gfx32, 0, s, rom.length, gfx32.length);
        System.arraycopy(gfx33, 0, s, rom.length + gfx32.length, gfx33.length);
        return s;
    }

    /** Valid header, 178 assets: the two graphics blocks, then empty ones. */
    private byte[] assets() {
        int head = 88 + SmwAssets.ASSET_COUNT * 4;
        int second = head + ((gfx32.length + 3) & ~3);
        byte[] d = new byte[second + gfx33.length + 3 & ~3];
        for (int i = 0; i < SmwAssets.ASSETS_SIG.length; i++) d[i] = (byte) SmwAssets.ASSETS_SIG[i];
        d[80] = (byte) SmwAssets.ASSET_COUNT;
        le(d, 88, gfx32.length);
        le(d, 92, gfx33.length);
        System.arraycopy(gfx32, 0, d, head, gfx32.length);
        System.arraycopy(gfx33, 0, d, second, gfx33.length);
        return d;
    }

    /** BPS: header as literals, the two graphics as copies from the expanded source. */
    private byte[] patch() {
        byte[] src = source();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (char c : "BPS1".toCharArray()) o.write(c);
        num(o, src.length);
        num(o, dat.length);
        num(o, 0);
        int head = 88 + SmwAssets.ASSET_COUNT * 4;
        int second = head + ((gfx32.length + 3) & ~3);
        read(o, 0, head);
        num(o, (gfx32.length - 1L) << 2 | 2);
        num(o, (long) rom.length << 1);
        read(o, head + gfx32.length, second);
        num(o, (gfx33.length - 1L) << 2 | 2);
        num(o, 0);
        if (dat.length > second + gfx33.length) read(o, second + gfx33.length, dat.length);
        crc(o, src);
        crc(o, dat);
        crc(o, o.toByteArray());
        return o.toByteArray();
    }

    private void read(ByteArrayOutputStream o, int from, int to) {
        if (to == from) return;
        num(o, (to - from - 1L) << 2 | 1);
        o.write(dat, from, to - from);
    }

    private static void crc(ByteArrayOutputStream o, byte[] of) {
        byte[] b = new byte[4];
        le(b, 0, (int) BpsPatch.crc32(of, 0, of.length));
        o.write(b, 0, 4);
    }

    private static void le(byte[] b, int at, int v) {
        for (int i = 0; i < 4; i++) b[at + i] = (byte) (v >>> (8 * i));
    }

    private static void num(ByteArrayOutputStream o, long v) {
        while (true) {
            int x = (int) (v & 0x7f);
            v >>>= 7;
            if (v == 0) { o.write(0x80 | x); return; }
            o.write(x);
            v--;
        }
    }

    long crc() { return BpsPatch.crc32(rom, 0, rom.length); }

    static File write(File f, byte[]... parts) throws java.io.IOException {
        try (FileOutputStream out = new FileOutputStream(f)) {
            for (byte[] p : parts) out.write(p);
        }
        return f;
    }

    public static void main(String[] a) throws Exception {
        SyntheticRom s = new SyntheticRom();
        write(new File(a[0], "rom.sfc"), s.rom);
        write(new File(a[0], "patch.bps"), s.patch);
        System.out.println(Long.toHexString(s.crc()));
    }
}
