# Stack dan Data

[[00 SAHAYA|Beranda]] · [[02 Alur dan UX|Perilaku]] · [[04 Rencana Kerja|Gerbang pelaksanaan]]

## Baseline teknis
Rekomendasi asisten atas delegasi pengguna, digunakan sebagai acuan rencana; belum ada kode atau proyek cloud dibuat.

| Lapisan | Pilihan dan tanggung jawab |
|---|---|
| Android | **Kotlin + Jetpack Compose + Material 3**; satu aplikasi, tanpa microservice |
| Peta wajib | **Google Maps SDK for Android + Maps Compose** untuk peta, marker dan panel UI.[1] |
| Sesi | Foreground service lokasi, Fused Location Provider dan Activity Recognition; uji hasil saat naik motor, jangan samakan label kendaraan dengan kerja |
| Lokal | Room untuk sesi/antrean, DataStore untuk preferensi; statistik pribadi dihitung di perangkat |
| Sinkron | WorkManager untuk pekerjaan tertunda/antrean, bukan pelacakan lokasi kontinu.[10] |
| Komunitas | Firestore + Firebase Authentication + Security Rules; jelajah tanpa login, login Google saat kontribusi sebagai baseline |
| Data eksternal | Adapter per sumber + cache bertimestamp; tidak mencampur data komunitas dengan konten berlisensi Google |

Dipilih karena Android-first dan fitur platform menjadi inti. Flutter/React Native tidak masuk dokumentasi implementasi aktif; perubahan stack harus keputusan eksplisit. Versi SDK/dependensi dikunci saat pelaksanaan, bukan ditebak dari contoh lama.

## Izin dan batas Android
Mulai pemantauan dari aksi pengguna ketika aplikasi terlihat, dengan tipe foreground service dan izin yang sesuai. Aktivasi dari background memiliki pembatasan; jangan janjikan layanan yang tak bisa dihentikan OS/pengguna.[3] Lokasi dan pengenalan aktivitas dipakai adaptif, bukan GPS akurasi tinggi terus-menerus.[11]

Notifikasi biasa membuka halaman SAHAYA setelah diketuk. Jangan menjadikan full-screen intent/overlay sebagai syarat: Android membatasi full-screen intent untuk kebutuhan mendesak seperti panggilan/alarm.[4] Penolakan izin lokasi, aktivitas atau notifikasi memiliki status dan recovery yang jelas. Fungsi tanpa izin tidak boleh mengaku sedang memantau.

## Sumber dashboard
| Data | Jalur awal dan batas |
|---|---|
| Durasi kerja | Sesi lokal milik pengguna; definisi tunggal di [[02 Alur dan UX#Beranda]] |
| Cuaca | BMKG tingkat desa/kelurahan, interval prakiraan tiga jam; tampilkan atribusi, area dan waktu produksi, bukan cuaca pasti setiap menit.[7] |
| Polusi | Open-Meteo Air Quality sebagai kandidat sumber prototipe; label **estimasi model**, bukan sensor HP. Domain global tidak memberi ketelitian setingkat warung.[8] Free tier untuk penggunaan nonkomersial sesuai ketentuan dan atribusi; periksa kembali sebelum rilis komersial.[9] |
| Kabar wilayah | Kurasi tautan pengumuman resmi/layak pakai; wilayah, sumber, tanggal dan masa berlaku. Feed otomatis belum dipilih |
| Harga BBM | Kurasi sumber resmi menurut produk dan wilayah, dengan waktu berlaku; bukan asumsi harga nasional atau API yang belum terbukti |

Satuan/standar indeks polusi harus jelas; jangan memberi nama indeks lokal pada angka dari standar berbeda.

Berita/BBM dapat dikelola kurator melalui backend, tanpa membangun dashboard admin di MVP. Data eksternal tidak tersedia → label yang jujur dan coba lagi; cached data menyertakan umurnya. Jangan mengisi produk dengan data demo tanpa label.

## Google Maps dan biaya
**Maps tertanam wajib; billing adalah prasyarat tertunda, bukan fitur opsional.** Setup Maps memerlukan proyek Google Cloud dengan billing aktif, SDK aktif dan API key yang dibatasi ke aplikasi/API yang dibutuhkan.[2] Izin dokumentasi ini **bukan izin mengaktifkan billing atau membelanjakan dana**. Tidak menjanjikan biaya nol; kuota, SKU dan pengendalian biaya diperiksa sebelum setup.

Usulan pemisahan: proyek Maps dengan billing terpisah dari proyek Firebase Spark agar batas anggaran jelas. Firebase Spark memiliki layanan/kuota tanpa biaya; Cloud Functions memerlukan Blaze, sehingga tidak menjadi ketergantungan awal.[6] Jangan menambahkan upload foto/Storage atau server berbayar tanpa penilaian tersendiri.

Places, Routes dan Google Air Quality tidak otomatis dibutuhkan untuk menampilkan peta. Database SAHAYA berisi laporan komunitas sendiri. Jika Places ditambahkan, patuhi atribusi serta pembatasan penyimpanan konten; place ID memiliki pengecualian khusus, bukan izin menyalin seluruh database Google.[5]

## Data, kepercayaan dan privasi
Model minimal: **Session/Preferences** lokal; **PlaceCandidate, Contribution, FacilityConfirmation, AreaUpdate, FuelPrice** bersama. Data server yang dipercaya hanya bisa ditulis kurator/role berwenang; klien tidak boleh menaikkan status verified sendiri.

Gunakan ID kontribusi tetap untuk retry, pemisahan akun/tempat/kunjungan, dan konfirmasi per fasilitas. Akun berbeda bukan bukti driver/manusia berbeda. Sampai ambang disepakati, baseline kurasi manual berlaku; tidak otomatis menobatkan dua laporan satu orang sebagai konfirmasi independen.

Bagikan hanya titik tempat umum yang sengaja dikirim. Tidak mengunggah lintasan pribadi atau lokasi pelanggan secara default, tidak ada pelacakan publik driver. Aturan akses, retensi, koreksi/hapus, cache dan pembatalan antrean ditetapkan sebelum pilot. API key Android dibatasi, sedangkan kredensial server tidak ditanam di APK atau Git.

## Sources

[1] https://developers.google.com/maps/documentation/android-sdk/maps-compose
[2] https://developers.google.com/maps/documentation/android-sdk/get-api-key
[3] https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
[4] https://developer.android.com/about/versions/14/behavior-changes-14
[5] https://developers.google.com/maps/documentation/places/android-sdk/policies
[6] https://firebase.google.com/docs/projects/billing/firebase-pricing-plans
[7] https://data.bmkg.go.id/prakiraan-cuaca
[8] https://open-meteo.com/en/docs/air-quality-api
[9] https://open-meteo.com/en/pricing
[10] https://developer.android.com/topic/architecture/data-layer/offline-first
[11] https://developer.android.com/develop/sensors-and-location/location/battery/scenarios
