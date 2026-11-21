# SAHAYA Android — checkpoint 0.2.0-test (desain v3)

Unduh APK uji: https://sahaya-test-download.vercel.app/

Android 8.0+ (minSdk 26), debug signed, `id.sahaya.app.test`, JDK 17, SDK 36, Gradle 8.13. Dengan `JAVA_HOME` dan `ANDROID_HOME` menunjuk ke instalasi yang sesuai, jalankan dari folder ini:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Build lokal ini berisi profil/jadwal tersimpan, peta GPS, daftar tempat, prakiraan cuaca, PM2.5, harga BBM, pencatatan perjalanan, dan pengingat jadwal. Tautan unduhan publik di atas masih menunjuk checkpoint sebelumnya.

Pencatatan perjalanan diaktifkan dari tab **Kinerja** setelah izin GPS presisi dan notifikasi diberikan. Android menjalankan layanan lokasi dengan notifikasi aktif, sehingga penghitungan dapat berlanjut saat aplikasi masuk latar belakang. Durasi yang disimpan adalah perkiraan waktu bergerak pada jadwal kerja, tanpa menyimpan koordinat maupun rute. Layanan bisa dihentikan dari aplikasi atau notifikasi, dan perlu diaktifkan kembali bila dihentikan sistem. Hasil belum dikalibrasi di HP fisik.

Aktifkan **Pengingat jadwal kerja** di Pengaturan. Pengingat memakai jam dan hari dari profil. Android dapat menunda pengiriman untuk menghemat baterai.

## Peta interaktif Kota Bogor

Tab Maps menggunakan MapLibre Native Android 13.7.1 dan style Liberty dari OpenFreeMap (`https://tiles.openfreemap.org/styles/liberty`). Tidak memerlukan API key atau akun billing Google Maps. Peta berawal di pusat Kota Bogor, dapat digeser/diperbesar, dan memiliki tombol kembali ke Kota Bogor, status memuat, serta tombol coba lagi jika gagal. Atribusi bawaan peta tetap ditampilkan.

Build memerlukan akses internet dan status jaringan untuk mengambil style, tile, dan font peta. Tombol **Lokasi saya** meminta izin lokasi saat digunakan (presisi atau perkiraan sesuai pilihan pengguna). Setelah menerima posisi, peta menampilkan ikon pengendara dan lingkaran akurasi; Beranda dan Maps berbagi lokasi yang sama dan memusatkan peta pada driver. Pembacaan untuk peta berhenti saat kedua layar ditutup atau aplikasi masuk latar belakang. Koordinat tidak disimpan oleh Sahaya. Permintaan peta dasar tetap dikirim ke OpenFreeMap sesuai area yang dilihat. Pin dan daftar tempat makan serta toko memakai data Kota Bogor yang dibundel di aplikasi. Layanan publik OpenFreeMap tidak memberikan SLA.

**Tempat terdekat.** Pilih **Tempat makan**, **Toko**, atau **Toilet**. Sahaya menggunakan posisi driver jika tersedia, atau pusat Kota Bogor jika belum tersedia. Daftar memuat maksimal 10 hasil dalam 2 km dan memperluas radius ke 5 km saat daftar kosong. Jarak dihitung berdasarkan garis lurus. Ketuk pin atau daftar untuk melihat detail dan membuka pencarian ulasan di Google Maps. Daftar tetap dapat digunakan ketika peta dasar gagal dimuat. Detail toilet menyediakan **Petunjuk jalan** berdasarkan koordinat. Bila aplikasi Google Maps tidak terpasang, tautan web OpenStreetMap digunakan. Jika lokasi driver tersedia, koordinat awal disertakan ketika pengguna membuka rute web. Akses, tarif, dan jam buka toilet belum dikonfirmasi.

**Data pilot.** Aset [bogor-places.json](app/src/main/assets/bogor-places.json) berisi 3.131 tempat makan dan toko, serta 54 toilet terpetakan dari OpenStreetMap. Basis data gabungan tersedia di bawah [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Sumbernya [© OpenStreetMap contributors](https://www.openstreetmap.org/copyright) melalui OpenMapTiles/OpenFreeMap dan [Overture Maps Foundation](https://docs.overturemaps.org/attribution/) (rekaman dengan lisensi CDLA Permissive 2.0 dan CC0 1.0). Lihat [audit 30 tempat](BOGOR-PLACES-AUDIT.md).

Untuk membangun ulang aset, siapkan satu direktori berisi `overture.jsonl` (GeoJSONSeq Places rilis `2026-11-18.0`, bbox `106.70,-6.70,106.89,-6.48`), `divisions.jsonl` (GeoJSONSeq Division Area rilis yang sama), `nominatim.json` (GeoJSON poligon relasi OSM `14745927`), dan `tiles/X-Y.pbf` (tile z14 OpenFreeMap snapshot `20261115_080022_pt` yang menyentuh poligon). Jalankan `python scripts/import-bogor-places.py DIREKTORI app/src/main/assets/bogor-places.json` dengan `shapely` dan `mapbox-vector-tile`.

Pemeriksaan manual: buka Maps, geser/cubit peta, kembali ke Kota Bogor, pindah tab dan kembali, latarbelakangkan lalu buka aplikasi, serta coba buka tanpa jaringan dan gunakan Coba lagi setelah jaringan dipulihkan.

Verifikasi integrasi peta: 9 unit test lulus, APK debug berhasil dibuat, lint selesai dengan 0 error (masih ada warning). Emulator API 36 berhasil menampilkan peta Bogor, merespons geser, kembali ke pusat kota, berpindah tab, serta dibuka ulang setelah masuk latar belakang. Kondisi tanpa jaringan menampilkan pesan gagal; setelah Wi-Fi emulator diaktifkan, Coba lagi berhasil memuat peta. Belum diuji pada HP fisik.

## Tes dari VS Code tanpa HP

Buka folder `android` di VS Code, lalu tekan **Ctrl+Shift+B** dan pilih **Android: Jalankan di emulator**. Alternatif terminal:

```sh
bash scripts/run-emulator.sh
```

Perintah ini membuka emulator bila belum ada, menunggu Android siap, melakukan build inkremental, memasang APK ke emulator, dan membuka Sahaya. Setelah mengubah kode, jalankan lagi. Kompilasi tetap diperlukan untuk aplikasi Android native; tidak perlu menyalin APK ke HP. Emulator muncul sebagai jendela Android tersendiri.

Di Linux, emulator dijalankan pada sesi proses terpisah (`setsid`) agar tetap terbuka setelah task selesai. Tutup emulator lewat tombol tutup jendelanya ketika selesai menguji.

Skrip menggunakan `JAVA_HOME`, `ANDROID_HOME`/`ANDROID_SDK_ROOT`, dan `ANDROID_AVD_HOME` jika diatur; pada komputer pengembangan ini tersedia fallback di `~/.local/share/bquote-toolchain`. `SAHAYA_AVD` dapat digunakan untuk memilih AVD. Instalasi hanya ditujukan ke emulator, tidak ke HP fisik.

### Tes Lokasi saya

Di emulator, buka **Maps → Lokasi saya**, lalu izinkan lokasi saat aplikasi digunakan. Melalui **Terminal → Run Task → Android: GPS simulasi Kota Bogor**, kirim posisi contoh ke GPS emulator. Alternatifnya gunakan menu **… → Location** pada emulator untuk mengirim koordinat sendiri. GPS simulasi bukan lokasi fisik laptop atau pengguna. Pada HP, tombol tersebut memakai layanan lokasi perangkat.

Untuk menguji GPS pada emulator AOSP ini, pilih **Precise**. Izin **Approximate** tetap diterima aplikasi, tetapi membutuhkan penyedia lokasi jaringan yang mungkin tidak tersedia pada emulator ini.

Uji juga penolakan izin, izin perkiraan, serta GPS nonaktif; aplikasi tetap harus dapat menampilkan peta dan menjelaskan ketika posisi belum tersedia. Tidak ada izin lokasi latar belakang atau Google Maps API yang digunakan.

Verifikasi lokasi pada emulator API 36: titik posisi Bogor terlihat setelah GPS simulasi dikirim; penolakan izin menyediakan tautan pengaturan; GPS nonaktif dan izin perkiraan tanpa penyedia jaringan menampilkan penjelasan; pembacaan GPS berhenti saat aplikasi masuk latar belakang. Build, 9 unit test, dan lint (0 error) lulus. Lokasi pada HP fisik belum diverifikasi.

### Cuaca dan kualitas udara

Beranda dan Kondisi mengambil [prakiraan cuaca terbuka BMKG](https://data.bmkg.go.id/prakiraan-cuaca/) untuk Kelurahan Paledang, Bogor Tengah (ADM4 `32.71.03.1002`). Aplikasi menampilkan suhu, deskripsi cuaca, dan jadwal prakiraan setiap tiga jam dalam WIB. Tombol **Perbarui data** mengambil ulang prakiraan, bacaan udara, dan harga BBM.
Kartu kualitas udara menampilkan konsentrasi PM2.5 dan status ringkas. Tombol **Panduan** memuat rentang, saran aktivitas dan masker, serta waktu pengukuran yang dipublikasikan [AirMonitor BMKG Cibeureum](https://bmkg.airmon.or.id/index.html). Lokasi pengamatan adalah Cibeureum, Kabupaten Bogor.
Tab Kondisi menampilkan harga per liter dan tanggal pembaruan dari [HargaBensin.id Jawa Barat](https://hargabensin.id/?r=Jawa+Barat). Data PM2.5 dan BBM dibaca dari halaman publik masing-masing sumber. Jika formatnya berubah dan data tidak terbaca, aplikasi menampilkan status tidak tersedia.
