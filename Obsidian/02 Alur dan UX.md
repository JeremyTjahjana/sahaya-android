# Alur dan UX

[[00 SAHAYA|Beranda]] · [[01 Produk dan MVP|Fitur]] · [[Desain/Identitas Visual|Visual]]

## Struktur aplikasi
**Beranda · Tempat Rehat · Sesi**, dengan pengaturan/profil dari ikon. Ini baseline UX asisten. Personalisasi meminta hari, jam, area dan preferensi pengingat; tidak memerlukan akun atau rincian kesehatan untuk mencoba alur utama. Izin diminta saat dibutuhkan dengan alasan singkat.

## Beranda
| Kelompok | Tampilan ringkas |
|---|---|
| Aktivitasmu | Status sesi, ringkasan hari ini, rata-rata kerja tercatat, tombol Mulai/Selesai Kerja |
| Kondisi area | Cuaca dan kualitas udara; area acuan, sumber serta waktu pembaruan |
| Bekal narik | Sedikit kabar relevan dan harga BBM sesuai jenis/wilayah; detail dibuka bila diperlukan |

Baseline metrik: rata-rata **durasi sesi tercatat dikurangi jeda terkonfirmasi**, per hari aktif dalam 7 hari terakhir. Gunakan hari lokal area kerja; tanpa riwayat tampil “Belum ada riwayat”, bukan angka kesehatan. Durasi bergerak ditampilkan terpisah sebagai estimasi. Catatan terputus/tidak lengkap diberi penanda; ini bukan jam kerja resmi dari aplikasi ojol.

Area dipilih pengguna dahulu; pemahaman wilayah otomatis berbasis riwayat bukan syarat awal. Data kosong/usang tetap terlihat; tidak membuat berita, harga atau angka polusi pengganti. Kabar kurasi tidak dilabeli real-time.

## Sesi
Mulai Kerja → aktif → dugaan berhenti → menunggu / jeda terkonfirmasi → aktif → selesai. Status sensor tidak diketahui berbeda dari berhenti. Diam di lampu merah atau menunggu order tidak otomatis memulai jeda. Selesai sesi menghentikan pemantauan terkait dan membatalkan ajakan yang sudah tidak relevan.

## Dua notifikasi
| Pemicu | Setelah diketuk | Aksi sederhana |
|---|---|---|
| F03: waktunya mengevaluasi jeda sesuai pengaturan | Ilustrasi besar di tengah, “Mau rehat sebentar?”, satu kalimat konteks | **Cari tempat rehat** / **Lanjut narik**; jika sudah di tempat, tersedia Mulai Jeda pada detail tempat |
| F04: menetap cukup lama dan belum ada kandidat yang cocok | Ilustrasi besar, “Lagi rehat di sini?”, ajakan membantu driver lain | **Bantu isi singkat** / **Lewati**; bukan tempat rehat bisa dilewati tanpa laporan |

Halaman penuh muncul **setelah pengguna mengetuk**, bukan memaksa mengambil alih layar. Tidak menyalin angka risiko atau batas kesehatan dari referensi. Ilustrasi adalah kebutuhan yang belum diproduksi, lihat [[Desain/Identitas Visual]].

Aturan bersama: jangan mengirim dua ajakan bersamaan; utamakan rehat lalu tawarkan kontribusi ketika berhenti. Ada cooldown, penghormatan jadwal/pilihan notifikasi dan pencatatan penolakan kunjungan itu. Parameter durasi diam, interval rehat dan cooldown diselesaikan sebelum pilot, bukan batas diagnosis. Jika notifikasi dimatikan, tindakan tetap tersedia di aplikasi. Mengetuk notifikasi sesi yang sudah selesai tidak boleh memulai sesi baru.

## Peta dan tempat
Google Maps berada di **halaman Tempat Rehat**, dengan marker, filter fasilitas dan panel bawah. Status tempat: **Kandidat → Dikonfirmasi → Perlu diperiksa ulang**; konfirmasi setiap fasilitas tetap terpisah. Status dibedakan lewat label serta bentuk/warna; lokasi pribadi driver bukan marker publik. Posisi pengguna memerlukan izin, tetapi area manual tetap dapat dipilih. Panel menampilkan fasilitas yang diketahui/tidak diketahui, izin singgah bila diketahui, serta waktu konfirmasi. Jarak yang dihitung tanpa rute dilabeli perkiraan, bukan jarak tempuh.

Hasil pencarian Google yang kosong tidak membuktikan sebuah tempat tidak terdaftar. Gunakan bahasa **“Belum dikenal SAHAYA”** dan minta konfirmasi manusia; peta tertanam sendiri bukan mesin pendeteksi warung. Rincian integrasi: [[03 Stack dan Data]].

## Form kontribusi
Satu layar singkat: **jenis tempat wajib**, **nama opsional**, dan titik yang diusulkan dengan tombol **Ubah titik**. Fasilitas tambahan boleh dilewati. Sebelum Kirim jelas bahwa yang dibagikan adalah tempat umum; tidak ada persetujuan otomatis. Foto, alamat lengkap, rating dan paragraf ulasan tidak wajib.

Login Google diminta hanya saat kontribusi akan dikirim; bila belum login, simpan draf lokal tanpa mengunggahnya. Kirim → kandidat. Saat offline setelah persetujuan, simpan antrean dengan label “Belum terkirim”; batalkan/koreksi sebelum sinkron bila perlu. Pengiriman ulang tidak membuat kontribusi baru. Jangan menggabungkan dua warung berdekatan hanya berdasarkan GPS. Bila ada kandidat yang sama, arahkan ke konfirmasi informasi, bukan entri duplikat.
