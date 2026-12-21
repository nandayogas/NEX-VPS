# Fase 6: Alpine package manager

## Cakupan
- Tab **Apps** sekarang berisi package manager Alpine. Placeholder dihapus.
- Semua operasi dijalankan oleh `apk` di dalam rootfs lewat PRoot, sama seperti terminal. Tidak ada daftar paket contoh atau output tiruan.
- **Perbarui indeks** menjalankan `apk update`.
- **Cari** menjalankan `apk search -v -d`. Hasil menunjukkan paket yang sudah terpasang.
- **Pasang**, **Hapus**, dan **Tingkatkan semua** selalu didahului **pratinjau**: `apk ... --simulate` dijalankan dulu, lalu dialog menampilkan daftar paket yang akan diproses, termasuk dependensi tambahan. Perubahan baru dijalankan setelah konfirmasi.
- **Dependensi** diselesaikan oleh apk. Aplikasi tidak menghitung dependensi sendiri.
- **Progres** diambil dari baris `(i/n)` yang dicetak apk. Bar menunjukkan jumlah paket yang sudah diproses dari total.
- **Log** setiap operasi ditampilkan langsung di tab Log dan disimpan ke `runtime/logs/apk/` di luar rootfs. Hanya 30 berkas terbaru yang disimpan.
- **Terpasang** menampilkan daftar dari `apk list -I`, lengkap dengan filter nama.
- Kartu status membaca arsitektur dari `etc/apk/arch` dan repositori dari `etc/apk/repositories`. Jika arsitektur bukan `aarch64`, ada peringatan.

## Keamanan
- Nama paket dan kata kunci hanya menerima huruf, angka, titik, plus, strip, dan garis bawah. Nama harus diawali huruf atau angka, sehingga tidak bisa dibaca sebagai opsi apk. Nama juga dikutip sebelum masuk ke shell.
- Paket inti (`musl`, `busybox`, `apk-tools`, `alpine-baselayout`, `alpine-keys`, `alpine-release`) ditandai **Inti** dan tidak bisa dihapus dari aplikasi.
- Hanya satu operasi yang berjalan dalam satu waktu. Tombol dinonaktifkan selama operasi berjalan.
- Stdin proses ditutup, sehingga skrip paket tidak menunggu input.
- DNS (`resolv.conf`) dibuat hanya jika belum ada, sehingga pengaturan yang dibuat pengguna tidak ditimpa. Logika ini dipindah ke `GuestSetup` dan juga dipakai oleh tombol **Pasang bash** di terminal.

## Keterbatasan yang diketahui
- **Tidak ada tombol batal.** Menghentikan apk di tengah instalasi bisa membuat database paket rusak. Operasi dibiarkan selesai, dengan batas waktu 30 menit untuk instalasi dan 10 menit untuk pembaruan indeks. Jika aplikasi ditutup saat operasi berjalan, proses apk tetap berjalan di latar belakang dan hasilnya bisa dibaca dari log.
- **Pencarian hanya memakai indeks lokal.** Paket baru tidak muncul sebelum **Perbarui indeks** dijalankan. Pencarian hanya mencocokkan nama dan deskripsi, dan belum mendukung versi tertentu.
- **Versi tidak bisa dipilih.** Spesifikasi seperti `nama=versi` atau `nama>1.0` belum didukung. Hanya nama paket yang diterima.
- **Repositori tidak bisa diubah dari aplikasi.** Daftar hanya ditampilkan. Untuk menambah repositori, berkas `/etc/apk/repositories` perlu diubah lewat File manager atau terminal.
- **Pratinjau bergantung pada output apk.** Jika apk tidak mencetak baris `(i/n)` saat simulasi, dialog menampilkan "Tidak ada perubahan yang terbaca" beserta output mentah. Pengguna perlu memeriksa output itu sebelum melanjutkan. Format ini belum diuji pada perangkat.
- **Skrip post-install** dijalankan di dalam PRoot. Paket yang membutuhkan akses kernel atau device node yang tidak tersedia bisa gagal. Kegagalan seperti ini ditampilkan dari output apk.
- **Paket berjalan sebagai root di dalam guest**, sama dengan terminal. Ini aman di dalam sandbox PRoot, tetapi berarti paket bisa menulis di seluruh rootfs.
- **Tidak ada dukungan `.deb` atau RPM.** Paket yang didukung hanya berasal dari repositori Alpine ARM64.
- **Ukuran cache** tidak dibersihkan otomatis. Instalasi memakai `--no-cache`, tetapi `apk update` dan `apk upgrade` tetap menyimpan indeks dan paket di cache.
- **Ruang penyimpanan** tidak diperiksa sebelum instalasi. Jika penuh, apk akan gagal dan pesan kesalahannya ditampilkan.
- **Bergantung pada Fase 2.** Fitur ini membutuhkan rootfs yang sudah terpasang. Fase 2 belum ditandai selesai di README karena belum diuji pada perangkat.
- **Belum dikompilasi dan diuji pada perangkat.** Lihat bagian Pengujian.

## Pengujian
Bagian ini belum dijalankan. Lakukan langkah-langkah berikut setelah APK dibangun.

1. Build dan install APK. Jalankan unit test lewat GitHub Actions (langkah `Run unit tests`) atau `gradle :app:testDebugUnitTest`. Test `ApkParsersTest` harus lolos.
2. Pastikan rootfs sudah terpasang di tab More, lalu buka tab Apps. Kartu status harus menampilkan arsitektur `aarch64`, dan repositori harus berisi `dl-cdn.alpinelinux.org`.
3. Tekan **Perbarui indeks**. Log harus menampilkan baris `fetch` dan diakhiri `OK: ... distinct packages available`. Status harus **selesai**.
4. Di tab **Cari**, ketik `nginx` lalu Cari. Hasil harus menampilkan `nginx-<versi>` dengan deskripsi dari repositori.
5. Tekan **Pasang** pada `curl`. Dialog harus menampilkan pratinjau, termasuk dependensi tambahan jika ada (misalnya `libcurl` atau `ca-certificates`). Output apk mentah harus terlihat di bawah daftar.
6. Tekan **Batal** lalu periksa bahwa tidak ada paket yang terpasang.
7. Ulangi langkah 5 dan tekan **Pasang**. Bar progres harus bergerak. Setelah selesai, `curl` harus berstatus **Terpasang**.
8. Di tab Terminal jalankan `curl --version`. Output harus menampilkan versi curl.
9. Di tab **Terpasang**, cari `curl`. Tombol **Hapus** harus muncul. Pada `busybox`, tombol harus diganti label **Inti**.
10. Tekan **Hapus** pada `curl`, periksa pratinjau, lalu konfirmasi. Paket harus hilang dari daftar.
11. Tekan **Tingkatkan semua**. Jika tidak ada pembaruan, dialog harus menampilkan pratinjau kosong dengan output apk mentah.
12. Di tab **Log**, buka salah satu berkas. Isinya harus sama dengan log yang tampil saat operasi berjalan.
13. Coba nama tidak valid seperti `a b` atau `-d`. Aplikasi harus menolak sebelum apk dijalankan.
14. Matikan jaringan lalu tekan **Pasang**. Pesan kesalahan dari apk harus tampil. Aplikasi tidak boleh macet.

## Revisi setelah tes di perangkat
(Diisi setelah pengujian pada perangkat ARM64.)
