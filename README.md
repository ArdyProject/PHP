# PocketPHP & MySQL Server (Android)

Aplikasi web server lokal **PHP + MySQL (MariaDB)** langsung di perangkat Android tanpa root.

## Fitur Utama
- **Auto-Start & Background Persistent:** PHP (`8080`) dan MySQL (`3306`) otomatis menyala dan tetap berjalan di latar belakang meskipun aplikasi ditutup dari Recent Apps.
- **Notifikasi Status Bar + Tombol 'Berhenti':** Pantau status server langsung dari bar notifikasi HP dan matikan server kapan saja dengan 1 ketukan pada tombol **Berhenti**.
- **Panduan Interaktif Saat Pertama Dibuka:** Dilengkapi wizard panduan 4 langkah (setup izin notifikasi, akses file, konfigurasi database, dan optimasi baterai) agar pengguna baru langsung paham.
- **Pemilihan Folder Root Manual:** Arahkan `DocumentRoot` ke folder project mana pun di penyimpanan internal HP.
- **phpMyAdmin Otomatis (1-Klik):** Instal dan buka phpMyAdmin langsung dari tab **Config** dengan login `root` otomatis.
- **Editor Konfigurasi & Port:** Ubah port PHP/MySQL serta edit `php.ini` dan `my.cnf` langsung di dalam aplikasi.
- **Live Server Logs & SQL Console:** Pantau log real-time serta jalankan query SQL dengan output tabel interaktif.
- **Diagnostik Perangkat:** Informasi lengkap perangkat, SoC, clock speed CPU per core, serta progress bar real-time untuk RAM, Storage, Baterai, dan Thermal/Suhu.

## Cara Menggunakan Aplikasi
1. **Berikan Izin Saat Pertama Dibuka:** Ikuti panduan 4 langkah yang muncul otomatis saat aplikasi pertama dijalankan untuk mengaktifkan **Izin Notifikasi** (agar tombol **Berhenti** muncul di bar notifikasi) dan **Izin Akses Semua File**.
2. **Simpan Project PHP:** Letakkan file project PHP kamu di `/storage/emulated/0/htdocs` atau pilih folder lain lewat tombol **Pilih Folder Root Manual** di tab **Server**.
3. **Akses di Browser:** Buka `http://127.0.0.1:8080` di browser HP.
4. **Koneksi MySQL:** Gunakan host `127.0.0.1`, port `3306`, user `root`, password kosong `""` (atau pasang **phpMyAdmin** di tab **Config**).
5. **Mematikan Server:** Tarik bar notifikasi HP dari atas lalu tekan tombol **Berhenti**, atau tekan **Stop Semua** di tab **Server**.

## Developer
- **Nama:** Ardy Lasro Ganda Sihombing (Ar Dev)
- **Created:** 30 November 2026
