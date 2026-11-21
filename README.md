# SAHAYA Android — checkpoint 0.2.0-test (desain v3)

Unduh APK uji: https://sahaya-test-download.vercel.app/

Android 8.0+ (minSdk 26), debug signed, `id.sahaya.app.test`, JDK 17, SDK 36, Gradle 8.13. Dengan `JAVA_HOME` dan `ANDROID_HOME` menunjuk ke instalasi yang sesuai, jalankan dari folder ini:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Build v3 berisi splash beranimasi, onboarding delapan langkah, lima tab, profil/jadwal lokal, filter contoh tempat rehat, dan strip kabar contoh yang bisa disembunyikan. Kontrol sesi/rehat manual telah dihapus. Data cuaca, AQI, BBM, riwayat, kabar, dan titik peta bersifat ilustratif.

Build emulator API 36 diuji pada lebar 320 dp (font 120%), 390 dp, dan 600 dp. Belum diuji pada HP fisik. Build tidak meminta izin lokasi atau jaringan. Riwayat versi 0.1.0 tidak ditampilkan sebagai hasil pencatatan baru.

Bukan MVP atau rilis toko: Maps tertanam, deteksi otomatis, dua notifikasi, feed dan komunitas belum tersedia. Hosting hanya untuk file uji; layanan cloud aplikasi dan billing Maps tidak diaktifkan.
