#!/usr/bin/env python3
"""
Lets a real phone reach Shasha Connect inside the Android emulator (debug only).

The emulator's address (10.0.2.15) is private to the Mac, so:
  1. adb -s emulator-5554 forward tcp:8571 tcp:8571     # Mac 127.0.0.1:8571 -> emulator :8571
  2. python3 tools/cast-relay.py                         # Mac <LAN IP>:8571 -> 127.0.0.1:8571
  3. Build with shasha.castHost=<Mac LAN IP> in local.properties so the QR code shows the Mac's address.

Stop it with Ctrl-C when done: while it runs, anyone on the Wi-Fi can open the pairing page (pairing still
needs the code on the TV). It copies bytes only and logs nothing but connection counts.
"""
import os
import socket
import sys
import threading

LISTEN_PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8571
TARGET = ("127.0.0.1", int(sys.argv[2]) if len(sys.argv) > 2 else LISTEN_PORT)


def lan_ip():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("192.0.2.1", 9))  # TEST-NET address: picks the LAN interface, sends nothing
        return s.getsockname()[0]
    finally:
        s.close()


def pipe(src, dst):
    try:
        while True:
            data = src.recv(65536)
            if not data:
                break
            dst.sendall(data)
    except OSError:
        pass
    finally:
        for s in (src, dst):
            try:
                s.shutdown(socket.SHUT_RDWR)
            except OSError:
                pass


def main():
    # The address the QR shows (shasha.castHost); a VPN can make the guess below pick the wrong network.
    host = os.environ.get("SHASHA_CAST_HOST") or lan_ip()
    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind((host, LISTEN_PORT))
    server.listen(16)
    print(f"Relaying {host}:{LISTEN_PORT} -> {TARGET[0]}:{TARGET[1]} (Ctrl-C to stop)", flush=True)
    count = 0
    while True:
        client, _ = server.accept()
        try:
            upstream = socket.create_connection(TARGET, timeout=5)
            upstream.settimeout(None)
        except OSError:
            client.close()
            continue
        count += 1
        if count % 10 == 1:
            print(f"{count} connection(s)", flush=True)
        threading.Thread(target=pipe, args=(client, upstream), daemon=True).start()
        threading.Thread(target=pipe, args=(upstream, client), daemon=True).start()


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
