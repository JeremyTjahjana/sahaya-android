# SAHAYA

Aplikasi Android untuk membantu driver ojol di Bogor mencatat kerja dan menemukan tempat rehat. [Unduh APK uji](https://sahaya-test-download.vercel.app/).

[Dokumentasi Obsidian](https://github.com/JeremyTjahjana/sahaya-docs/tree/main/Obsidian) · Source Android memakai Kotlin/Compose.

Build debug tanpa key: `./gradlew :app:assembleDebug`. Untuk QA Google, gunakan key Android terbatas di `local.properties` (jangan commit), lalu `./gradlew :app:assembleDebug -PSAHAYA_USE_LOCAL_MAPS_KEY=true -PSAHAYA_PLACES_ENABLED=true`.

**0.4.7:** tambah tempat dari Maps atau ajakan setelah berhenti 5 menit, simpan draf di HP, pengingat dengan emoji dan variasi teks, serta latar header Kinerja yang seragam. Login Google dan verifikasi Firestore disiapkan untuk pilot tertutup; tidak aktif di APK publik.

Varian pilot privat memerlukan `-PSAHAYA_PILOT_ONLINE=true` dan konfigurasi `app/google-services.json` yang cocok. Jangan aktifkan pilot sebelum akses cloud dan login nyata diverifikasi.

Uji rules: `npm ci --prefix services/firestore`, lalu `FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 npm test --prefix services/firestore` dengan emulator Firestore lokal terpisah.
