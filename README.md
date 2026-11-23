# SAHAYA

Aplikasi Android untuk membantu driver ojol di Bogor mencatat kerja dan menemukan tempat rehat. **Build uji 0.4.6 Google:** [unduh APK](https://sahaya-test-download.vercel.app/).

[Dokumentasi Obsidian](https://github.com/JeremyTjahjana/sahaya-docs/tree/main/Obsidian) · Source Android memakai Kotlin/Compose.

Build debug tanpa key: `./gradlew :app:assembleDebug`. Untuk QA Google, gunakan key Android terbatas di `local.properties` (jangan commit), lalu `./gradlew :app:assembleDebug -PSAHAYA_USE_LOCAL_MAPS_KEY=true -PSAHAYA_PLACES_ENABLED=true`.

## 0.4.6 — build uji

- Kartu tempat memprioritaskan foto asli dengan kredit; ilustrasi tampil selama loading atau saat foto tidak tersedia.
- Tarik turun di bagian teratas Beranda, Kondisi, atau daftar Maps untuk memperbarui data. Ikon panah di bawah tabel hanya memperbarui BBM.
- Kondisi menampilkan cuaca tanpa lokasi/jam berulang, serta PM2.5 dengan kategori dan panduan terpisah.

APK 0.4.6 tersedia di halaman unduhan dan identik dengan build yang diuji di emulator. Prakiraan BMKG belum tampil pada sesi uji tersebut; belum diuji di HP fisik.
