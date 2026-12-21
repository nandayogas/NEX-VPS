# Fase 7: Python, Node.js, Nginx, Git, SSH

Fase ini dibagi jadi dua langkah kecil supaya bisa dikerjakan dan diuji satu per satu.

## Langkah 1: Paket server lewat tab Apps
- Tambahkan daftar **Paket server** di tab Apps: `python3`, `py3-pip`, `nodejs`, `npm`, `git`, `nginx`, dan `openssh-server`.
- Setiap paket dipasang lewat alur apk yang sudah ada di Fase 6, jadi pratinjau, log, dan konfirmasi tetap berlaku.
- Tidak ada kode layanan baru di langkah ini. Paket hanya dipasang, belum dijalankan.

### Pengujian langkah 1
1. Buka tab Apps, lalu tekan **Pasang semua** pada daftar Paket server. Pratinjau harus menampilkan semua paket beserta dependensinya.
2. Setelah selesai, jalankan di tab Terminal: `python3 --version`, `pip --version`, `node --version`, `npm --version`, `git --version`, `nginx -v`, dan `ssh-keygen --help`. Semua harus menampilkan versinya.
3. Tekan **Hapus** pada `git` lalu konfirmasi. Paket harus hilang dari daftar, dan `git --version` harus gagal di terminal.

## Langkah 2: Start, Stop, dan Restart untuk layanan
- Tambahkan kontrol layanan untuk **nginx** dan **sshd** di layar Home. Tombol Start, Stop, dan Restart hanya muncul untuk layanan yang paketnya sudah terpasang.
- Start menjalankan perintah di dalam PRoot. Folder `runtime/services/` di luar rootfs dibind ke `/run/nex` di guest, dan PID layanan ditulis ke `runtime/services/<nama>.pid`. Layanan dijalankan dengan `exec`, sehingga PID di berkas itu adalah PID layanan sendiri.
- Nginx dijalankan dengan `daemon off`. sshd dijalankan dengan `-D -e`, sehingga log masuk ke stderr dan ikut tercatat.
- Stop mengirim SIGTERM, lalu SIGKILL setelah 1,5 detik jika proses masih hidup. SIGHUP tidak dipakai, karena nginx akan reload alih-alih berhenti.
- Status dibaca dari berkas PID dan cmdline proses. Proses dianggap milik layanan hanya jika cmdline-nya memuat nama layanan, sehingga PID yang sudah dipakai proses lain tidak dikira layanan.
- Output layanan ditulis ke `runtime/services/<nama>.log`. Tombol **Log** di kartu layanan menampilkan 300 baris terakhir.
- Setiap start menulis ulang konfigurasi dengan port terbaru: `listen` di `etc/nginx/http.d/default.conf` dan `Port` di `etc/ssh/sshd_config`.
- Sebelum menjalankan sshd, aplikasi memanggil `ssh-keygen -A` sekali jika host key belum ada.
- Port diatur dari kolom Port di kartu layanan dan disimpan saat tombol Done ditekan. Nginx default 8080 dan sshd default 2222. Port berlaku saat layanan dimulai berikutnya.

### Pengujian langkah 2
1. Pasang `nginx` dan `openssh-server` dari langkah 1.
2. Tekan **Start** pada nginx. Status harus **Berjalan**, dan proses `nginx` harus muncul di daftar proses Home.
3. Dari perangkat yang sama, buka `http://127.0.0.1:8080`. Halaman default nginx harus tampil. Jika port masih 80, ubah dulu di layar layanan.
4. Tekan **Stop** pada nginx. Status harus **Berhenti**, dan proses harus hilang dari daftar dalam beberapa detik.
5. Tekan **Start** pada sshd. Dari komputer lain di jaringan yang sama, jalankan `ssh -p 2222 root@<ip-perangkat>`. Minirootfs Alpine mengunci akun root, dan konfigurasi default hanya mengizinkan login root dengan kunci (`PermitRootLogin prohibit-password`). Tambahkan kunci publik ke `/root/.ssh/authorized_keys` lewat terminal atau File manager dulu. Login harus berhasil dengan kunci tersebut.
6. Tutup aplikasi lalu buka lagi. Status layanan harus dibaca ulang dari file PID. Jika proses masih hidup, statusnya tetap Berjalan.

## Belum termasuk
- Foreground service. Layanan berhenti saat aplikasi ditutup, sama seperti sesi terminal di Fase 3. Ini masuk ke Fase 8 bersama Memory Manager, karena keduanya butuh service yang tetap hidup.
- Manajemen kunci SSH dan pengguna dari aplikasi. Semuanya diatur lewat terminal atau File manager.
- Sertifikat HTTPS dan konfigurasi virtual host nginx. Hanya file default yang dijalankan.
- Git hosting atau remote otomatis.
- Ollama dan layanan lain di fase berikutnya.

## Keterbatasan yang diketahui
- **Port di bawah 1024 tidak bisa dipakai.** Proses di dalam PRoot tetap berjalan sebagai uid aplikasi di host, sehingga port 22 dan 80 ditolak oleh kernel Android.
- **Layanan mati saat aplikasi ditutup** sampai foreground service tersedia.
- **Tombol Hentikan semua di Home** juga menghentikan layanan. Status layanan kemudian dibaca ulang sebagai Berhenti.
- **Pratinjau paket server** bergantung pada output apk, sama seperti Fase 6. Jika semua paket sudah terpasang, dialog menampilkan "Tidak ada perubahan yang terbaca".
- **sshd di PRoot** bergantung pada pseudo-terminal dan privilege separation. Login bisa gagal di ROM tertentu. Pesan kesalahan dari sshd ditampilkan di log layanan.
- **Ukuran rootfs bertambah** karena Python, Node.js, dan Git. Tidak ada pengecekan ruang sebelum instalasi, sama seperti Fase 6.
- **Belum dikompilasi dan diuji di perangkat.** Bagian Pengujian belum dijalankan.

## Revisi setelah tes di perangkat
(Diisi setelah pengujian pada perangkat ARM64.)
