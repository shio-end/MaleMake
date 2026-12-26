# MaleMake

## [⬇ ดาวน์โหลด MaleMake 0.1.2 สำหรับ Android (.apk)](https://github.com/shio-end/MaleMake/releases/download/v0.1.2/MaleMake-0.1.2-debug.apk)

[เปิดหน้า Releases](https://github.com/shio-end/MaleMake/releases/tag/v0.1.2) · รุ่นทดลอง · ประมาณ 112 MB

เปิดลิงก์ด้านบนใน Chrome บนโทรศัพท์ กดดาวน์โหลด แล้วแตะไฟล์ **MaleMake-0.1.2-debug.apk** เพื่อติดตั้ง หากเปิดหน้า Releases ให้เลื่อนลงไปที่ **Assets** แล้วเลือกชื่อไฟล์ที่ลงท้ายด้วย **.apk**

**หากใช้รุ่น 0.1.1 จาก GitHub** รุ่น 0.1.2 ใช้ลายเซ็นทดลองคนละชุด จึงติดตั้งทับไม่ได้ ให้สำรองไฟล์สำคัญก่อนถอนแอปเดิมแล้วติดตั้ง APK ใหม่ การถอนแอปจะล้างประวัติและการตั้งค่าในแอป

<img src="assets/girl.png" width="96" alt="MaleMake">

แอป Android ภาษาไทยสำหรับบันทึกวิดีโอที่มีสิทธิ์ดาวน์โหลด รองรับ Android 10 ขึ้นไป บน arm64-v8a และ x86_64

## วิธีใช้

1. คัดลอกลิงก์ HTTPS ของวิดีโอหนึ่งคลิปแล้วกด **วางลิงก์** หรือแชร์ข้อความจากแอปอื่นมาที่ MaleMake
2. เลือกคุณภาพจากรายการที่ตรวจพบ ถ้าแหล่งข้อมูลไม่ระบุความละเอียดจะขึ้นว่า **ต้นฉบับ** ขนาดโดยประมาณมีเครื่องหมาย ≈
3. แตะ **ดาวน์โหลด** แล้วดูความคืบหน้าหรือยกเลิกได้ในแท็บดาวน์โหลด
4. เปิดวิดีโอจากแท็บ **ไฟล์** หรือดู 10 รายการล่าสุดในแท็บ **ล่าสุด**

ลองกับ [วิดีโอ CC0 ของ MDN](https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4)

สำหรับ Aki-H ให้วางลิงก์หน้าตอนที่มีรูปแบบ `https://aki-h.com/watch/<id>/` รุ่น 0.1.1 ตรวจตัวเล่นหลักที่ฝัง Google Drive และแสดงตัวเลือก **ต้นฉบับ** เมื่ออ่านส่วนหัว MP4 สาธารณะได้ ลิงก์โฆษณาและเซิร์ฟเวอร์สำรองจะไม่ถูกนำมาใช้ บางตอนอาจไม่ตรงกับรูปแบบนี้ ขณะบันทึกควรมีพื้นที่ว่างอย่างน้อยสองเท่าของขนาดไฟล์

### FairyAnime

ตั้งแต่ 0.1.2 ให้วางลิงก์หน้าตอนรูปแบบ `https://fairyanime.net/watch/<id>/` แอปจะตรวจตัวเล่นหลักและรายการ HLS ที่ระบุว่าจบแล้ว แสดงชื่อ ความยาว และคุณภาพที่ตรวจพบให้เช็กก่อนดาวน์โหลด ถ้าไม่พบสตรีมหลักที่รองรับ แอปจะแจ้งข้อผิดพลาดโดยไม่เลือกโฆษณา MP4 ในหน้าเว็บ

รองรับเฉพาะโครงสร้างตัวเล่นและเซิร์ฟเวอร์ที่ตรวจสอบได้ในรุ่นนี้ ไม่มีการตัดโฆษณาที่ฝังรวมในเนื้อวิดีโอ สตรีมที่มีการเข้ารหัสหรือยังถ่ายทอดสดอยู่ไม่รองรับ ขนาดไฟล์อาจไม่ทราบล่วงหน้า ควรเผื่อพื้นที่สำหรับไฟล์ชั่วคราวและไฟล์ปลายทาง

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

Debug builds are for testing. APKs signed by different debug keys cannot update one another in place. To publish a test version, run **Publish tested Android APK** on main with the successful **Android APK** run ID. The workflow checks the artifact digest, APK signature and package name before attaching the APK to a prerelease. Update the download links above after publishing a new version.

## Components

- [youtubedl-android](https://github.com/yausername/youtubedl-android) library and FFmpeg runtime 0.18.1 (GPL-3.0)
- [yt-dlp](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.12) standalone Python archive, including its bundled dependencies
- [FFmpeg](https://ffmpeg.org/legal.html) for supported stream merges

Review component licenses and corresponding source obligations before redistribution.

CI also checks the share-to-download flow on a clean Android 13 emulator. The smoke test needs network access to MDN and verifies the saved CC0 clip against a known SHA-256 digest. If the sample changes, inspect it before updating the expected digest.
