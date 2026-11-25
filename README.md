# SAHAYA

Aplikasi Android untuk membantu driver ojol di Bogor mencatat kerja dan menemukan tempat rehat. [Unduh APK uji](https://sahaya-test-download.vercel.app/).

[Dokumentasi Obsidian](https://github.com/JeremyTjahjana/sahaya-docs/tree/main/Obsidian) · Source Android memakai Kotlin/Compose.

Build debug tanpa key: `./gradlew :app:assembleDebug`. Untuk QA Google, gunakan key Android terbatas di `local.properties` (jangan commit), lalu `./gradlew :app:assembleDebug -PSAHAYA_USE_LOCAL_MAPS_KEY=true -PSAHAYA_PLACES_ENABLED=true`.

**0.5.1:** Perbaikan navigasi tab untuk menutup Ringkasan Hari Ini, redesign Pengaturan dengan Mode Developer aktif (simulasi parameter tidur, berkendara, panas, istirahat, dan jam rawan), Rekomendasi tidur malam ini berbasis skor kelelahan, serta penghapusan label "Contoh" dan "Opsional".

**0.5.0:** Redesign visual Beranda, Panel Skor Lelah, Kinerja, Ringkasan Harian, onboarding 5 langkah (Pengaturan Izin & Alamat Rumah dengan deteksi keluar radius 100 m), serta perhitungan durasi berkendara terpisah dari durasi aktif. Contoh Skor Lelah Hari 1 publik diberi label `Contoh`. Mode Dev QA hanya tersedia pada build privat `-PSAHAYA_FATIGUE_QA=true`.

**0.4.9:** Skor Lelah eksperimental di Beranda, ringkasan di Kinerja, dan izin baca tidur opsional lewat Health Connect. Skor tidak muncul bila data tidak cukup dan bukan penilaian aman berkendara. Build privat untuk uji formulir cuaca per jam dan pin Google Maps: `./gradlew :app:assembleDebug -PSAHAYA_FATIGUE_QA=true -PSAHAYA_USE_LOCAL_MAPS_KEY=true`. Jangan bagikan build privat ini melalui halaman APK publik.

**0.4.8:** masuk dengan Google atau email, daftar, reset kata sandi, dan kelola akun di Pengaturan. Login opsional; verifikasi komunitas Firestore tetap nonaktif di APK publik.

Build Auth memerlukan `-PSAHAYA_AUTH_ENABLED=true` dan `app/google-services.json` lokal yang sesuai. Pisahkan dari varian pilot `-PSAHAYA_PILOT_ONLINE=true`. Untuk tes Auth emulator lokal, gunakan `-PSAHAYA_AUTH_EMULATOR_QA=true` tanpa flag Auth live; jalankan `AccountAuthTest` dengan argumen instrumentasi `-e authEmulator true`.

Uji rules: `npm ci --prefix services/firestore`, lalu `FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 npm test --prefix services/firestore` dengan emulator Firestore lokal terpisah.
