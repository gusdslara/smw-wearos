package net.freyta.smw.wear;

import java.io.IOException;
import java.util.zip.CRC32;

/**
 * Minimal BPS patch applier (beat format by byuu/Near): SourceRead, TargetRead, SourceCopy and
 * TargetCopy. Verifies the patch, source and target CRC32s stored in the 12-byte footer.
 * Used to rebuild smw_assets.dat from the player's own ROM; the patch carries no ROM data.
 */
final class BpsPatch {
    private BpsPatch() {}

    /** Thrown when the source is not the one the patch was made for. */
    static final class SourceMismatch extends IOException {
        SourceMismatch(String msg) { super(msg); }
    }

    /** Source CRC32 stored in the patch footer (bytes -12..-9, little endian). */
    static long sourceCrc(byte[] patch) throws IOException {
        checkHeader(patch);
        return u32(patch, patch.length - 12);
    }

    /** Target CRC32 stored in the patch footer (bytes -8..-5, little endian). */
    static long targetCrc(byte[] patch) throws IOException {
        checkHeader(patch);
        return u32(patch, patch.length - 8);
    }

    static long crc32(byte[] data, int off, int len) {
        CRC32 c = new CRC32();
        c.update(data, off, len);
        return c.getValue();
    }

    /**
     * Applies patch to source[srcOff, srcOff + srcLen). Throws {@link SourceMismatch} when the
     * source size or CRC32 does not match the patch, IOException for a broken patch or output.
     */
    static byte[] apply(byte[] source, int srcOff, int srcLen, byte[] patch) throws IOException {
        checkHeader(patch);
        int end = patch.length - 12;
        if (crc32(patch, 0, patch.length - 4) != u32(patch, patch.length - 4)) {
            throw new IOException("bps: patch checksum mismatch");
        }
        int[] pos = {4};
        long sourceSize = num(patch, pos, end);
        long targetSize = num(patch, pos, end);
        long metaSize = num(patch, pos, end);
        if (sourceSize != srcLen) throw new SourceMismatch("bps: source size " + srcLen + " != " + sourceSize);
        if (crc32(source, srcOff, srcLen) != u32(patch, patch.length - 12)) {
            throw new SourceMismatch("bps: source checksum mismatch");
        }
        if (targetSize > Integer.MAX_VALUE - 8 || metaSize > end - pos[0]) throw new IOException("bps: bad sizes");
        pos[0] += (int) metaSize;

        byte[] out = new byte[(int) targetSize];
        int outPos = 0;
        long sourceRel = 0, targetRel = 0;
        while (pos[0] < end) {
            long data = num(patch, pos, end);
            int cmd = (int) (data & 3);
            long len = (data >>> 2) + 1;
            if (len > out.length - outPos) throw new IOException("bps: target overflow");
            int n = (int) len;
            switch (cmd) {
                case 0: // SourceRead: same offset in the source
                    if (outPos + (long) n > srcLen) throw new IOException("bps: source overflow");
                    System.arraycopy(source, srcOff + outPos, out, outPos, n);
                    break;
                case 1: // TargetRead: literal bytes from the patch
                    if (n > end - pos[0]) throw new IOException("bps: patch overflow");
                    System.arraycopy(patch, pos[0], out, outPos, n);
                    pos[0] += n;
                    break;
                case 2: { // SourceCopy: relative seek in the source
                    long d = num(patch, pos, end);
                    sourceRel += (d & 1) != 0 ? -(d >>> 1) : (d >>> 1);
                    if (sourceRel < 0 || sourceRel + n > srcLen) throw new IOException("bps: source overflow");
                    System.arraycopy(source, srcOff + (int) sourceRel, out, outPos, n);
                    sourceRel += n;
                    break;
                }
                default: { // TargetCopy: relative seek in the output, may overlap (byte by byte)
                    long d = num(patch, pos, end);
                    targetRel += (d & 1) != 0 ? -(d >>> 1) : (d >>> 1);
                    if (targetRel < 0 || targetRel >= outPos) throw new IOException("bps: target copy out of range");
                    int t = (int) targetRel;
                    for (int i = 0; i < n; i++) out[outPos + i] = out[t + i];
                    targetRel += n;
                    break;
                }
            }
            outPos += n;
        }
        if (outPos != out.length) throw new IOException("bps: short output");
        if (crc32(out, 0, out.length) != u32(patch, patch.length - 8)) {
            throw new IOException("bps: target checksum mismatch");
        }
        return out;
    }

    private static void checkHeader(byte[] p) throws IOException {
        if (p == null || p.length < 4 + 3 + 12 || p[0] != 'B' || p[1] != 'P' || p[2] != 'S' || p[3] != '1') {
            throw new IOException("bps: not a BPS1 patch");
        }
    }

    private static long u32(byte[] b, int o) {
        return (b[o] & 0xFFL) | (b[o + 1] & 0xFFL) << 8 | (b[o + 2] & 0xFFL) << 16 | (b[o + 3] & 0xFFL) << 24;
    }

    /** BPS variable-length number. */
    private static long num(byte[] p, int[] pos, int end) throws IOException {
        long data = 0, shift = 1;
        for (int i = 0; i < 9; i++) {
            if (pos[0] >= end) throw new IOException("bps: truncated");
            int x = p[pos[0]++] & 0xFF;
            data += (x & 0x7F) * shift;
            if ((x & 0x80) != 0) return data;
            shift <<= 7;
            data += shift;
        }
        throw new IOException("bps: number too long");
    }
}
