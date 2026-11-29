![Logo SAHAYA](docs/images/sahaya-logo.jpeg)

# SAHAYA

SAHAYA adalah aplikasi Android pendamping pengemudi ojek online yang membantu mereka memahami beban berkendara, menentukan kapan perlu rehat, dan menemukan tempat untuk beristirahat. Tim Cijadang mengembangkan aplikasi ini dengan Kota Bogor sebagai wilayah pilot.

[Unduh APK SAHAYA di Vercel](https://sahaya-test-download.vercel.app/) · Android 8.0 atau lebih baru

## Masalah yang ingin diselesaikan

Jam kerja pengemudi ojol bisa berubah sepanjang hari. Setelah beberapa jam di jalan, pengemudi perlu memutuskan kapan akan menepi dan di mana bisa beristirahat. Kondisi cuaca, akses ke air minum, fasilitas tempat singgah, dan waktu tidur ikut memengaruhi keputusan itu. SAHAYA menyatukan informasi tersebut agar pengemudi bisa meninjaunya sebelum berangkat atau setelah menepi.

| Kebutuhan pengemudi | Cara SAHAYA membantu |
| --- | --- |
| Menyiapkan shift | Tab **Kondisi** menampilkan cuaca, kualitas udara, dan harga BBM. Pengingat sebelum shift menyarankan persiapan, seperti membawa jas hujan saat diperkirakan hujan. |
| Memahami beban perjalanan | **Skor Lelah** menjelaskan faktor yang berkontribusi pada estimasi beban. Tab **Kinerja** menampilkan jejak GPS, durasi berkendara, dan perkiraan jarak. |
| Merencanakan pemulihan | **Ringkasan Hari Ini** menampilkan saran waktu mulai dan durasi tidur, target minum, serta saran waktu mulai kerja berikutnya sesuai data yang tersedia. |
| Mengambil jeda | SAHAYA memberi pengingat rehat dan menampilkan pilihan tempat singgah berdasarkan jarak atau harga jika tersedia. Pengemudi bisa membuka petunjuk jalan, mengonfirmasi rehat, dan menambahkan tempat ke peta lokal. |

## Arsitektur

Repositori ini memuat aplikasi Android native berbasis **Kotlin, Jetpack Compose, dan Material 3**. Aturan pencatatan perjalanan, perhitungan skor, dan deteksi berhenti ditempatkan di modul Kotlin yang dapat diuji tanpa membuka layar aplikasi. Android menangani izin, lokasi, penjadwalan, dan notifikasi. **Room** menyimpan perjalanan, catatan rehat, dan snapshot skor di perangkat, sedangkan **SharedPreferences** menyimpan profil dan pengaturan.

```mermaid
flowchart LR
    GPS["Lokasi Android"] --> Tracking["DriveTracking<br/>Validasi GPS, rumah, dan gerak"]
    Tracking --> Room["Room<br/>Perjalanan, rehat, dan snapshot"]
    Tracking --> Reminders["Pengingat jeda<br/>dan konfirmasi rehat"]
    Reminders --> UI["Jetpack Compose<br/>Beranda, Kondisi, Kinerja, Maps, Pengaturan"]
    Room --> UI
    Room --> Live["FatigueLiveUi<br/>Menyiapkan data"]
    Sleep["Health Connect<br/>atau catatan tidur manual"] --> Live
    Weather["BMKG dan Open-Meteo"] --> Live
    Weather --> UI
    Live --> Engine["FatigueScore<br/>Indeks 0–100"]
    Engine --> UI
    Engine -->|"Skor di atas 90 dan kontak aktif"| Email["EmergencyContact<br/>Endpoint email Vercel"]
    Places["Google Places dan tempat lokal"] --> UI
```

### Sumber data dan penyimpanan

- **Perjalanan.** Foreground service menerima lokasi Android setelah pengemudi memberi izin dan mengaktifkan pencatatan. Aplikasi menyaring sampel berdasarkan usia, akurasi, dan kewajaran perpindahan. Pembatasan area rumah bersifat opsional. Penyaring area diam mengurangi titik palsu akibat GPS bergeser saat motor berhenti.
- **Tidur dan cuaca.** Health Connect dipakai setelah pengguna memberi izin baca catatan tidur. Pengemudi juga bisa mencatat tidur secara manual. Data cuaca berasal dari BMKG dan Open-Meteo. Informasi kualitas udara berasal dari Open-Meteo dan harga BBM Jawa Barat ditampilkan dari HargaBensin.id.
- **Peta dan tempat rehat.** Build Google memakai Google Maps dan Google Places. Tempat yang ditambahkan pengemudi tersimpan di perangkat dan tampil sebagai pin. Akun bersifat opsional untuk penggunaan dasar. Verifikasi komunitas berbasis Firestore disiapkan untuk varian pilot tersendiri.

## Flowchart pencatatan dan rehat

SAHAYA membedakan **durasi aktif yang tercatat** dari **durasi berkendara**. Durasi aktif bertambah dari interval lokasi berkelanjutan yang lolos aturan pencatatan. Durasi berkendara memakai bagian interval yang terdeteksi bergerak. Pengingat tiga jam mengikuti penghitung durasi aktif, sedangkan pencatatan rehat memerlukan konfirmasi pengemudi.

```mermaid
flowchart TD
    Start["Pengemudi mengaktifkan pencatatan dan memberi izin lokasi"] --> Fix["Foreground service menerima sampel GPS"]
    Fix --> Filter{"Sampel memenuhi aturan lokasi,<br/>area rumah, dan area diam?"}
    Filter -->|"Belum"| Wait["Tunggu sampel berikutnya"]
    Wait --> Fix
    Filter -->|"Ya"| Capture["Perbarui durasi dan simpan titik rute<br/>sesuai aturan pencatatan"]
    Capture --> Active{"Durasi aktif mencapai 3 jam<br/>dan pengingat belum dikirim?"}
    Active -->|"Ya"| Prompt["Tampilkan pengingat dan saran tempat rehat<br/>jika tersedia"]
    Active -->|"Belum"| Wait
    Capture --> Stop{"Setelah bergerak, berhenti 10 menit<br/>dengan pencatatan yang memenuhi syarat?"}
    Stop -->|"Belum"| Wait
    Stop -->|"Ya"| Ask["Tanyakan apakah pengemudi sedang beristirahat"]
    Ask -->|"Ya, Sedang Istirahat"| Rest["Catat rehat dan tawarkan Tambah Tempat<br/>bila tidak dekat tempat yang dikenal"]
    Ask -->|"Tidak, Tetap Aktif"| Wait
```

Kedua pemeriksaan pada diagram berjalan terpisah. Pengemudi dapat menerima ajakan konfirmasi rehat meski durasi aktifnya belum mencapai tiga jam.

## Cara Skor Lelah bekerja

[Fungsi `fatigueScore`](app/src/main/java/id/sahaya/app/FatigueScore.kt) mengolah enam komponen: tidur dalam 24 jam terakhir, utang tidur kumulatif, lama terjaga, jam rawan, beban berkendara, dan perkiraan paparan panas. Rehat terkonfirmasi mengurangi beban berkendara terkini. Panel **Cara skor dihitung** menjelaskan faktor-faktor tersebut. Ketika masukan belum memadai, aplikasi menampilkan keadaan data belum lengkap.

Skor merupakan estimasi untuk membantu pengemudi mempertimbangkan jeda dan merencanakan pemulihan. Bobot dan ambang perhitungan merupakan parameter prototipe. Jika skor yang dievaluasi di aplikasi **di atas 90** dan **Email Orang Tercinta** aktif, SAHAYA menampilkan peringatan dan mencoba mengirim email ke kontak pilihan.

## Peta kode

Kode aplikasi berada di [`app/src/main/java/id/sahaya/app/`](app/src/main/java/id/sahaya/app/).

| Bagian | Mulai dari | Tanggung jawab |
| --- | --- | --- |
| Navigasi dan pengaturan awal | [`MainActivity.kt`](app/src/main/java/id/sahaya/app/MainActivity.kt), [`RedesignedOnboarding.kt`](app/src/main/java/id/sahaya/app/RedesignedOnboarding.kt) | Layar utama, lima tab, profil, izin awal, dan konfigurasi kontak. |
| Sesi dan jejak GPS | [`DriveTracking.kt`](app/src/main/java/id/sahaya/app/DriveTracking.kt), [`HomeTrackingPolicy.kt`](app/src/main/java/id/sahaya/app/HomeTrackingPolicy.kt), [`TripCapturePolicy.kt`](app/src/main/java/id/sahaya/app/TripCapturePolicy.kt) | Foreground service, penyaringan sampel, penentuan gerak, dan akumulasi durasi. |
| Penyimpanan dan Kinerja | [`TripDatabase.kt`](app/src/main/java/id/sahaya/app/TripDatabase.kt), [`TripHistory.kt`](app/src/main/java/id/sahaya/app/TripHistory.kt) | Skema Room dan tampilan peta, metrik perjalanan, serta pengelolaan riwayat. |
| Skor, tidur, dan ringkasan | [`FatigueLiveUi.kt`](app/src/main/java/id/sahaya/app/FatigueLiveUi.kt), [`FatigueSleepAccess.kt`](app/src/main/java/id/sahaya/app/FatigueSleepAccess.kt), [`FatigueScore.kt`](app/src/main/java/id/sahaya/app/FatigueScore.kt), [`FatigueUi.kt`](app/src/main/java/id/sahaya/app/FatigueUi.kt) | Penggabungan masukan, perhitungan skor, akses catatan tidur, serta penjelasan skor dan saran harian. |
| Kondisi dan pengingat shift | [`BogorConditions.kt`](app/src/main/java/id/sahaya/app/BogorConditions.kt), [`WeatherRepository.kt`](app/src/main/java/id/sahaya/app/WeatherRepository.kt), [`ScheduleReminder.kt`](app/src/main/java/id/sahaya/app/ScheduleReminder.kt) | Informasi lingkungan, pembaruan cuaca, dan jadwal notifikasi persiapan. |
| Pengingat dan konfirmasi rehat | [`StopWindow.kt`](app/src/main/java/id/sahaya/app/StopWindow.kt), [`ReminderEvents.kt`](app/src/main/java/id/sahaya/app/ReminderEvents.kt), [`RestSheet.kt`](app/src/main/java/id/sahaya/app/RestSheet.kt) | Deteksi berhenti, pengingat durasi, pilihan tempat rehat, dan konfirmasi pengemudi. |
| Peta dan Tambah Tempat | [`SahayaGoogleMap.kt`](app/src/main/java/id/sahaya/app/SahayaGoogleMap.kt), [`GoogleNearbyPlaces.kt`](app/src/main/java/id/sahaya/app/GoogleNearbyPlaces.kt), [`PlaceContribution.kt`](app/src/main/java/id/sahaya/app/PlaceContribution.kt), [`PlaceExtras.kt`](app/src/main/java/id/sahaya/app/PlaceExtras.kt) | Peta, pencarian tempat dekat, dan penyimpanan pin tambahan di perangkat. |
| Email Orang Tercinta | [`EmergencyContact.kt`](app/src/main/java/id/sahaya/app/EmergencyContact.kt) | Konfigurasi kontak pilihan dan integrasi endpoint email. |

## Build dan pengujian lokal

Siapkan **JDK 17** dan **Android SDK 36**, lalu jalankan dari root repositori.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug
```

APK debug tersedia di `app/build/outputs/apk/debug/`. Build default dapat dibuat tanpa key Google. Untuk mencoba Maps dan Places pada build lokal, gunakan key Android yang dibatasi di `local.properties` sebagai `MAPS_API_KEY`. Setelah itu, jalankan perintah berikut.

```sh
./gradlew :app:assembleDebug -PSAHAYA_USE_LOCAL_MAPS_KEY=true -PSAHAYA_PLACES_ENABLED=true
```

[Unit test](app/src/test/java/id/sahaya/app/) mencakup perhitungan skor, penyaringan GPS, pendeteksian berhenti, dan pemeringkatan tempat. [Tes instrumentasi](app/src/androidTest/) tersedia untuk alur yang membutuhkan runtime Android.
