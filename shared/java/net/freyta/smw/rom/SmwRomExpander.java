package net.freyta.smw.rom;

/**
 * Bring your own ROM: monta a origem do smw_assets.bps a partir da ROM do jogador.
 *
 * <p>O patch não traz gráficos do jogo. Os recursos kGfx32 e kGfx33 do smw_assets.dat são os gráficos
 * da ROM descomprimidos (LZ2, como {@code util.decomp} do restool); o aparelho (ou o computador, no build-with-rom.sh) os descomprime aqui e o
 * patch os copia de {@code ROM || gfx32 || gfx33}. Ver tools/byo_bps.py.
 */
final class SmwRomExpander {
    /** CRC32 da ROM SMW (USA) sem cabeçalho de copiadora: confere o jogo antes de aplicar o patch. */
    static final long ROM_CRC = 0xb19ed489L;

    private SmwRomExpander() {}

    /** ROM seguida dos gráficos 0x32 e 0x33 descomprimidos. */
    static byte[] expand(byte[] rom) {
        byte[] gfx32 = decomp(rom, 0x80000 | word(rom, 0xB8D8));
        byte[] gfx33 = decomp(rom, 0x80000 | word(rom, 0xB88B));
        byte[] out = new byte[rom.length + gfx32.length + gfx33.length];
        System.arraycopy(rom, 0, out, 0, rom.length);
        System.arraycopy(gfx32, 0, out, rom.length, gfx32.length);
        System.arraycopy(gfx33, 0, out, rom.length + gfx32.length, gfx33.length);
        return out;
    }

    /** Endereço SNES LoROM -> byte da ROM. */
    private static int at(byte[] rom, int ea) {
        if ((ea & 0x8000) == 0) throw new IllegalArgumentException("endereço fora da ROM");
        return rom[((ea >> 16) & 0x7f) * 0x8000 + (ea & 0x7fff)] & 0xff;
    }

    private static int word(byte[] rom, int ea) {
        return at(rom, ea) | at(rom, ea + 1) << 8;
    }

    /** LZ2 do Super Mario World (mesma lógica de util.decomp do restool). */
    static byte[] decomp(byte[] rom, int start) {
        byte[] out = new byte[64 * 1024];
        int n = 0;
        int ea = start;
        while (true) {
            int b = at(rom, ea);
            ea = advance(ea);
            if (b == 0xff) return java.util.Arrays.copyOf(out, n);
            int cmd, lx;
            if ((b & 0xe0) != 0xe0) {
                lx = b & 0x1f;
                cmd = b & 0xe0;
            } else {
                cmd = (b << 3) & 0xe0;
                lx = ((b & 3) << 8) | at(rom, ea);
                ea = advance(ea);
            }
            lx += 1;
            if (n + lx > out.length) out = java.util.Arrays.copyOf(out, Math.max(out.length * 2, n + lx));
            if (cmd == 0x00) { // literal
                for (int i = 0; i < lx; i++) {
                    out[n++] = (byte) at(rom, ea);
                    ea = advance(ea);
                }
            } else if ((cmd & 0x80) != 0) { // cópia de trecho já descomprimido (offset big-endian)
                int offs = at(rom, ea) << 8;
                ea = advance(ea);
                offs |= at(rom, ea);
                ea = advance(ea);
                for (int i = 0; i < lx; i++) out[n++] = out[offs + i];
            } else if ((cmd & 0x40) == 0) { // memset
                byte v = (byte) at(rom, ea);
                ea = advance(ea);
                for (int i = 0; i < lx; i++) out[n++] = v;
            } else if ((cmd & 0x20) == 0) { // memset16
                byte b1 = (byte) at(rom, ea);
                ea = advance(ea);
                byte b2 = (byte) at(rom, ea);
                ea = advance(ea);
                while (lx > 0) {
                    out[n++] = b1;
                    if (lx == 1) break;
                    out[n++] = b2;
                    lx -= 2;
                }
            } else { // incremento
                int v = at(rom, ea);
                ea = advance(ea);
                for (int i = 0; i < lx; i++) out[n++] = (byte) (v++ & 0xff);
            }
        }
    }

    /** Próximo endereço, pulando a metade baixa do banco seguinte (LoROM). */
    private static int advance(int ea) {
        ea++;
        if ((ea & 0xffff) == 0) ea += 0x8000;
        return ea;
    }
}
