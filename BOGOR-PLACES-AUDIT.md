# Audit awal data tempat Kota Bogor

Ekstraksi 22 November 2026 mencakup 2.795 tempat makan dan 336 toko dari 1.348 kandidat OpenStreetMap dan 1.920 kandidat Overture. Penggabungan menghapus 137 entri ganda berdasarkan nama dan koordinat berjarak maksimal 30 m. Lima alamat Overture yang bertentangan dengan batas kecamatan atau sumber resmi dikeluarkan dari pencarian ulasan.

Pemeriksaan di bawah membandingkan nama, koordinat, kategori, dan alamat dari snapshot. Sampel mengutamakan kecocokan lintas sumber (tiga tempat makan dan dua toko per kecamatan). Sampel ini tidak mengukur persentase cakupan kota. Status buka, ketepatan di lapangan, dan kecocokan listing Google per tempat belum diverifikasi.

| Kecamatan | Tempat | Koordinat | Bukti sumber |
|---|---|---|---|
| Bogor Barat | Zama House | -6.570988, 106.739763 | OSM + Overture |
| Bogor Barat | Warung Sop & Iga Bakar Mang Jajang | -6.572811, 106.742778 | OSM + Overture |
| Bogor Barat | Geprek Bensu | -6.565259, 106.763699 | OSM + Overture |
| Bogor Barat | Toko Susu Jelita | -6.575425, 106.761319 | Overture |
| Bogor Barat | Gula Merah Bogor | -6.593313, 106.783292 | Overture |
| Bogor Selatan | Soto Kuning Aa Adam | -6.613231, 106.803133 | OSM + Overture |
| Bogor Selatan | Hawche Dimsum Bar | -6.612240, 106.806598 | OSM + Overture |
| Bogor Selatan | Waroenk Pojok 44 | -6.610726, 106.800848 | OSM + Overture |
| Bogor Selatan | Prima Freshmart | -6.636638, 106.829340 | Overture |
| Bogor Selatan | Farmers 99 Market | -6.615545, 106.803883 | Overture |
| Bogor Tengah | Waroeng Ngeunah | -6.593748, 106.786707 | OSM + Overture |
| Bogor Tengah | Martabak Air Mancur | -6.581689, 106.796894 | OSM + Overture |
| Bogor Tengah | Sop Buntut Sapi Ma'emun | -6.583154, 106.796948 | OSM + Overture |
| Bogor Tengah | All Fresh | -6.595118, 106.804785 | OSM + Overture |
| Bogor Tengah | Minimarket Stasiun Bogor | -6.593997, 106.790740 | Overture |
| Bogor Timur | Tautan Rasa | -6.609687, 106.813030 | OSM + Overture |
| Bogor Timur | Bluefin Resto | -6.617440, 106.812413 | OSM + Overture |
| Bogor Timur | Roti Bakar Eddy | -6.617723, 106.814972 | OSM + Overture |
| Bogor Timur | Total Buah Segar | -6.619908, 106.816362 | OSM + Overture |
| Bogor Timur | Alfata | -6.632300, 106.825594 | Overture |
| Bogor Utara | Pondok Bahrein | -6.568840, 106.809651 | OSM + Overture |
| Bogor Utara | Cangkir Rasa | -6.571484, 106.816378 | OSM + Overture |
| Bogor Utara | Es Teh Indonesia | -6.576440, 106.817799 | OSM + Overture |
| Bogor Utara | Alfamart Pandu Raya | -6.592195, 106.816867 | Overture |
| Bogor Utara | Amanta Segar | -6.575529, 106.810833 | Overture |
| Tanah Sareal | Raa Cha | -6.556103, 106.775748 | OSM + Overture |
| Tanah Sareal | CFC | -6.558518, 106.785141 | OSM + Overture |
| Tanah Sareal | Cafe Therapy | -6.559338, 106.779020 | OSM + Overture |
| Tanah Sareal | Xin Dimsum | -6.562791, 106.782651 | Overture |
| Tanah Sareal | Indomaret | -6.515482, 106.786904 | Overture |

## Temuan

- Soto Mie Agih muncul sebagai dua variasi nama dengan selisih sekitar 10 m. Digabung menjadi satu. Alamat nomor 313 dari Overture tidak dipakai karena daftar resmi kota mencatat nomor 311. [Daftar resmi Kota Bogor](https://bapperida.kotabogor.go.id/po-content/uploads/laporan_akhir_strategis_kebijakan_optimalisasi_pendapatan_asli_daerah_kota_bogor_2025.pdf)
- Alamat Pawon Emak menyebut Bogor Barat, sementara pinnya berada di Bogor Utara. Alamat dihilangkan sambil menunggu pemeriksaan posisi.
- Doclang Mang Odik, Soto Mie Si Boy, dan Es Pala Gang Aut dari daftar wisata kota belum ditemukan dengan nama tersebut dalam hasil impor. Ketiganya menjadi kandidat kurasi. [Daftar wisata kuliner Kota Bogor](https://smartcity.kotabogor.go.id/assets/BOOKLET/dokumenQuickwins.pdf)
- Tautan ulasan diuji dari detail toko sampai Android membuka browser. Kecocokan listing untuk seluruh sampel masih perlu diperiksa.
