# Fase 4: File Manager

## Cakupan
- Tab Files menjelajahi filesystem Alpine di `filesDir/runtime/rootfs`. Path yang tampil adalah path guest (root Alpine = `/`).
- Operasi nyata lewat `java.nio`: buat folder, buat file kosong, ganti nama, hapus (rekursif), salin, pindah, dan ubah izin.
- Salin dan pindah memakai clipboard sederhana: pilih **Salin** atau **Pindah** dari menu tahan lama, buka folder tujuan, lalu tekan **Tempel ke sini**.
- Editor teks: ketuk file teks untuk membukanya. Penyimpanan atomik (berkas sementara lalu rename) sehingga berkas asli tidak rusak jika penulisan gagal. Izin file dipertahankan. Ada konfirmasi bila menutup editor dengan perubahan belum disimpan.
- Unggah dan unduh memakai Storage Access Framework (`OpenDocument` dan `CreateDocument`). Aplikasi tidak meminta izin penyimpanan tambahan.
- Kartu penyimpanan: ukuran rootfs dihitung dengan menelusuri berkas, dan ruang kosong partisi dibaca dari `StatFs`. Penghitungan hanya jalan saat tombol **Hitung ulang** ditekan.
- Menu tahan lama pada entri berisi: Buka di editor, Ganti nama, Salin, Pindah, Izin, Unduh ke Android, dan Hapus.

## Keamanan path
- Setiap path guest diterjemahkan ke path host lewat `GuestPath`. Komponen `..` di atas root ditahan di root.
- Symlink di rootfs (misalnya `/bin/sh -> /bin/busybox`) diikuti di ruang guest, bukan di ruang host. Symlink absolut tidak bisa membawa akses keluar dari rootfs. Loop symlink dihentikan setelah 40 lompatan.
- Root `/` tidak bisa dihapus, diganti nama, atau diubah izinnya dari file manager.
- Folder tidak bisa disalin atau dipindah ke dalam dirinya sendiri.
- Hapus dan ganti nama memakai path tanpa mengikuti link terakhir, sehingga yang dihapus adalah link-nya, bukan target-nya.

## Keterbatasan yang diketahui
- **Owner file tidak bisa diubah.** Tanpa root, `chown` tidak tersedia. Di host semua file dimiliki uid aplikasi. PRoot dijalankan dengan `-0`, jadi di dalam guest file tampak dimiliki root, tetapi UI hanya menampilkan mode izin.
- **Akses ke penyimpanan Android (`/sdcard`, Download) belum ada di tab Files.** Untuk memindahkan berkas ke dan dari Android dipakai Unggah dan Unduh, yang berbasis SAF. Akses langsung ke penyimpanan bersama akan dikerjakan bersama fitur storage yang lebih lengkap.
- **Editor belum mendukung scroll horizontal.** Baris panjang dibungkus. Batas ukuran file editor 1 MB, dan file biner ditolak.
- **Tidak ada pratinjau gambar, arsip, atau pencarian file.**
- **Atribut tambahan tidak disalin:** xattr dan ACL tidak dipertahankan saat salin.
- **Sinkronisasi dengan terminal:** perubahan yang dibuat dari terminal baru terlihat setelah tab Files dibuka lagi atau tombol Segarkan ditekan. Tidak ada pemantauan berkas real-time.
- **Ukuran rootfs** dihitung dengan menelusuri seluruh berkas, sehingga bisa lambat di perangkat dengan rootfs yang besar.

## Pengujian
1. Build dan install APK. Jalankan unit test lewat GitHub Actions (langkah `Run unit tests`) atau `gradle :app:testDebugUnitTest`.
2. Pastikan rootfs sudah terpasang di tab More.
3. Buka tab Files. Folder root Alpine harus tampil dengan `bin`, `etc`, dan lainnya di atas.
4. Buka folder `root` (direktori kerja terminal), buat folder `uji`, lalu buat file `catatan.txt` di dalamnya. Buka `catatan.txt`, ketik sesuatu, tekan Simpan, lalu tutup dan buka lagi.
5. Di tab Terminal jalankan `cat /root/uji/catatan.txt` untuk memastikan isi yang disimpan dari File manager terlihat di Linux.
6. Salin folder `uji` dengan menu tahan lama lalu Salin, buka folder `/`, tekan Tempel ke sini. Lalu cek dengan `ls /uji` di terminal.
7. Coba Pindah, Ganti nama, Izin (misalnya 755 pada skrip), dan Hapus.
8. Coba Unggah sebuah berkas dari Android, lalu Unduh berkas dari rootfs ke folder Download.
9. Tekan Hitung ulang pada kartu Penyimpanan.
10. Coba buka file biner seperti `/bin/busybox`. Harus muncul pesan bahwa file biner tidak bisa diedit.
