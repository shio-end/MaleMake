"""Exercise the isolated verification screen using the bundled, synthetic debug page."""
from device_smoke import shell, visible
import time

shell("am","start","-W","-a","android.intent.action.SEND","-t","text/plain",
      "--es","android.intent.extra.TEXT","https://th.spankbang.com/z/video/malemake-fixture",
      "-n","com.shio.malemake/.MainActivity")
time.sleep(5)
visible("เปิดเว็บเพื่อยืนยันอายุ",tap=True)
visible("Start test player")
visible("ตรวจคลิปนี้",tap=True)
visible("ยังไม่พบการเล่นคลิปหลัก")
visible("ปิด",tap=True)
# Let Android destroy the previous process window and finish the exit transition.
visible("เปิดเว็บเพื่อยืนยันอายุ")
time.sleep(4)
visible("เปิดเว็บเพื่อยืนยันอายุ",tap=True)
visible("Start test player")
visible("ยืนยันอายุบนเว็บด้วยตนเอง")
visible("Start test player",tap=True)
visible("Fixture is playing")
visible("ตรวจคลิปนี้",tap=True)
visible("Browser fixture")
visible("720p")
visible("เปิดเว็บไซต์อีกครั้ง")
print("Verified isolated page, no early selection, close, fresh session, playback and 720p return",flush=True)
