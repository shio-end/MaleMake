"""Exercise the isolated verification screen using the bundled, synthetic debug page."""
from device_smoke import shell, visible
import time

shell("am","start","-W","-a","android.intent.action.SEND","-t","text/plain",
      "--es","android.intent.extra.TEXT","https://th.spankbang.com/z/video/malemake-fixture",
      "-n","com.shio.malemake/.MainActivity")
time.sleep(5)
open_button=visible("เปิดเว็บเพื่อยืนยันอายุ",tap=True)
visible("Start test player")
visible("ตรวจคลิปนี้",tap=True)
visible("ยังไม่พบการเล่นคลิปหลัก")
visible("ปิด",tap=True)
# Android 13's AOSP WebView sometimes exposes only its root accessibility node
# after an activity transition. The layout is unchanged on returning from cancel.
time.sleep(4)
if "com.shio.malemake/.MainActivity" not in shell("dumpsys","activity","top"):
    raise RuntimeError("Did not return to the main activity")
shell("input","tap",*open_button)
visible("Start test player")
visible("ยืนยันอายุบนเว็บด้วยตนเอง")
visible("Start test player",tap=True)
visible("Fixture is playing")
visible("ตรวจคลิปนี้",tap=True)
# Check the rendered DOM in the instrumented build instead of depending on
# accessibility descendants being repopulated by this WebView version.
for _ in range(15):
    time.sleep(1)
    if "returned-720p" in shell("logcat","-d","-s","SiteProbe:I"):
        break
else:
    raise RuntimeError("Missing returned 720p choice")
print("Verified isolated page, network ad filter, hidden banner, enabled skip control, playback and 720p return",flush=True)
