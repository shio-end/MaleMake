"""Test the Android share flow on a fresh emulator with the MDN CC0 sample."""
from hashlib import sha256
import re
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
    raise RuntimeError("Cannot find " + text)


def test_magnifier():
    visible("ดูไฟล์", tap=True)
    visible("ขยายซับ", tap=True)
    visible("ภาพขยายพร้อมแล้ว")
    visible("เพิ่มการขยาย", tap=True)
    visible("4×")
    visible("รีเซ็ตกรอบขยาย", tap=True)
    visible("3×")
    print("Verified local playback, frame copy, zoom and reset", flush=True)


def rotate_with_clip():
    """The workflow's 720x1440 phone must place the selected format in the right pane."""
    shell("wm", "user-rotation", "lock", "1")
    try:
        deadline = time.monotonic() + 40
        while time.monotonic() < deadline:
            time.sleep(2)
            tree = screen()
            if wait_for_system_ui(tree):
                continue
            for node in tree.iter("node"):
                name = node.get("text", "") + node.get("content-desc", "")
                if "MP4" in name or "ต้นฉบับ" in name:
                    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                    if right > left >= 720 and bottom > top:
                        print("Verified landscape clip controls in the right pane", flush=True)
                        return
        raise RuntimeError("No landscape format in the right pane")
    finally:
        shell("wm", "user-rotation", "lock", "0")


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
    rotated = False
    deadline = time.monotonic() + 65
    while time.monotonic() < deadline:
        time.sleep(2)
        tree = screen()
        if wait_for_system_ui(tree):
            continue
        button = find_button(tree)
        if button:
            if not rotated:
                rotate_with_clip()
                rotated = True
                deadline = time.monotonic() + 45
                continue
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
