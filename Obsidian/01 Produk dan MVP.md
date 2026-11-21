# Produk dan MVP

[[00 SAHAYA|Beranda]] · [[02 Alur dan UX|Alur]] · [[04 Rencana Kerja|Penerimaan]]

## Produk resmi
**SAHAYA — teman narik yang membantu driver lebih siap bekerja dan lebih mudah mengambil jeda.** Target utama: driver ojol, terutama pengendara motor; tidak mengasumsikan kerja sama atau akses data Gojek/Grab.

Tema cabang: **Developing Sustainable Tech Solutions for Society**. Subtema: **SDG 3 Good Health and Well-Being**, dengan fokus kesehatan kerja, persiapan dan akses jeda. Manfaat kesehatan/keselamatan masih perlu diuji, bukan hasil yang sudah terbukti.

## Fitur wajib MVP
Semua baris berikut masuk MVP; sumber data dan kondisi gagal tetap harus jujur.

| ID | Fitur | Hasil bagi driver |
|---|---|---|
| F01 | Personalisasi ringan | Hari, rentang jam, area biasa narik dan pilihan pengingat; bisa dilewati/diubah |
| F02 | Sesi dan estimasi aktivitas | Mulai/selesai kerja, estimasi bergerak/berhenti, jeda terkonfirmasi dan riwayat lokal |
| F03 | Notifikasi rehat | Ketuk untuk halaman lapang berilustrasi, pertanyaan singkat dan pilihan rehat/lanjut |
| F04 | Notifikasi tempat potensial | Setelah menetap, ajakan opsional mengenalkan tempat; bukan otomatis menyatakan tempat tidak ada di Google Maps |
| F05 | Google Maps tertanam | Peta nyata di SAHAYA, marker tempat komunitas, posisi bila diizinkan, filter dan panel tempat |
| F06 | Kontribusi singkat | Jenis tempat, nama opsional, lokasi yang bisa dikoreksi; terkirim sebagai kandidat |
| F07 | Dashboard informatif | Rata-rata durasi kerja tercatat, cuaca, polusi, kabar wilayah dan harga BBM |
| F08 | Kondisi gagal dan kontrol data | Izin ditolak, offline, data usang/tidak tersedia, kirim ulang aman dan pemantauan bisa dihentikan |

Akses sumber, billing Maps dan pengujian perangkat adalah prasyarat, bukan alasan mengganti fitur diam-diam. Handoff ke aplikasi navigasi hanya tambahan; **tidak menggantikan F05**. Ilustrasi pada F03/F04 merupakan persyaratan desain, tetapi produksinya masih ditunda pengguna.

## Prinsip dan batas
Minim input, tidak menghakimi, kontribusi bisa dilewati, dan tidak meminta mengetik saat melaju. Bergerak bukan bukti sedang narik; diam bukan otomatis istirahat. Tidak ada diagnosis kelelahan/mental, janji penghasilan, atau jaminan keamanan/gratisnya tempat.

Tidak masuk MVP: membaca order/pendapatan platform, prediksi pendapatan, chatbot terapi, navigasi turn-by-turn sendiri, pelacakan tersembunyi sepanjang hari, dan kewajiban AI generatif. Places, Routes dan Google Air Quality adalah layanan opsional, bukan otomatis disetujui karena Maps wajib.

## Status keputusan
**Ditetapkan pengguna:** SAHAYA sebagai ide resmi; Android; Google Maps tertanam; dua jenis notifikasi; dashboard lengkap; input sederhana; identitas hijau–oren dan inspirasi Grab/Gojek. Pengguna punya akses ke driver untuk validasi.

**Baseline asisten:** Kotlin + Compose, sesi mulai/selesai manual, database komunitas Firebase, pilot satu wilayah, kurasi awal dan moderasi manual. Pengguna mengizinkan rencana ini dicatat; belum ada izin implementasi atau pembelanjaan. Pilihan yang benar-benar belum selesai hanya dicatat di [[04 Rencana Kerja#Keputusan sebelum pilot]].
