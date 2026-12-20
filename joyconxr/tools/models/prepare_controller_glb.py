#!/usr/bin/env python3
"""
Prepara um GLB com compressão Draco para uso no JoyconXR:
  1. decodifica o mesh Draco;
  2. reduz os triângulos (padrão 20000; o original tem 1 milhão, pesado demais para celular);
  3. calcula normais suaves;
  4. converte para o referencial do controle: X direita, Y cima, frente = -Z, em metros,
     centrado no centróide;
  5. grava um GLB simples (sem Draco, índices uint16) com `extras.muzzle` = ponta da frente.

Mapeamento usado (modelo "game_controller": cabo ao longo de Y, botões para +Z, anel no topo):
    local = (x, z, -y) * escala     -> cabo vira o eixo Z, anel fica na frente (-Z), botões para cima (+Y)

Uso:  python3 -I prepare_controller_glb.py entrada.glb saida.glb [triangulos] [comprimento_em_metros] [passos_de_suavizacao]
Requer: numpy, DracoPy, fast-simplification
"""
import json
import struct
import sys

import numpy as np
import DracoPy
import fast_simplification


def read_glb(path):
    d = open(path, 'rb').read()
    off = 12
    j = binchunk = None
    while off < len(d):
        clen, ctype = struct.unpack('<I4s', d[off:off + 8])
        body = d[off + 8:off + 8 + clen]
        if ctype == b'JSON':
            j = json.loads(body)
        elif ctype.startswith(b'BIN'):
            binchunk = body
        off += 8 + clen
    return j, binchunk


def vertex_normals(v, f):
    fn = np.cross(v[f[:, 1]] - v[f[:, 0]], v[f[:, 2]] - v[f[:, 0]])  # ponderado pela área
    n = np.zeros_like(v)
    for k in range(3):
        np.add.at(n, f[:, k], fn)
    ln = np.linalg.norm(n, axis=1, keepdims=True)
    ln[ln == 0] = 1
    return (n / ln).astype(np.float32)


def taubin_smooth(v, f, iters, lam=0.5, mu=-0.53):
    """Suaviza ondulações da decimação sem encolher a malha (filtro de Taubin)."""
    e = np.concatenate([f[:, [0, 1]], f[:, [1, 2]], f[:, [2, 0]]])
    e = np.concatenate([e, e[:, ::-1]])
    deg = np.bincount(e[:, 0], minlength=len(v)).astype(np.float32)
    deg[deg == 0] = 1
    v = v.copy()
    for _ in range(iters):
        for k in (lam, mu):
            acc = np.zeros_like(v)
            np.add.at(acc, e[:, 0], v[e[:, 1]])
            v += k * (acc / deg[:, None] - v)
    return v


def pad4(b, fill=b'\x00'):
    return b + fill * ((4 - len(b) % 4) % 4)


def main():
    src, dst = sys.argv[1], sys.argv[2]
    target = int(sys.argv[3]) if len(sys.argv) > 3 else 20000
    length = float(sys.argv[4]) if len(sys.argv) > 4 else 0.16

    j, b = read_glb(src)
    prim = j['meshes'][0]['primitives'][0]
    bv = j['bufferViews'][prim['extensions']['KHR_draco_mesh_compression']['bufferView']]
    start = bv.get('byteOffset', 0)
    mesh = DracoPy.decode(b[start:start + bv['byteLength']])
    pts = np.asarray(mesh.points, dtype=np.float32)
    faces = np.asarray(mesh.faces, dtype=np.int32).reshape(-1, 3)

    ratio = max(0.0, 1.0 - target / len(faces))
    v, f = fast_simplification.simplify(pts, faces, target_reduction=ratio)
    v = v.astype(np.float32)
    f = f.astype(np.int32)
    if len(v) > 65535:
        raise SystemExit('mais de 65535 vértices: reduza mais os triângulos')

    smooth = int(sys.argv[5]) if len(sys.argv) > 5 else 0
    if smooth > 0:
        v = taubin_smooth(v, f, smooth).astype(np.float32)
    n = vertex_normals(v, f)

    # referencial do controle
    v = np.stack([v[:, 0], v[:, 2], -v[:, 1]], axis=1)
    n = np.stack([n[:, 0], n[:, 2], -n[:, 1]], axis=1)
    scale = length / (v[:, 2].max() - v[:, 2].min())
    v = (v - v.mean(axis=0)) * scale
    v = v.astype(np.float32)

    muzzle_z = float(v[:, 2].min())  # ponta da frente (-Z)

    pos_b = v.tobytes()
    nor_b = n.astype(np.float32).tobytes()
    idx_b = pad4(f.astype(np.uint16).reshape(-1).tobytes())
    binblob = pos_b + nor_b + idx_b

    gltf = {
        'asset': {'version': '2.0', 'generator': 'JoyconXR prepare_controller_glb.py'},
        'scene': 0,
        'scenes': [{'nodes': [0]}],
        'nodes': [{'name': 'controller', 'mesh': 0, 'extras': {'muzzle': [0.0, 0.0, muzzle_z]}}],
        'meshes': [{'primitives': [{'attributes': {'POSITION': 0, 'NORMAL': 1}, 'indices': 2, 'material': 0}]}],
        'materials': [{'name': 'Material', 'pbrMetallicRoughness': {
            'baseColorFactor': [0.8, 0.8, 0.8, 1.0], 'metallicFactor': 0.0, 'roughnessFactor': 0.5}}],
        'buffers': [{'byteLength': len(binblob)}],
        'bufferViews': [
            {'buffer': 0, 'byteOffset': 0, 'byteLength': len(pos_b), 'target': 34962},
            {'buffer': 0, 'byteOffset': len(pos_b), 'byteLength': len(nor_b), 'target': 34962},
            {'buffer': 0, 'byteOffset': len(pos_b) + len(nor_b), 'byteLength': f.size * 2, 'target': 34963},
        ],
        'accessors': [
            {'bufferView': 0, 'componentType': 5126, 'count': int(len(v)), 'type': 'VEC3',
             'min': v.min(axis=0).tolist(), 'max': v.max(axis=0).tolist()},
            {'bufferView': 1, 'componentType': 5126, 'count': int(len(v)), 'type': 'VEC3'},
            {'bufferView': 2, 'componentType': 5123, 'count': int(f.size), 'type': 'SCALAR'},
        ],
    }
    js = pad4(json.dumps(gltf, separators=(',', ':')).encode(), b' ')
    total = 12 + 8 + len(js) + 8 + len(binblob)
    with open(dst, 'wb') as out:
        out.write(struct.pack('<4sII', b'glTF', 2, total))
        out.write(struct.pack('<I4s', len(js), b'JSON') + js)
        out.write(struct.pack('<I4s', len(binblob), b'BIN\x00') + binblob)

    print(f'{len(v)} vértices, {len(f)} triângulos, {total} bytes, muzzle z = {muzzle_z:.4f} m')
    print('bbox min', v.min(axis=0), 'max', v.max(axis=0))


if __name__ == '__main__':
    main()
