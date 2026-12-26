# MaleMake

## [⬇ ดาวน์โหลด MaleMake 0.2.2 สำหรับ Android (.apk)](https://github.com/shio-end/MaleMake/releases/download/v0.2.2/MaleMake-0.2.2.apk)

[เปิดหน้า Releases](https://github.com/shio-end/MaleMake/releases/tag/v0.2.2) · Android 10 ขึ้นไป · arm64-v8a และ x86_64 · ประมาณ 109 MiB

เปิดลิงก์ใน Chrome บนโทรศัพท์ แล้วแตะไฟล์ **MaleMake-0.2.2.apk** เพื่อติดตั้ง หากเปิดหน้า Releases ให้เลื่อนลงไปที่ **Assets** แล้วเลือกไฟล์ที่ลงท้ายด้วย **.apk**

**หากใช้รุ่น 0.2.0 หรือ 0.2.1** ให้ไปที่ **ตั้งค่า → อัปเดตแอป → ตรวจสอบตอนนี้** หรือดาวน์โหลด APK ด้านบนเพื่อติดตั้งทับได้เลย

**หากใช้รุ่น 0.1.x** ให้สำรองไฟล์สำคัญก่อนถอนแอปเดิมแล้วติดตั้งเวอร์ชันนี้ ลายเซ็นรุ่นเก่าต่างกันจึงติดตั้งทับไม่ได้ การถอนแอปจะล้างการตั้งค่าและอาจทำให้แอปใหม่ไม่มีสิทธิ์เห็นไฟล์เก่า ลองเปิดจากแอปจัดการไฟล์ใน Download/MaleMake ได้

<img src="assets/home.png" width="310" alt="หน้าแรก MaleMake ธีมเอบิจัง">

## อ่านซับที่ฝังในภาพ

ในแท็บ **ไฟล์** แตะ **ขยายซับ** ข้างชื่อคลิปเพื่อเปิดตัวเล่นในแอป ใช้กับไฟล์ที่บันทึกไว้แล้วได้เลย แตะชื่อคลิปเมื่อต้องการเปิดด้วยแอปภายนอกตามปกติ

1. แตะหรือลากบนวิดีโอตรงกลางข้อความที่ต้องการอ่าน กรอบสีทองแสดงบริเวณที่นำไปขยายด้านล่าง
2. ใช้ปุ่ม **−** และ **+** เลือกขนาด 2–5 เท่า หากข้อความยาวเกินกรอบให้ลดระดับลง
3. **รีเซ็ต** จะคืนกรอบไปทางซ้ายบนที่ 3 เท่า ปุ่ม **−10** และ **+10** ใช้เลื่อนย้อนหรือข้าม 10 วินาที

โหมดนี้ขยายส่วนหนึ่งของภาพขณะเล่นบนอุปกรณ์ โดยไม่เขียนทับไฟล์เดิม หากต้นทางฝังตัวอักษรทับกันหรือใช้ฟอนต์ผิดอยู่แล้ว การขยายภาพไม่สามารถแยกหรือจัดเรียงตัวอักษรใหม่ได้ ตัวเล่นใช้ตัวถอดรหัสของ Android จึงอาจเปิดได้เฉพาะบางรูปแบบ

## การดาวน์โหลดแบบขนาน

- เปิด **ตั้งค่า → โหลดพร้อมกัน** แล้วเลือก 1, สูงสุด 4 หรือสูงสุด 8 ส่วน ค่าเริ่มต้นคือสูงสุด 8 ส่วน มีผลกับงานถัดไป
- สำหรับ MP4 แบบไฟล์เดียว แอปจะตรวจการรองรับ HTTP Range และตัวระบุรุ่นของไฟล์ก่อน จำนวนส่วนพร้อมกันขึ้นกับขนาดไฟล์ โดยใช้ได้สูงสุด 8 ส่วนตั้งแต่ 64 MiB ขึ้นไป หากยืนยันช่วงข้อมูลไม่ได้ แอปจะทิ้งไฟล์ชั่วคราวแล้วกลับไปใช้ yt-dlp
- สำหรับ HLS และ DASH ที่ yt-dlp รองรับ แอปจะขอหลายส่วนพร้อมกันแล้วประกอบตามลำดับ หากเว็บช้าลงเมื่อเปิดหลายส่วนให้ลองลดเป็น 4 หรือ 1 ส่วน ความเร็วขึ้นกับเว็บ เส้นทางเครือข่าย และอุปกรณ์ที่บันทึกไฟล์

## ธีมและการอัปเดต

- เอบิจังลายเส้นดินสอสีกะพริบตาและยิ้มได้ ผมกับหนวดกุ้งพลิ้วไปตามลม ปิดการเคลื่อนไหวทั้งตัวละครและฉากทะเลได้ใน **ตั้งค่า → พื้นหลังเคลื่อนไหว**
- แอปตรวจรุ่นล่าสุดจาก GitHub Releases เมื่อเปิดแอป โดยใช้ผลเดิมได้ 6 ชั่วโมง และตั้งเวลาตรวจทุก 12 ชั่วโมงเมื่อเชื่อมต่อเครือข่าย Android อาจเลื่อนงานเบื้องหลังเพื่อประหยัดแบตเตอรี่
- ที่ **ตั้งค่า → อัปเดตแอป** ปิดการตรวจอัตโนมัติหรือแตะ **ตรวจสอบตอนนี้** ได้เสมอ หากมีรุ่นใหม่ให้แตะ **ดาวน์โหลดอัปเดต** แอปตรวจขนาดไฟล์ SHA-256 ชื่อแพ็กเกจ รุ่น และลายเซ็นก่อนเปิดตัวติดตั้ง ยืนยันการติดตั้งใน Android จึงจะอัปเดตสำเร็จ
- เปิดสิทธิ์การแจ้งเตือนเพื่อดูความเร็วและความคืบหน้าระหว่างดาวน์โหลด รวมถึงการเตือนเมื่อมีรุ่นใหม่ ถ้าไม่ทราบขนาดไฟล์ แอปจะแสดงเปอร์เซ็นต์เมื่อประเมินได้ งานที่แยกภาพและเสียงจะแบ่งความคืบหน้าเป็นสองช่วงเท่ากัน

## วิธีใช้

1. คัดลอกลิงก์ HTTPS ของวิดีโอหนึ่งคลิปแล้วกด **วางลิงก์และตรวจสอบ** หรือแชร์ข้อความจากแอปอื่นมาที่ MaleMake
2. เลือกคุณภาพจากรายการที่ตรวจพบ ถ้าแหล่งข้อมูลไม่ระบุความละเอียดจะขึ้นว่า **ต้นฉบับ** ขนาดโดยประมาณมีเครื่องหมาย ≈
3. แตะ **ดาวน์โหลด** แล้วดูความคืบหน้าหรือยกเลิกได้ในแท็บดาวน์โหลด
4. เปิดวิดีโอจากแท็บ **ไฟล์** หรือดู 3 รายการล่าสุดบนหน้าแรก โฟลเดอร์ **Download/MalaMake** จะถูกสร้างเมื่อบันทึกไฟล์แรก

ลองกับ [วิดีโอ CC0 ของ MDN](https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4)

สำหรับ Aki-H ให้วางลิงก์หน้าตอนที่มีรูปแบบ `https://aki-h.com/watch/<id>/` รุ่น 0.1.1 ตรวจตัวเล่นหลักที่ฝัง Google Drive และแสดงตัวเลือก **ต้นฉบับ** เมื่ออ่านส่วนหัว MP4 สาธารณะได้ ลิงก์โฆษณาและเซิร์ฟเวอร์สำรองจะไม่ถูกนำมาใช้ บางตอนอาจไม่ตรงกับรูปแบบนี้ ขณะบันทึกควรมีพื้นที่ว่างอย่างน้อยสองเท่าของขนาดไฟล์

### FairyAnime

ตั้งแต่ 0.1.2 ให้วางลิงก์หน้าตอนรูปแบบ `https://fairyanime.net/watch/<id>/` แอปจะตรวจตัวเล่นหลักและรายการ HLS ที่ระบุว่าจบแล้ว แสดงชื่อ ความยาว และคุณภาพที่ตรวจพบให้เช็กก่อนดาวน์โหลด ถ้าไม่พบสตรีมหลักที่รองรับ แอปจะแจ้งข้อผิดพลาดโดยไม่เลือกโฆษณา MP4 ในหน้าเว็บ

รองรับเฉพาะโครงสร้างตัวเล่นและเซิร์ฟเวอร์ที่ตรวจสอบได้ในรุ่นนี้ ไม่มีการตัดโฆษณาที่ฝังรวมในเนื้อวิดีโอ สตรีมที่มีการเข้ารหัสหรือยังถ่ายทอดสดอยู่ไม่รองรับ ขนาดไฟล์อาจไม่ทราบล่วงหน้า ควรเผื่อพื้นที่สำหรับไฟล์ชั่วคราวและไฟล์ปลายทาง

## ขอบเขตการใช้งาน

- ตรวจลิงก์บนอุปกรณ์ผ่าน yt-dlp รองรับไฟล์ตรงและสตรีมบางชนิดที่ไม่มี DRM รวมภาพและเสียงแยกด้วย FFmpeg เมื่อจำเป็น
- ต้องใช้ลิงก์คลิปโดยตรง หน้าแรกของเว็บไซต์ เพลย์ลิสต์ ไลฟ์ เนื้อหาที่ต้องเข้าสู่ระบบ และเว็บไซต์ที่จำกัดการเข้าถึงอาจใช้งานไม่ได้ การรองรับขึ้นกับต้นทางและรุ่นของตัวอ่าน
- เล่นตัวอย่างเมื่อมี MP4 แบบตรงที่ WebView เล่นได้ การดาวน์โหลดทำงานครั้งละหนึ่งงาน ใช้พื้นที่ชั่วคราวก่อนคัดลอกไปยังโฟลเดอร์ปลายทาง หากระบบยุติโปรเซสต้องเริ่มใหม่
- การตั้งค่าซ่อนภาพตัวอย่างมีผลเฉพาะหน้าจอแอป ไฟล์ใน Download/MalaMake เป็นไฟล์สาธารณะบนเครื่อง ไม่มีการเข้ารหัส
- ไม่มีเซิร์ฟเวอร์กลางของแอป เว็บไซต์และผู้ให้บริการสื่อจะได้รับคำขอจากอุปกรณ์โดยตรง ไม่มีการส่งคุกกี้จากเบราว์เซอร์เข้าตัวอ่าน

## Build

Use JDK 17, Android SDK platform 35 and Build Tools 35.0.0. The wrapper downloads Gradle 8.11.1. The first build needs network access to Google Maven, Maven Central and the pinned yt-dlp release on GitHub. The build verifies the engine's SHA-256 before packaging it.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Publishing an update

Increase both versionCode and versionName, then wait for **Android APK** on main. The emulator installs the release build with a temporary test key. Download the **MaleMake-release** artifact ZIP for the successful commit and check out that exact commit before signing. Use Python 3.11+, apksigcopier 1.1.1, GitHub CLI and Android Build Tools 35.0.0 on PATH. Keep the original private signing directory (release.p12 and password) outside Git and back it up securely.

```sh
python3 tools/sign_release.py "$RUN_ID" "$ARCHIVE" "$KEY_DIRECTORY" signed.apk > inputs.json
gh workflow run publish-apk.yml --ref main --json < inputs.json
```

The workflow receives the public APK signature, offset and SHA-256. It verifies the artifact, reassembles the APK, verifies the signer and exact signed bytes, and publishes a stable release. Update the download links above after publication. The app looks for MaleMake-X.Y.Z.apk at the vX.Y.Z tag in the latest stable release.

## Components

- Anuphan and Fredoka fonts (SIL Open Font License, bundled in app/src/main/assets)

- [youtubedl-android](https://github.com/yausername/youtubedl-android) library and FFmpeg runtime 0.18.1 (GPL-3.0)
- [yt-dlp](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.12) standalone Python archive, including its bundled dependencies
- [FFmpeg](https://ffmpeg.org/legal.html) for supported stream merges

Review component licenses and corresponding source obligations before redistribution.

CI also checks the share-to-download flow on a clean Android 13 emulator. The smoke test needs network access to MDN and verifies the saved CC0 clip against a known SHA-256 digest. If the sample changes, inspect it before updating the expected digest.
