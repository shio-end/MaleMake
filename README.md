# MaleMake

<img src="assets/girl.png" width="96" alt="MaleMake">

แอป Android ภาษาไทยสำหรับบันทึกวิดีโอที่มีสิทธิ์ดาวน์โหลด รองรับ Android 10 ขึ้นไป บน arm64-v8a และ x86_64

## วิธีใช้

1. คัดลอกลิงก์ HTTPS ของวิดีโอหนึ่งคลิปแล้วกด **วางลิงก์** หรือแชร์ข้อความจากแอปอื่นมาที่ MaleMake
2. เลือกคุณภาพจากรายการที่ตรวจพบ ถ้าแหล่งข้อมูลไม่ระบุความละเอียดจะขึ้นว่า **ต้นฉบับ** ขนาดโดยประมาณมีเครื่องหมาย ≈
3. แตะ **ดาวน์โหลด** แล้วดูความคืบหน้าหรือยกเลิกได้ในแท็บดาวน์โหลด
4. เปิดวิดีโอจากแท็บ **ไฟล์** หรือดู 10 รายการล่าสุดในแท็บ **ล่าสุด**

ลองกับ [วิดีโอ CC0 ของ MDN](https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4)

สำหรับ Aki-H ให้วางลิงก์หน้าตอนที่มีรูปแบบ `https://aki-h.com/watch/<id>/` รุ่น 0.1.1 ตรวจตัวเล่นหลักที่ฝัง Google Drive และแสดงตัวเลือก **ต้นฉบับ** เมื่ออ่านส่วนหัว MP4 สาธารณะได้ ลิงก์โฆษณาและเซิร์ฟเวอร์สำรองจะไม่ถูกนำมาใช้ บางตอนอาจไม่ตรงกับรูปแบบนี้ ขณะบันทึกควรมีพื้นที่ว่างอย่างน้อยสองเท่าของขนาดไฟล์

## ขอบเขตของรุ่นทดลอง

- ตรวจลิงก์บนอุปกรณ์ผ่าน yt-dlp รองรับไฟล์ตรงและสตรีมบางชนิดที่ไม่มี DRM รวมภาพและเสียงแยกด้วย FFmpeg เมื่อจำเป็น
- ต้องใช้ลิงก์คลิปโดยตรง หน้าแรกของเว็บไซต์ เพลย์ลิสต์ ไลฟ์ เนื้อหาที่ต้องเข้าสู่ระบบ และเว็บไซต์ที่จำกัดการเข้าถึงอาจใช้งานไม่ได้ การรองรับขึ้นกับต้นทางและรุ่นของตัวอ่าน
- เล่นตัวอย่างเมื่อมี MP4 แบบตรงที่ WebView เล่นได้ การดาวน์โหลดทำงานครั้งละหนึ่งงาน ใช้พื้นที่ชั่วคราวก่อนคัดลอกไปยังโฟลเดอร์ปลายทาง หากระบบยุติโปรเซสต้องเริ่มใหม่
- การตั้งค่าซ่อนภาพตัวอย่างมีผลเฉพาะหน้าจอแอป ไฟล์ใน Download/MaleMake เป็นไฟล์สาธารณะบนเครื่อง ไม่มีการเข้ารหัส
- ไม่มีเซิร์ฟเวอร์กลางของแอป เว็บไซต์และผู้ให้บริการสื่อจะได้รับคำขอจากอุปกรณ์โดยตรง ไม่มีการส่งคุกกี้จากเบราว์เซอร์เข้าตัวอ่าน

## Build

Use JDK 17, Android SDK platform 35 and Build Tools 35.0.0. The wrapper downloads Gradle 8.11.1. The first build needs network access to Google Maven, Maven Central and the pinned yt-dlp release on GitHub. The build verifies the engine's SHA-256 before packaging it.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Debug builds are for testing. APKs signed by different debug keys cannot update one another in place. CI uploads the APK as a workflow artifact, not a production release.

## Components

- [youtubedl-android](https://github.com/yausername/youtubedl-android) library and FFmpeg runtime 0.18.1 (GPL-3.0)
- [yt-dlp](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.12) standalone Python archive, including its bundled dependencies
- [FFmpeg](https://ffmpeg.org/legal.html) for supported stream merges

Review component licenses and corresponding source obligations before redistribution.

CI also checks the share-to-download flow on a clean Android 13 emulator. The smoke test needs network access to MDN and verifies the saved CC0 clip against a known SHA-256 digest. If the sample changes, inspect it before updating the expected digest.
