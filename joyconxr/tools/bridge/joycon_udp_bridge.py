#!/usr/bin/env python3
"""
Ponte Joy-Con -> UDP para o JoyconXR (roda no PC/Raspberry Pi com Linux).

Requisitos: Linux com Joy-Cons pareados (kernel >= 5.16 tem hid-nintendo, que
expõe o IMU via evdev, mas aqui usamos HID cru), e `pip install hidapi`.

Envia datagramas: [lado(0=L,1=R)] + report HID 0x30 (49 bytes).
Uso: python3 joycon_udp_bridge.py IP_DO_CELULAR [porta]

Observação: NÃO testado em hardware neste ambiente. Se o driver hid-nintendo
reivindicar o dispositivo, o acesso cru via hidapi pode falhar; nesse caso,
descarregue o módulo (sudo modprobe -r hid_nintendo) ou use /dev/hidraw direto.
"""
import socket
import sys
import time

import hid  # pip install hidapi

NINTENDO = 0x057E
PIDS = {0x2006: 0, 0x2007: 1}  # Joy-Con L, Joy-Con R


def send_subcommand(dev, packet, subcmd, arg):
    rumble = bytes([0x00, 0x01, 0x40, 0x40, 0x00, 0x01, 0x40, 0x40])
    dev.write(bytes([0x01, packet & 0x0F]) + rumble + bytes([subcmd, arg]))
    time.sleep(0.05)


def open_joycons():
    devs = {}
    for info in hid.enumerate(NINTENDO, 0):
        side = PIDS.get(info["product_id"])
        if side is None:
            continue
        d = hid.device()
        d.open_path(info["path"])
        send_subcommand(d, 0, 0x03, 0x30)  # modo de report padrão
        send_subcommand(d, 1, 0x40, 0x01)  # liga o IMU
        d.set_nonblocking(True)
        devs[side] = d
    return devs


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    host = sys.argv[1]
    port = int(sys.argv[2]) if len(sys.argv) > 2 else 9876
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    devs = open_joycons()
    if not devs:
        print("Nenhum Joy-Con encontrado.")
        sys.exit(2)
    print("Joy-Cons abertos:", ", ".join({0: "L", 1: "R"}[s] for s in sorted(devs)))
    while True:
        idle = True
        for side, d in devs.items():
            data = d.read(64)
            if data and data[0] == 0x30:
                sock.sendto(bytes([side]) + bytes(data), (host, port))
                idle = False
        if idle:
            time.sleep(0.001)


if __name__ == "__main__":
    main()
