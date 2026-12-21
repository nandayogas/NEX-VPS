# Fase 8: Foreground service dan Memory Manager

Fase ini dibagi jadi dua langkah kecil supaya bisa dikerjakan dan diuji satu per satu. Langkah 1 membuat layanan tetap hidup saat aplikasi di latar belakang. Langkah 2 memakai layanan itu untuk memantau dan membatasi memori.

## Langkah 1: Foreground service

Alasan langkah ini didahulukan: Fase 3 (terminal), Fase 5 (monitor), dan Fase 7 (nginx dan sshd) semuanya berhenti saat aplikasi ditutup. Foreground service membuat proses tetap hidup dan memberi tahu Android lewat notifikasi yang terus tampil.

- Tambahkan `ForegroundService` (`SandboxService`) yang dimulai saat ada sesi terminal atau layanan yang berjalan. Service berhenti saat tidak ada lagi yang aktif.
- Notifikasi menampilkan jumlah layanan yang berjalan dan memuat aksi **Hentikan semua**. Aksi ini memakai jalur yang sama dengan tombol di Home, sehingga status tetap konsisten.
- Izin `FOREGROUND_SERVICE` dan `FOREGROUND_SERVICE_SPECIAL_USE` ditambahkan di manifest. Di Android 13 ke atas, izin `POST_NOTIFICATIONS` diminta saat pertama kali layanan dimulai. Jika ditolak, layanan tetap jalan, tetapi notifikasi tidak tampil.
- Tidak ada perubahan pada cara layanan dijalankan. `ServiceManager` dan `ProotRunner` tetap seperti di Fase 7.
- Layanan tidak dimulai ulang otomatis setelah perangkat restart. Itu masuk langkah 2 atau fase berikutnya.

### Pengujian langkah 1
1. Pasang `nginx` dari tab Apps, lalu tekan **Start** di Home. Notifikasi NEX VPS harus muncul.
2. Tekan tombol Home untuk keluar dari aplikasi, lalu tunggu 2 menit. Buka `http://127.0.0.1:8080` dari peramban. Halaman default nginx harus tetap tampil.
3. Dari notifikasi, tekan **Hentikan semua**. Notifikasi harus hilang, dan `http://127.0.0.1:8080` harus gagal dimuat.
4. Tutup aplikasi dari daftar aplikasi terbaru saat tidak ada layanan berjalan. Notifikasi tidak boleh tampil.
5. Di Android 13 ke atas, tolak izin notifikasi lalu start nginx. Layanan harus tetap berjalan, dan layar Home memberi tahu bahwa notifikasi tidak tampil.

## Langkah 2: Memory Manager

Langkah ini memakai data yang sudah dibaca di Fase 5 dan memberi kontrol yang lebih dari sekadar melihat angka.

- **Riwayat memori** disimpan selama service hidup. Grafik RAM perangkat dan RAM tiap proses memakai data yang sama, sehingga tidak ada pembacaan ulang dari `/proc` untuk tiap layar.
- **Batas memori per layanan** bisa diatur di kartu layanan, misalnya nginx 128 MB dan sshd 64 MB. Batas ini tersimpan di `runtime/services/<nama>.limit`.
- **Watchdog** berjalan di foreground service dan memeriksa RSS setiap layanan setiap 5 detik. Jika RSS melewati batas, layanan dihentikan dengan jalur Stop yang sama dari Fase 7, dan kejadian itu dicatat di log layanan dengan pesan yang jelas.
- **Peringatan RAM rendah**: jika `MemAvailable` turun di bawah 15% dari `MemTotal`, notifikasi menampilkan peringatan. Aplikasi tidak menghentikan layanan secara otomatis pada kondisi ini. Keputusan tetap di tangan pengguna.
- **Swap** tidak disediakan. Aplikasi tanpa root tidak bisa membuat swapfile atau mengubah zram. Yang bisa dilakukan hanya membaca nilai swap dari `/proc/meminfo` dan menampilkannya.

### Pengujian langkah 2
1. Pasang `nginx`, lalu tekan **Start**. Atur batas memori nginx ke 20 MB di kartu layanan, lalu tekan Done.
2. Dari terminal, jalankan `dd if=/dev/zero of=/dev/null bs=1M count=500`. Pastikan nginx tidak melewati batas. Lalu paksa nginx melewati batas dengan membuat banyak koneksi ke `http://127.0.0.1:8080` (misalnya `ab` jika tersedia, atau loop `curl`).
3. Dalam beberapa detik setelah RSS melewati 20 MB, status nginx harus **Berhenti**, dan log layanan harus memuat pesan batas memori terlampaui.
4. Tekan **Hapus batas** di kartu layanan. Start nginx lagi, lalu pastikan tidak ada penghentian otomatis.
5. Turunkan `MemAvailable` dengan membuka banyak aplikasi lain di latar belakang. Notifikasi peringatan RAM rendah harus muncul, dan layanan yang berjalan tidak boleh berhenti sendiri.
6. Tutup aplikasi, buka lagi, lalu pastikan batas memori masih tersimpan dan grafik riwayat dimulai dari kosong.

## Belum termasuk
- Layanan yang berjalan otomatis setelah perangkat restart (boot receiver).
- Pembatasan CPU. Tanpa root, tidak ada cara yang andal untuk membatasi CPU proses PRoot.
- Batas memori untuk proses di luar layanan, misalnya sesi terminal biasa. Batas hanya berlaku untuk layanan yang terdaftar di `ServiceSpec`.
- Ollama. Masuk Fase 9.

## Keterbatasan yang diketahui
- **Batas memori bersifat lunak.** Watchdog membaca RSS lalu menghentikan proses, jadi ada jeda sampai 5 detik. Lonjakan memori yang sangat cepat bisa melewati batas sebelum watchdog bereaksi, dan Android bisa mematikan proses lebih dulu lewat low-memory killer.
- **RSS tidak sama dengan memori yang diminta sistem.** RSS mencakup halaman yang dipakai bersama, sehingga angka per proses bisa terlihat lebih besar dari kenyataan.
- **Foreground service bergantung pada perilaku ROM.** Beberapa ROM (misalnya yang punya pembatasan background agresif) tetap bisa mematikan layanan. Notifikasi yang berhenti tanpa sebab harus dicatat sebagai bug ROM, bukan bug aplikasi.
- **Notifikasi bisa dimatikan pengguna** lewat pengaturan Android. Layanan tetap jalan, tetapi tidak ada tanda visual bahwa layanan aktif.
- **Riwayat memori hilang saat service berhenti.** Ini sengaja tidak disimpan ke disk, sama seperti riwayat di Fase 5.
- **Belum dikompilasi dan diuji di perangkat.** Bagian Pengujian belum dijalankan.

## Revisi setelah tes di perangkat
(Diisi setelah pengujian pada perangkat ARM64.)
