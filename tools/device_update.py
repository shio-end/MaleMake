"""Drive a real, signed GitHub release through an in-app update on a fresh AVD."""
import re
import struct
import subprocess
import sys
import time

from device_smoke import shell, screen, visible, wait_for_system_ui

PACKAGE = "com.shio.malemake"


def rendered_update(frame):
    """Find the upgrade button above Check now on this workflow's portrait emulator."""
    width, height, fmt = struct.unpack_from("<III", frame)
    size = width * height * 4
    if (width, height, fmt) != (720, 1440, 1) or len(frame) - size not in (12, 16):
        return None
    pixels = frame[-size:]

    def pixel(x, y):
        i = (y * width + x) * 4
        return pixels[i:i+4]

    def coral(r, g, b, a):
        return r >= 245 and 64 <= g <= 118 and 48 <= b <= 88 and a == 255

    # Match both ends of the gradient and the separate full-width light button
    # underneath. Avoid similarly colored navigation icons and download controls.
    rows = [y for y in range(420, 1160)
            if coral(*pixel(112, y)) and coral(*pixel(608, y))]
    if not 85 <= len(rows) <= 98 or rows[-1] - rows[0] + 1 != len(rows):
        return None
    y = (rows[0] + rows[-1]) // 2
    if all(pixel(x, y + 108) == bytes.fromhex("ddf5f6ff") for x in (112, 608)):
        return str(width // 2), str(y)
    return None


def update(target):
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    shell("appops", "set", PACKAGE, "REQUEST_INSTALL_PACKAGES", "allow")
    # Open the public launcher and tap the actual bell. The notification action
    # is internal and Android need not accept it from the adb shell UID.
    print(shell("am", "start", "-W", "-n", PACKAGE + "/.MainActivity",
                "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER"), flush=True)
    time.sleep(5)
    visible("การแจ้งเตือนและอัปเดต", tap=True)
    deadline = time.monotonic() + 160
    requested = confirmed = scrolled = False
    while time.monotonic() < deadline:
        time.sleep(2)
        if "versionName=" + target in shell("dumpsys", "package", PACKAGE).split():
            assert requested and confirmed
            print("Verified in-app update to", target, flush=True)
            return
        try:
            tree = screen()
        except subprocess.CalledProcessError:
            # A cold start or a switch to Package Installer can briefly have no root.
            continue
        if wait_for_system_ui(tree):
            continue
        print([n.get("text") for n in tree.iter("node") if n.get("text")][-12:], flush=True)
        for n in tree.iter("node"):
            if n.get("enabled") != "true" or n.get("clickable") != "true":
                continue
            label = (n.get("text", "") + n.get("content-desc", "")).strip()
            if not requested and "ดาวน์โหลดอัปเดต" in label and n.get("package") == PACKAGE:
                requested = True
            elif (requested and not confirmed and n.get("package", "").endswith("packageinstaller")
                  and label.lower() in ("update", "install")):
                confirmed = True
            else:
                continue
            x, y, right, bottom = map(int, re.findall(r"\d+", n.get("bounds")))
            print("Tapped", label, flush=True)
            shell("input", "tap", str((x + right) // 2), str((y + bottom) // 2))
            break
        else:
            # On Android 13 UiAutomator sometimes sees only the WebView root after
            # opening settings. Keep the installer confirmation strictly label-based.
            if not requested and any(
                    n.get("package") == PACKAGE and n.get("class") == "android.webkit.WebView"
                    and n.get("text") == "MaleMake" and not len(n) for n in tree.iter("node")):
                frame = subprocess.check_output(["adb", "exec-out", "screencap"], timeout=20)
                center = rendered_update(frame)
                if center:
                    print("Tapped rendered update button", center, flush=True)
                    shell("input", "tap", *center)
                    requested = True
                    continue
            if not requested and not scrolled and any(
                    "อัปเดตแอป" in n.get("text", "") for n in tree.iter("node")):
                shell("input", "swipe", "360", "1100", "360", "360", "400")
                scrolled = True
    raise RuntimeError("Did not reach " + target)


if __name__ == "__main__":
    update(sys.argv[1])
