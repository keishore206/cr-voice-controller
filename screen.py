"""Find the scrcpy window, grab frames from it, and tap on it (scrcpy forwards clicks as touches)."""
import ctypes
import ctypes.wintypes as wt
import os
import subprocess
import time

import mss
import numpy as np

try:
    ctypes.windll.shcore.SetProcessDpiAwareness(2)
except Exception:
    try:
        ctypes.windll.user32.SetProcessDPIAware()
    except Exception:
        pass

HERE = os.path.dirname(os.path.abspath(__file__))
WINDOW_TITLE = "CRVOICE"
user32 = ctypes.windll.user32


def find_tool(name):
    for root, _, files in os.walk(os.path.join(HERE, "tools")):
        if name in files:
            return os.path.join(root, name)
    return name


ADB = find_tool("adb.exe")
SCRCPY = find_tool("scrcpy.exe")


def adb(*args, timeout=10):
    r = subprocess.run([ADB, *args], capture_output=True, text=True, timeout=timeout)
    return r.stdout.strip()


def device_size():
    out = adb("shell", "wm", "size")
    # "Physical size: 1080x2400" (+ maybe "Override size: ...")
    size = None
    for line in out.splitlines():
        if "size" in line:
            w, h = line.split(":")[1].strip().split("x")
            size = (int(w), int(h))
    if size and size[0] > size[1]:
        size = (size[1], size[0])
    return size


def start_scrcpy():
    if find_window():
        return
    if "offline" in adb("devices"):
        adb("reconnect", "offline")
        time.sleep(2)
    log = open(os.path.join(HERE, "tools", "scrcpy_log.txt"), "w")
    subprocess.Popen([
        SCRCPY, "--window-title", WINDOW_TITLE, "--no-audio", "--max-fps", "60",
        "--max-size", "1280", "--stay-awake", "--video-bit-rate", "8M", "--always-on-top",
    ], stdout=log, stderr=log, creationflags=0x08000000)  # CREATE_NO_WINDOW
    for _ in range(200):  # up to 40 s: first start on a new laptop is slow
        time.sleep(0.2)
        if find_window():
            time.sleep(1.5)
            return
    raise RuntimeError("Phone mirror window did not appear. Check tools\\scrcpy_log.txt - "
                       "is the phone unlocked, plugged in, and USB debugging allowed?")


def find_window():
    return user32.FindWindowW(None, WINDOW_TITLE)


class Screen:
    """Coordinates everywhere are normalized (0..1) relative to the phone screen."""

    def __init__(self):
        self.sct = mss.mss()
        self.dev = device_size() or (1080, 2400)
        self.rect = None
        self.update_rect()

    def update_rect(self):
        hwnd = find_window()
        if not hwnd:
            raise RuntimeError("scrcpy window not found")
        if user32.IsIconic(hwnd):
            user32.ShowWindow(hwnd, 9)  # restore if minimized
        # keep the phone window above everything: we capture and tap screen pixels
        user32.SetWindowPos(wt.HWND(hwnd), wt.HWND(-1), 0, 0, 0, 0, 0x0001 | 0x0002 | 0x0010)
        r = wt.RECT()
        user32.GetClientRect(hwnd, ctypes.byref(r))
        pt = wt.POINT(0, 0)
        user32.ClientToScreen(hwnd, ctypes.byref(pt))
        cw, ch = r.right, r.bottom
        # scrcpy letterboxes the device image inside the client area (centered)
        dw, dh = self.dev
        scale = min(cw / dw, ch / dh)
        w, h = int(dw * scale), int(dh * scale)
        x = pt.x + (cw - w) // 2
        y = pt.y + (ch - h) // 2
        self.rect = (x, y, w, h)
        return self.rect

    def grab(self):
        x, y, w, h = self.rect
        img = np.asarray(self.sct.grab({"left": x, "top": y, "width": w, "height": h}))
        return img[:, :, :3]  # BGRA -> BGR

    def to_screen(self, nx, ny):
        x, y, w, h = self.rect
        return int(x + nx * w), int(y + ny * h)

    def tap(self, nx, ny):
        sx, sy = self.to_screen(nx, ny)
        user32.SetCursorPos(sx, sy)
        user32.mouse_event(0x0002, 0, 0, 0, 0)  # left down
        time.sleep(0.025)
        user32.mouse_event(0x0004, 0, 0, 0, 0)  # left up


class AdbShell:
    """Persistent 'adb shell' - injects touches straight into the phone (works even if mouse clicks fail)."""

    def __init__(self):
        self.dev = device_size() or (1080, 2340)
        self.p = None

    def _ensure(self):
        if self.p is None or self.p.poll() is not None:
            self.p = subprocess.Popen([ADB, "shell"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
                                      stderr=subprocess.DEVNULL, text=True, creationflags=0x08000000)

    def _px(self, nx, ny):
        return int(nx * self.dev[0]), int(ny * self.dev[1])

    def send(self, cmd):
        self._ensure()
        self.p.stdin.write(cmd + "\n")
        self.p.stdin.flush()

    def drag(self, a, b, ms=150):
        (x1, y1), (x2, y2) = self._px(*a), self._px(*b)
        self.send(f"input swipe {x1} {y1} {x2} {y2} {ms}")

    def tap(self, nx, ny):
        x, y = self._px(nx, ny)
        self.send(f"input tap {x} {y}")


class AdbTapper:
    """Fallback (slower): tap through adb directly."""

    def __init__(self):
        self.dev = device_size() or (1080, 2400)

    def tap(self, nx, ny):
        adb("shell", "input", "tap", str(int(nx * self.dev[0])), str(int(ny * self.dev[1])))
