"""Drive a real, signed GitHub release through an in-app update on a fresh AVD."""
import re
import subprocess
import sys
import time

from device_smoke import shell, screen, wait_for_system_ui

PACKAGE = "com.shio.malemake"


def update(target):
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    shell("appops", "set", PACKAGE, "REQUEST_INSTALL_PACKAGES", "allow")
    # A newly provisioned launcher can take focus while the app is starting.
    # Reopen settings only before requesting an update, never during installation.
    def open_settings():
        print(shell("am", "start", "-W", "-n", PACKAGE + "/.MainActivity",
                    "-a", PACKAGE + ".UPDATE"), flush=True)
        time.sleep(4)

    open_settings()
    starts=1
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
        if not requested and not any(n.get("package") == PACKAGE for n in tree.iter("node")):
            if starts>=4:
                raise RuntimeError("MaleMake did not reach the foreground")
            starts+=1
            open_settings()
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
            if not requested and not scrolled and any(
                    "อัปเดตแอป" in n.get("text", "") for n in tree.iter("node")):
                shell("input", "swipe", "360", "1100", "360", "360", "400")
                scrolled = True
    raise RuntimeError("Did not reach " + target)


if __name__ == "__main__":
    update(sys.argv[1])
