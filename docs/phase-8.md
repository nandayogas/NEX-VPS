# Fase 8: Foreground service dan Memory Manager

Fase ini dibagi jadi dua langkah kecil supaya bisa dikerjakan dan diuji satu per satu. Langkah 1 membuat layanan tetap hidup saat aplikasi di latar belakang. Langkah 2 memakai layanan itu untuk memantau dan membatasi memori.

## Langkah 1: Foreground service

Alasan langkah ini didahulukan: Fase 3 (terminal), Fase 5 (monitor), dan Fase 7 (nginx dan sshd) semuanya berhenti saat aplikasi ditutup. Foreground service membuat proses tetap hidup dan menampilkan notifikasi yang terus tampil.

- `SandboxService` (foreground service, tipe `specialUse`) dipakai lewat penghitung pemakai. Setiap start layanan yang berhasil memanggil `acquire`, dan setiap stop memanggil `release`. Service berhenti saat penghitung kembali ke nol.
- Restart dihitung sebagai release lalu acquire, sehingga penghitung tetap seimbang.
- Notifikasi hanya berisi judul dan aksi buka aplikasi. Tombol **Hentikan semua** di notifikasi ditunda ke langkah berikutnya, karena butuh receiver sendiri.
- Izin `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, dan `POST_NOTIFICATIONS` sudah ada di manifest. Permintaan izin notifikasi saat runtime belum dibuat. Akibatnya di Android 13 ke atas notifikasi tidak tampil sampai pengguna mengizinkannya dari pengaturan, tetapi layanan tetap berjalan.
- Tidak ada perubahan pada cara layanan dijalankan. `ServiceManager` dan `ProotRunner` tetap seperti di Fase 7.
- Sesi terminal belum ikut menghitung pemakai. Di langkah ini hanya layanan server yang membuat proses tetap hidup.
- Layanan tidak dimulai ulang otomatis setelah perangkat restart.

### Pengujian langkah 1
1. Pasang `nginx` dari tab Apps, lalu tekan **Start** di Home. Notifikasi NEX VPS harus muncul (jika izin notifikasi sudah diberikan).
2. Tekan tombol Home untuk keluar dari aplikasi, lalu tunggu 2 menit. Buka `http://127.0.0.1:8080` dari peramban. Halaman default nginx harus tetap tampil.
3. Tekan **Stop** pada nginx dari aplikasi lagi (buka aplikasi dari notifikasi). Notifikasi harus hilang, dan `http://127.0.0.1:8080` harus gagal dimuat.
4. Tekan **Start** pada nginx dan sshd, lalu **Stop** pada keduanya. Notifikasi hanya boleh hilang setelah layanan terakhir berhenti.
5. Tutup aplikasi dari daftar aplikasi terbaru saat tidak ada layanan berjalan. Notifikasi tidak boleh tampil.

## Langkah 2: Batas memori dan watchdog

Langkah ini memakai foreground service dari langkah 1 untuk memantau RSS setiap layanan dan menghentikan layanan yang melewati batas.

- **Batas RAM per layanan** diatur dari kolom "Batas RAM MB" di kartu layanan. Nilai 0 berarti tanpa batas. Rentang yang diterima 16 sampai 4096 MB. Nilai disimpan di `runtime/services/<nama>.limit`.
- **Watchdog** berjalan di `SandboxService` dan memeriksa RSS setiap 5 detik lewat `/proc/<pid>/status`. Jika RSS melewati batas, layanan dihentikan dengan jalur Stop yang sama dari Fase 7, lalu kejadian dicatat di log layanan dengan prefiks `[NEX]`.
- **Peringatan RAM rendah**: jika `MemAvailable` di bawah 15% dari `MemTotal`, notifikasi berubah dan memberi tahu. Layanan tidak dihentikan otomatis hanya karena kondisi ini.
- **Pencatatan pemakai** per ID layanan. Stop oleh watchdog dan Stop dari UI sama-sama aman dilakukan dua kali, dan layanan lain tidak ikut berhenti.
- **Swap** tidak disediakan. Aplikasi tanpa root tidak bisa membuat swapfile atau mengubah zram.
- **Riwayat memori** belum dibuat. Grafik per layanan dan penyimpanan riwayat ditunda ke perbaikan berikutnya.

### Pengujian langkah 2
1. Pasang `nginx`, tekan **Start**, lalu isi Batas RAM dengan 16 dan tekan Enter. Pesan konfirmasi harus muncul.
2. Dari terminal, buat nginx melewati 16 MB dengan banyak permintaan ke `http://127.0.0.1:8080`, misalnya loop `curl`.
3. Dalam sekitar 10 detik setelah RSS melewati batas, status nginx harus **Berhenti**, dan log layanan harus memuat baris `[NEX] Dihentikan: RAM ... melewati batas 16 MB`.
4. Set Batas RAM kembali ke 0, start nginx, lalu pastikan tidak ada penghentian otomatis.
5. Dengan dua layanan berjalan (nginx dan sshd), batasi nginx lalu biarkan terlewati. sshd harus tetap berjalan, dan notifikasi tetap ada.
6. Buka banyak aplikasi lain di latar belakang sampai RAM menipis. Notifikasi harus berubah menjadi peringatan RAM rendah.

## Belum termasuk
- Layanan yang berjalan otomatis setelah perangkat restart (boot receiver).
- Pembatasan CPU. Tanpa root, tidak ada cara yang andal untuk membatasi CPU proses PRoot.
- Batas memori untuk proses di luar layanan, misalnya sesi terminal biasa. Batas hanya berlaku untuk layanan yang terdaftar di `ServiceSpec`.
- Ollama. Masuk Fase 9.

## Keterbatasan yang diketahui
- **Batas memori bersifat lunak.** Watchdog membaca RSS lalu menghentikan proses, jadi ada jeda sampai 5 detik. Lonjakan memori yang sangat cepat bisa melewati batas sebelum watchdog bereaksi, dan Android bisa mematikan proses lebih dulu lewat low-memory killer.
- **RSS tidak sama dengan memori yang diminta sistem.** RSS mencakup halaman yang dipakai bersama, sehingga angka per proses bisa terlihat lebih besar dari kenyataan.
- **Foreground service bergantung pada perilaku ROM.** Beberapa ROM (misalnya yang punya pembatasan background agresif) tetap bisa mematikan layanan. Notifikasi yang berhenti tanpa sebab harus dicatat sebagai bug ROM, bukan bug aplikasi.
- **Notifikasi bisa dimatikan pengguna** lewat pengaturan Android, dan belum diminta saat runtime. Layanan tetap jalan, tetapi tanpa tanda visual.
- **Hitungan pemakai hanya di dalam proses.** Jika proses mati, layanan juga mati, jadi tidak ada keadaan yang tertinggal.
- **Riwayat memori hilang saat service berhenti.** Ini sengaja tidak disimpan ke disk, sama seperti riwayat di Fase 5.
- **Belum dikompilasi dan diuji di perangkat.** Bagian Pengujian belum dijalankan.

## Revisi setelah tes di perangkat
(Diisi setelah pengujian pada perangkat ARM64.)
