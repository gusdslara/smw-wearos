#!/usr/bin/env python3
"""Falha se smw_assets.bps voltar a carregar dados do jogo (bring your own ROM).

O patch só pode trazer como literal o cabeçalho/índice do smw_assets.dat (nomes e tamanhos dos recursos)
e metadados de formato (tabelas de endereços/offsets do restool). Gráficos e outros dados vêm da ROM do
jogador (ver tools/byo_bps.py). Limites: no máximo HEADER_MAX bytes de literal no início do alvo e
OTHER_MAX bytes no resto.
"""
import sys
from byo_bps import read_vint

HEADER_MAX = 6 * 1024
OTHER_MAX = 2560

bps = open(sys.argv[1] if len(sys.argv) > 1 else "wear/src/main/assets/smw_assets.bps", "rb").read()
p = 4
src, p = read_vint(bps, p)
tgt, p = read_vint(bps, p)
meta, p = read_vint(bps, p)
p += meta
out = head = other = 0
while p < len(bps) - 12:
    d, p = read_vint(bps, p)
    act, ln = d & 3, (d >> 2) + 1
    if act == 1:
        h = max(0, min(ln, HEADER_MAX - out))
        head += h
        other += ln - h
        p += ln
    elif act in (2, 3):
        _, p = read_vint(bps, p)
    out += ln
print(f"literais: cabeçalho {head} B, resto {other} B (limite {OTHER_MAX} B)")
sys.exit(1 if other > OTHER_MAX else 0)
