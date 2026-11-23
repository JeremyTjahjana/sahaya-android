# SAHAYA

Aplikasi Android untuk membantu driver ojol di Bogor mencatat kerja dan menemukan tempat rehat. **Build uji 0.4.4 Google:** [unduh APK](https://sahaya-test-download.vercel.app/).

[Dokumentasi Obsidian](https://github.com/JeremyTjahjana/sahaya-docs/tree/main/Obsidian) · Source Android memakai Kotlin/Compose.

Build debug tanpa key: `./gradlew :app:assembleDebug`. Untuk QA Google, gunakan key Android terbatas di `local.properties` (jangan commit), lalu `./gradlew :app:assembleDebug -PSAHAYA_USE_LOCAL_MAPS_KEY=true -PSAHAYA_PLACES_ENABLED=true`.
