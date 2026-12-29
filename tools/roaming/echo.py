"""Reply to the test's F24 marker on a Windows Sunshine host."""

import socket
import time
from ctypes import windll

VK_F24 = 0x87


def acknowledge(conn):
    # Discard stale F24 state. Only sample this test key during a pending check.
    windll.user32.GetAsyncKeyState(VK_F24)
    conn.sendall(b"READY\n")
    deadline = time.monotonic() + 2.85
    while time.monotonic() < deadline:
        if windll.user32.GetAsyncKeyState(VK_F24):
            conn.sendall(b"ACK\n")
            return
        time.sleep(0.002)
    conn.sendall(b"MISS\n")


if __name__ == "__main__":
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 29977))
        listener.listen(3)
        while True:
            client, _ = listener.accept()
            with client:
                try:
                    client.settimeout(3)
                    acknowledge(client)
                except OSError:
                    pass
