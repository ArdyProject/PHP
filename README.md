# PocketPHP & MySQL Server (Android)

Aplikasi web server lokal **PHP + MySQL (MariaDB)** langsung di perangkat Android tanpa root.

## Fitur Utama
- **Auto-Start PHP & MySQL:** Menjalankan web server PHP dan database MariaDB otomatis di latar belakang (`ForegroundService` + `BootReceiver`).
- **Pemilihan Folder Root Manual:** Arahkan `DocumentRoot` ke folder project mana pun di penyimpanan internal HP.
- **phpMyAdmin Otomatis (1-Klik):** Instal dan buka phpMyAdmin langsung dari tab **Config** dengan login `root` otomatis.
- **Editor Konfigurasi & Port:** Ubah port PHP/MySQL serta edit `php.ini` dan `my.cnf` langsung di dalam aplikasi.
- **Live Server Logs:** Pantau output dan error log PHP, MySQL, dan sistem secara real-time.
- **SQL Query Console:** Jalankan query SQL langsung dan lihat hasilnya dalam bentuk tabel interaktif.
- **Diagnostik Perangkat:** Informasi lengkap perangkat, SoC, clock speed CPU per core, serta progress bar real-time untuk RAM, Storage, Baterai, dan Thermal/Suhu.

## Cara Build APK Otomatis via GitHub Actions
1. Upload seluruh isi project ini ke branch `main` di repository GitHub Anda.
2. Buka tab **Actions** pada repository GitHub.
3. Tunggu workflow **Build PocketPHP APK** selesai (~3–5 menit).
4. Unduh file **`PocketPHP-MySQL-Server-APK`** pada bagian **Artifacts** di halaman workflow tersebut.
