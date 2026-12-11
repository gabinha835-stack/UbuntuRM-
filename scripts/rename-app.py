#!/usr/bin/env python3
"""Troca o nome do app (texto "GH3 Web") dentro do resources.arsc de um APK já compilado.

Uso: rename-app.py resources.arsc "Novo nome" [nome_antigo]
Reescreve o pool global de strings do arsc (UTF-8 ou UTF-16) e atualiza os tamanhos.
"""
import struct
import sys

RES_TABLE_TYPE = 0x0002
RES_STRING_POOL_TYPE = 0x0001
UTF8_FLAG = 1 << 8


def read_len8(b, off):
    n = b[off]
    off += 1
    if n & 0x80:
        n = ((n & 0x7F) << 8) | b[off]
        off += 1
    return n, off


def write_len8(n):
    return bytes([n]) if n < 0x80 else bytes([0x80 | (n >> 8), n & 0xFF])


def write_len16(n):
    return struct.pack('<H', n) if n < 0x8000 else struct.pack('<HH', 0x8000 | (n >> 16), n & 0xFFFF)


def main():
    path, new = sys.argv[1], sys.argv[2]
    old = sys.argv[3] if len(sys.argv) > 3 else 'GH3 Web'
    data = bytearray(open(path, 'rb').read())

    t_type, t_hdr, t_size = struct.unpack_from('<HHI', data, 0)
    assert t_type == RES_TABLE_TYPE, 'não é um resources.arsc'
    p = t_hdr  # primeiro filho: pool global de strings
    p_type, p_hdr, p_size, n_str, n_style, flags, str_start, style_start = struct.unpack_from('<HHIIIIII', data, p)
    assert p_type == RES_STRING_POOL_TYPE, 'pool de strings não encontrado'
    utf8 = bool(flags & UTF8_FLAG)

    offsets = list(struct.unpack_from('<%dI' % n_str, data, p + p_hdr))
    base = p + str_start
    strings = []
    for i in range(n_str):
        o = base + offsets[i]
        if utf8:
            _, o2 = read_len8(data, o)          # tamanho em caracteres
            blen, o2 = read_len8(data, o2)      # tamanho em bytes
            strings.append(bytes(data[o2:o2 + blen]).decode('utf-8'))
        else:
            n = struct.unpack_from('<H', data, o)[0]
            o2 = o + 2
            if n & 0x8000:
                n = ((n & 0x7FFF) << 16) | struct.unpack_from('<H', data, o2)[0]
                o2 += 2
            strings.append(bytes(data[o2:o2 + n * 2]).decode('utf-16-le'))

    hits = [i for i, s in enumerate(strings) if s == old]
    if not hits:
        if new in strings:
            print('Nome já está aplicado, nada a fazer.')
            return
        sys.exit(f'ERRO: string "{old}" não encontrada no arsc')
    print(f'Substituindo {len(hits)} string(s) "{old}" -> "{new}"')
    for i in hits:
        strings[i] = new

    # Reconstrói os dados das strings
    blob = bytearray()
    new_offsets = []
    for s in strings:
        new_offsets.append(len(blob))
        if utf8:
            raw = s.encode('utf-8')
            blob += write_len8(len(s)) + write_len8(len(raw)) + raw + b'\x00'
        else:
            raw = s.encode('utf-16-le')
            blob += write_len16(len(s)) + raw + b'\x00\x00'
    while len(blob) % 4:
        blob += b'\x00'

    # Estilos (se existirem) ficam logo depois das strings
    styles = bytes(data[p + style_start:p + p_size]) if n_style else b''
    new_str_start = p_hdr + 4 * n_str + 4 * n_style
    new_style_start = (new_str_start + len(blob)) if n_style else 0
    new_size = new_str_start + len(blob) + len(styles)
    style_offsets = bytes(data[p + p_hdr + 4 * n_str:p + p_hdr + 4 * n_str + 4 * n_style])

    header = struct.pack('<HHIIIIII', p_type, p_hdr, new_size, n_str, n_style, flags, new_str_start, new_style_start)
    header += bytes(data[p + 28:p + p_hdr])  # resto do cabeçalho, se houver
    pool = header + struct.pack('<%dI' % n_str, *new_offsets) + style_offsets + bytes(blob) + styles
    assert len(pool) == new_size, (len(pool), new_size)

    out = bytearray(data[:p]) + pool + data[p + p_size:]
    struct.pack_into('<I', out, 4, len(out))  # tamanho total da tabela
    open(path, 'wb').write(out)
    print('OK')


main()
