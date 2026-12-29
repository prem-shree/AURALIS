# Auralis - companion app for AirPods on Android
# SPDX-License-Identifier: GPL-3.0-only
"""An AirPods 4 (ANC) case for the Android emulator, to try the connection popup without hardware.

Attaches a virtual Bluetooth controller to the emulator's radio (netsim) and has it advertise the
bytes that are documented in docs/PROTOCOL.md. It exercises Android and Auralis, but says nothing
about real AirPods.

Usage: start an emulator, install the debug APK, then run  python3 virtual_case.py [path/to/netsim.ini]
Commands:
  setup     gives the debug app a finished setup, because no AirPods can be paired in an emulator
  open      both buds in the case, lid open
  shut      both buds in the case, lid shut
  left-out  the left bud has been taken out
  off       silence
  quit
"""
import base64
import os
import socket
import struct
import subprocess
import sys
import tempfile

PACKAGE = "app.auralis.companion.debug"
ACCESSORY = "00:11:22:33:44:55"  # nobody's

ADDRESS = bytes([0x02, 0x00, 0x00, 0x00, 0x00, 0x5A])  # 5A:00:00:00:00:02, a random address

# status: 0x20 left is primary, 0x40 sender in the case, 0x04 both and 0x10 one bud in the case
# lid: bit 0x08 is set while it is shut
STATES = {"open": (0x64, 0x31), "shut": (0x64, 0x39), "left-out": (0x30, 0x31)}


def advertisement(state):
    status, lid = STATES[state]
    # Type, length, sub-type, model 0x201B, status, levels 90 % and 80 %, case 60 %, lid, ...
    message = bytes([0x07, 25, 0x01, 0x1B, 0x20, status, 0x89, 0x06, lid, 0x00, 0x00]) + bytes(16)
    data = bytes([0x4C, 0x00]) + message
    structure = bytes([len(data) + 1, 0xFF]) + data
    return bytes([len(structure)]) + structure.ljust(31, b"\0")


class Controller:
    """Speaks HCI, the standard interface of every Bluetooth chip."""

    def __init__(self, port):
        self.socket = socket.create_connection(("127.0.0.1", port), timeout=10)
        self.received = b""
        self.command(0x03, 0x003)  # reset

    def event(self):
        while len(self.received) < 3 or len(self.received) < 3 + self.received[2]:
            chunk = self.socket.recv(4096)
            if not chunk:
                raise SystemExit("The emulator closed the connection.")
            self.received += chunk
        length = 3 + self.received[2]
        event, self.received = self.received[1:length], self.received[length:]
        return event

    def command(self, group, number, parameters=b""):
        opcode = group << 10 | number
        self.socket.sendall(b"\x01" + struct.pack("<HB", opcode, len(parameters)) + parameters)
        while True:
            event = self.event()
            if event[0] == 0x0E and struct.unpack("<H", event[3:5])[0] == opcode:
                if event[5] != 0:
                    raise SystemExit(f"The controller refused command {opcode:#06x} with status {event[5]:#04x}.")
                return

    def show(self, state):
        self.command(0x08, 0x00A, b"\x00")  # stop advertising
        if state == "off":
            return
        self.command(0x08, 0x005, ADDRESS)
        # Every 150 ms, not connectable, from the random address, on all channels.
        self.command(0x08, 0x006, struct.pack("<HHBBB", 0xF0, 0xF0, 0x03, 0x01, 0x00) + bytes(6) + b"\x07\x00")
        self.command(0x08, 0x008, advertisement(state))
        self.command(0x08, 0x00A, b"\x01")


def preferences(values):
    """The file format of Android's DataStore: a protobuf map from names to typed values."""

    def field(number, payload):
        return bytes([number << 3 | 2, len(payload)]) + payload

    def value(content):
        return bytes([0x08, content]) if isinstance(content, bool) else field(5, content.encode())

    return b"".join(field(1, field(1, name.encode()) + field(2, value(content))) for name, content in values.items())


def adb(*arguments):
    result = subprocess.run(["adb", "shell", *arguments], capture_output=True, text=True)
    output = (result.stdout + result.stderr).strip()
    if output:
        print(" ", output)
    return result.returncode == 0


def setup():
    files = {
        "settings": preferences({"setup_done": True}),
        "accessory": preferences({"address": ACCESSORY, "name": "Virtual AirPods", "model": "A3055"}),
    }
    write = " && ".join(
        f"echo {base64.b64encode(content).decode()} | base64 -d > files/datastore/{name}.preferences_pb" for name, content in files.items()
    )
    adb("am", "force-stop", PACKAGE)
    if not adb(f"run-as {PACKAGE} sh -c 'mkdir -p files/datastore && {write}'"):
        print("Is the debug APK installed?")
        return
    for permission in ("BLUETOOTH_CONNECT", "BLUETOOTH_SCAN", "POST_NOTIFICATIONS"):
        adb("pm", "grant", PACKAGE, f"android.permission.{permission}")
    # Without it, Android shows a notification instead of the popup while the app is in the background.
    adb("cmd", "companiondevice", "associate", "0", PACKAGE, ACCESSORY)
    adb("am", "start", "-n", f"{PACKAGE}/app.auralis.ui.MainActivity")


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else os.path.join(tempfile.gettempdir(), "netsim.ini")
    if not os.path.exists(path):
        raise SystemExit(f"{path} not found. Is an emulator running? Its radio writes that file.")
    with open(path) as file:
        settings = dict(line.strip().split("=", 1) for line in file if "=" in line)
    controller = Controller(int(settings["hci.port"]))
    print("Attached. Commands:", ", ".join(["setup", *STATES, "off", "quit"]))
    for line in sys.stdin:
        state = line.strip()
        if state == "quit":
            break
        if state == "setup":
            setup()
            continue
        if state in STATES or state == "off":
            controller.show(state)
            print(state)
        elif state:
            print("Unknown:", state)


if __name__ == "__main__":
    main()
