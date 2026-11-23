# SAHAYA

Aplikasi Android untuk membantu driver ojol di Bogor mencatat kerja dan menemukan tempat rehat. **Build uji 0.4.5 Google:** [unduh APK](https://sahaya-test-download.vercel.app/).

[Dokumentasi Obsidian](https://github.com/JeremyTjahjana/sahaya-docs/tree/main/Obsidian) · Source Android memakai Kotlin/Compose.

Build debug tanpa key: `./gradlew :app:assembleDebug`. Untuk QA Google, gunakan key Android terbatas di `local.properties` (jangan commit), lalu `./gradlew :app:assembleDebug -PSAHAYA_USE_LOCAL_MAPS_KEY=true -PSAHAYA_PLACES_ENABLED=true`.

## 0.4.5 — build uji

- Peta mengikuti GPS, pencarian Places diperbarui setelah >1 km (maks. 50 upaya/jam per instalasi), dan kartu memakai foto asli bila tersedia.
- Pencatatan otomatis pakai satu switch. PM2.5 memakai Open-Meteo/CAMS; cuaca tetap BMKG.
- Tes di HP: **Pengaturan → Mode Dev → Kinerja**, coba joystick dan notifikasi minum, jas hujan, atau istirahat.

Build 0.4.5 diuji di emulator dan tersedia di halaman unduhan. Uji perjalanan dan pengingat terjadwal pada HP fisik belum dilakukan.
