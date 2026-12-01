#!/usr/bin/env python3
"""Reescreve smw_assets.bps para não carregar gráficos do jogo (bring your own ROM).

O patch original transforma a ROM em smw_assets.dat. Os recursos kGfx32 e kGfx33 do .dat são gráficos
da ROM DESCOMPRIMIDOS (LZ2, util.decomp do restool), então apareciam no patch como bytes literais.

O patch novo usa como origem a "ROM expandida" que o relógio monta a partir da ROM do jogador:

    ROM (sem cabeçalho de copiadora) || LZ2(kGfx32) || LZ2(kGfx33)

e esses dois recursos viram cópias dessa origem. Não é preciso ter a ROM: a procedência de cada byte do
.dat sai do patch original, e o CRC da origem expandida é a continuação do CRC da ROM (rodapé do patch).

Uso: tools/byo_bps.py <patch original> <smw_assets.dat de referência> <patch novo>
"""
import struct
import sys
import zlib

GFX_ASSETS = ("kGfx32", "kGfx33")


def read_vint(buf, p):
    d, s = 0, 1
    while True:
        x = buf[p]
        p += 1
        d += (x & 0x7F) * s
        if x & 0x80:
            return d, p
        s <<= 7
        d += s


def write_vint(n):
    out = bytearray()
    while True:
        x = n & 0x7F
        n >>= 7
        if n == 0:
            out.append(0x80 | x)
            return bytes(out)
        out.append(x)
        n -= 1


def asset_spans(dat):
    hdr = 16 + 32 + 32
    n, klen = struct.unpack_from("II", dat, hdr)
    off = hdr + 8
    sizes = struct.unpack_from("%dI" % n, dat, off)
    off += 4 * n
    names = dat[off:off + klen].split(b"\0")[:n]
    off += klen
    spans = {}
    for nm, sz in zip(names, sizes):
        while off & 3:
            off += 1
        spans[nm.decode()] = (off, sz)
        off += sz
    return spans


def decode(bps, target_size):
    """Procedência de cada byte do alvo: (True, offset na origem) ou (False, byte literal)."""
    assert bps[:4] == b"BPS1"
    p = 4
    src_size, p = read_vint(bps, p)
    tgt_size, p = read_vint(bps, p)
    meta, p = read_vint(bps, p)
    p += meta
    assert tgt_size == target_size
    from_src = bytearray(tgt_size)  # 1 = vem da origem
    value = [0] * tgt_size
    out = src_rel = tgt_rel = 0
    end = len(bps) - 12
    while p < end:
        d, p = read_vint(bps, p)
        act, ln = d & 3, (d >> 2) + 1
        if act == 0:  # SourceRead
            for i in range(ln):
                from_src[out + i], value[out + i] = 1, out + i
        elif act == 1:  # TargetRead
            for i in range(ln):
                value[out + i] = bps[p + i]
            p += ln
        else:
            rel, p = read_vint(bps, p)
            rel = -(rel >> 1) if rel & 1 else rel >> 1
            if act == 2:  # SourceCopy
                src_rel += rel
                for i in range(ln):
                    from_src[out + i], value[out + i] = 1, src_rel + i
                src_rel += ln
            else:  # TargetCopy
                tgt_rel += rel
                for i in range(ln):
                    from_src[out + i], value[out + i] = from_src[tgt_rel + i], value[tgt_rel + i]
                tgt_rel += ln
        out += ln
    assert out == tgt_size
    src_crc = struct.unpack_from("<I", bps, len(bps) - 12)[0]
    return src_size, from_src, value, src_crc


def encode(src_size, tgt_size, from_src, value, src_crc, tgt_crc):
    body = bytearray(b"BPS1")
    body += write_vint(src_size) + write_vint(tgt_size) + write_vint(0)
    out, src_rel, n = 0, 0, tgt_size
    while out < n:
        if from_src[out] and value[out] == out:  # SourceRead
            j = out
            while j < n and from_src[j] and value[j] == j:
                j += 1
            body += write_vint(((j - out - 1) << 2) | 0)
        elif from_src[out]:  # SourceCopy de um trecho contíguo
            j = out + 1
            while j < n and from_src[j] and value[j] == value[j - 1] + 1 and value[j] != j:
                j += 1
            rel = value[out] - src_rel
            body += write_vint(((j - out - 1) << 2) | 2)
            body += write_vint((abs(rel) << 1) | (1 if rel < 0 else 0))
            src_rel = value[out] + (j - out)
        else:  # TargetRead: só sobra o que não está na ROM nem é derivável dela
            j = out
            while j < n and not from_src[j]:
                j += 1
            body += write_vint(((j - out - 1) << 2) | 1)
            body += bytes(value[out:j])
        out = j
    body += struct.pack("<II", src_crc, tgt_crc)
    body += struct.pack("<I", zlib.crc32(body) & 0xFFFFFFFF)
    return bytes(body)


def main(src_patch, ref_dat, dst_patch):
    bps = open(src_patch, "rb").read()
    dat = open(ref_dat, "rb").read()
    rom_size, from_src, value, rom_crc = decode(bps, len(dat))
    spans = asset_spans(dat)
    extra = bytearray()
    for name in GFX_ASSETS:
        off, size = spans[name]
        base = rom_size + len(extra)
        for i in range(size):
            from_src[off + i], value[off + i] = 1, base + i
        extra += dat[off:off + size]
    src_size = rom_size + len(extra)
    src_crc = zlib.crc32(bytes(extra), rom_crc) & 0xFFFFFFFF  # CRC de ROM || gráficos
    tgt_crc = zlib.crc32(dat) & 0xFFFFFFFF
    new = encode(src_size, len(dat), from_src, value, src_crc, tgt_crc)
    open(dst_patch, "wb").write(new)
    literal = sum(1 for i in range(len(dat)) if not from_src[i])
    print(f"origem: ROM {rom_size} + gráficos {len(extra)} = {src_size} bytes (CRC {src_crc:08x})")
    print(f"patch: {len(bps)} -> {len(new)} bytes; literais restantes: {literal}")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
