# Fase 5: Process manager dan resource monitor

## Cakupan
- **Metrik perangkat** dibaca langsung dari sistem: CPU dari `/proc/stat` (selisih dua sampel, sampel pertama belum menampilkan angka), RAM dari `/proc/meminfo` (`MemTotal` dan `MemAvailable`), uptime dari `/proc/uptime`, ruang partisi dari `StatFs`, dan trafik aplikasi dari `TrafficStats`.
- **Proses NEX VPS** dibaca dari `/proc/<pid>/status` dan `/proc/<pid>/stat` untuk setiap proses yang uid-nya sama dengan aplikasi. Yang tampil: nama, perintah, PID, state, RAM (VmRSS), dan CPU%.
- **Uptime sandbox** dihitung dari umur proses PRoot tertua.
- **Hentikan proses** mengirim `SIGTERM` lewat `Os.kill`. Tombol **Hentikan semua** menghentikan seluruh proses NEX VPS kecuali aplikasi itu sendiri, dan meminta konfirmasi lebih dulu.
- Polling 2 detik hanya berjalan selama layar Home tampil.

## Yang sengaja belum ada
- **Start, Stop, dan Restart server** belum tersedia. Tombol ini baru bermakna setelah ada layanan yang bisa dijalankan, yaitu di Fase 7 (Python, Node.js, Nginx, SSH). Tidak ada tombol palsu.
- **Batas memori yang dapat diatur** dan swap masuk Fase 8.
- **Riwayat penggunaan memori** belum disimpan.

## Keterbatasan yang diketahui
- **CPU per proses** memakai asumsi USER_HZ = 100. Ini nilai standar Linux dan Android ARM64, tetapi tidak dibaca dari sistem.
- **`/proc/stat` dan `/proc/meminfo`** bisa dibatasi oleh SELinux di beberapa ROM. Jika tidak terbaca, layar menampilkan "Tidak tersedia" atau "Menunggu sampel", bukan angka pengganti.
- **Hanya proses milik aplikasi** yang terlihat. Proses sistem Android dan aplikasi lain tidak ditampilkan, dan memang tidak bisa dibaca tanpa root.
- **Trafik** dihitung per uid aplikasi. Karena PRoot berjalan di bawah uid yang sama, trafik dari terminal ikut terhitung.
- **Penghentian proses** memakai SIGTERM. Proses yang mengabaikan sinyal ini tetap hidup. Penghentian paksa (SIGKILL) belum dipakai.

## Pengujian
1. Build dan install APK. Jalankan unit test lewat GitHub Actions (`Run unit tests`) atau `gradle :app:testDebugUnitTest`. Test `ProcParsersTest` harus lolos.
2. Buka tab Home saat belum ada shell. Status harus **Berhenti** dan daftar proses kosong.
3. Buka tab Terminal dan jalankan `sleep 300 &`. Kembali ke Home dalam 2 detik. Status harus **Berjalan**, dan daftar harus memuat proses `libproot.so` serta `sleep`.
4. Biarkan terminal menjalankan `yes > /dev/null` selama beberapa detik. CPU% proses `yes` harus naik. Angka CPU sistem juga harus ikut naik.
5. Tekan **Hentikan** pada proses `sleep`. Proses harus hilang dari daftar dalam beberapa detik.
6. Tekan **Hentikan semua**, lalu konfirmasi. Semua proses NEX VPS berhenti, dan aplikasi tetap terbuka.
7. Pastikan RAM perangkat dan RAM proses NEX VPS berubah saat menjalankan `dd if=/dev/zero of=/dev/null bs=1M count=500` atau perintah lain yang memakai memori.

## Revisi setelah tes di perangkat
- **Uptime perangkat** memakai `SystemClock.elapsedRealtime()`, bukan `/proc/uptime`. Nilai ini ikut menghitung waktu tidur perangkat, jadi bisa sedikit lebih besar dari uptime kernel.
- **CPU perangkat** tetap dibaca dari `/proc/stat`. Jika ROM memblokirnya, nilai ditampilkan sebagai "Tidak terbaca". Sebagai gantinya ada **CPU proses NEX VPS**, yang dihitung dari proses milik aplikasi dan selalu tersedia selama proses berjalan. Nilainya bisa lebih dari 100% jika proses memakai banyak thread.
- **Grafik sparkline** untuk CPU dan RAM perangkat menyimpan 60 sampel terakhir, sekitar 2 menit pada polling 2 detik. Riwayat hilang saat aplikasi ditutup.
- Layout metrik diubah menjadi label di atas nilai.

## Revisi kedua: penghentian proses
- Penghentian sekarang memakai **SIGHUP**, bukan SIGTERM. Bash interaktif mengabaikan SIGTERM, sehingga shell tidak pernah berhenti. SIGHUP adalah sinyal yang sama dengan saat sesi terminal ditutup.
- Setelah 1,5 detik, proses yang masih hidup menerima **SIGKILL**. Setelah shell berhenti, `libproot.so` ikut selesai karena tidak punya proses anak lagi.
