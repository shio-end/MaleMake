"""Test the Android share flow on a fresh emulator with the MDN CC0 sample."""
from hashlib import sha256
import re
import struct
import subprocess
import time
import xml.etree.ElementTree as ET

URL = "https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4"
EXPECTED = "0cd83d944a6ca7822b4a8306cecc60a36e859b041f6702c6a1ad9ead78924451"


def shell(*args):
    return subprocess.check_output(["adb", "shell", *args], timeout=40).decode().strip()


def screen():
    # UiAutomator can return exit code 0 with no XML on cold startup or
    # during a window transition. Don't read the previous window's dump.
    path = "/sdcard/screen.xml"
    for _ in range(5):
        try:
            if path in shell("uiautomator", "dump", path):
                return ET.fromstring(shell("cat", path))
        except (subprocess.CalledProcessError, ET.ParseError):
            pass
        time.sleep(2)
    raise RuntimeError("Android view hierarchy unavailable")


def wait_for_system_ui(tree):
    # A cold emulator can briefly stall System UI. Never dismiss a MaleMake ANR.
    nodes = list(tree.iter("node"))
    title = next((n.get("text") for n in nodes if n.get("resource-id") == "android:id/alertTitle"), "")
    if "System UI" not in title:
        return False
    for node in nodes:
        if node.get("resource-id") == "android:id/aerr_wait":
            x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
            shell("input", "tap", str((x + right) // 2), str((y + bottom) // 2))
            print("Waiting for emulator System UI", flush=True)
            return True
    return False


def find_button(tree):
    # The bottom navigation also contains ดาวน์โหลด. Require the format row
    # and select the wide action button rather than a navigation tab.
    nodes = list(tree.iter("node"))
    def label(node):
        return node.get("text", "") + node.get("content-desc", "")

    if not any("ต้นฉบับ" in label(n) or "MP4" in label(n) for n in nodes):
        return None
    width = max(int(re.findall(r"\d+", n.get("bounds"))[2]) for n in nodes)
    for node in nodes:
        if "ดาวน์โหลด" not in label(node) or node.get("clickable") != "true":
            continue
        x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
        if right - x > width / 2 and bottom > y:
            return (x + right) // 2, (y + bottom) // 2
    return None


def rendered_button(frame, color):
    """Locate a single filled button on the workflow's portrait AVD, in raw screencap RGBA."""
    width, height, fmt = struct.unpack_from("<III", frame)
    if (width, height, fmt) != (720, 1440, 1) or len(frame) - width * height * 4 not in (12, 16):
        return None
    pixels = frame[-width * height * 4:]
    # The button backgrounds are distinct from the input, paste and navigation colors.
    points = [divmod(m.start() // 4, width) for m in re.finditer(re.escape(color), pixels)
              if m.start() % 4 == 0]
    if len(points) < 3500:
        return None
    ys, xs = zip(*points)
    left, right, top, bottom = min(xs), max(xs), min(ys), max(ys)
    if left > width / 2 and 80 <= right-left <= 205 and 55 <= bottom-top <= 90:
        return str((left+right)//2), str((top+bottom)//2)
    return None


def visible(text, tap=False):
    deadline = time.monotonic() + 45
    while time.monotonic() < deadline:
        time.sleep(1)
        tree = screen()
        if wait_for_system_ui(tree):
            continue
        for node in tree.iter("node"):
            name = node.get("text", "") + node.get("content-desc", "")
            if text not in name or (tap and node.get("clickable") != "true"):
                continue
            x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
            if right <= x or bottom <= y:
                continue
            center = (str((x + right) // 2), str((y + bottom) // 2))
            if tap:
                print("Tapped", text, flush=True)
                shell("input", "tap", *center)
            return center
        # AOSP 13 sometimes returns only the root WebView after a new UiAutomator
        # session attaches. Only use this fallback for the two post-download buttons.
        colors = {"ดูไฟล์": bytes.fromhex("dcf5f5ff"), "ขยายซับ": bytes.fromhex("d9f5f6ff")}
        if tap and text in colors and any(
                n.get("package") == "com.shio.malemake" and n.get("class") == "android.webkit.WebView"
                and n.get("text") == "MaleMake" and not len(n) for n in tree.iter("node")):
            frame = subprocess.check_output(["adb", "exec-out", "screencap"], timeout=20)
            center = rendered_button(frame, colors[text])
            if center:
                print("Tapped rendered button", text, center, flush=True)
                shell("input", "tap", *center)
                return center
    raise RuntimeError("Cannot find " + text)


def verify_zoom(expected):
    # After a display resize AOSP may clip accessibility bounds above the
    # bottom controls. Read the native scale value, which is not a tap target.
    for _ in range(5):
        time.sleep(1)
        if any(n.get("package") == "com.shio.malemake" and n.get("class") == "android.widget.TextView"
               and n.get("text") == expected for n in screen().iter("node")):
            print("Verified zoom", expected, flush=True)
            return
    raise RuntimeError("Unexpected zoom, expected " + expected)


def test_magnifier():
    visible("ดูไฟล์", tap=True)
    visible("ขยายซับ", tap=True)
    visible("ภาพขยายพร้อมแล้ว")
    visible("เพิ่มการขยาย", tap=True)
    verify_zoom("4×")
    visible("รีเซ็ตกรอบขยาย", tap=True)
    verify_zoom("3×")
    print("Verified local playback, frame copy, zoom and reset", flush=True)


def run():
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    for _ in range(4):
        if not wait_for_system_ui(screen()):
            break
        time.sleep(4)
    shell("pm", "grant", "com.shio.malemake", "android.permission.POST_NOTIFICATIONS")
    print(shell("am", "start", "-W", "-a", "android.intent.action.SEND", "-t", "text/plain",
                "--es", "android.intent.extra.TEXT", URL, "-n", "com.shio.malemake/.MainActivity"))
    deadline = time.monotonic() + 65
    while time.monotonic() < deadline:
        time.sleep(2)
        tree = screen()
        if wait_for_system_ui(tree):
            continue
        button = find_button(tree)
        if button:
            shell("input", "tap", *map(str, button))
            break
    else:
        raise RuntimeError("No download button and format found")
    deadline = time.monotonic() + 90
    while time.monotonic() < deadline:
        time.sleep(2)
        clip = subprocess.run(["adb", "exec-out", "cat", "/sdcard/Download/MalaMake/flower.mp4"],
                              capture_output=True, timeout=30)
        if sha256(clip.stdout).hexdigest() == EXPECTED:
            print("MDN flower.mp4 verified in Download/MalaMake", len(clip.stdout), "bytes")
            test_magnifier()
            return
    raise RuntimeError("Downloaded file missing or changed")


if __name__ == "__main__":
    run()
