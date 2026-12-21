# Fase 3: Terminal GNU Bash

## Cakupan
- PTY sungguhan lewat JNI (`posix_openpt`, `fork`, `setsid`) di `app/src/main/cpp/pty_jni.c`. Bash mendapat terminal kontrol, sehingga job control, history, Ctrl+C, dan Ctrl+Z bekerja seperti di Linux.
- Multi-sesi: tombol `+ Tab`, pilih tab dari chip, dan `Tutup` untuk mengakhiri sesi.
- Tombol keyboard tambahan: Esc, Tab, Ctrl, Alt (toggle), panah, ^C, ^D, ^Z, ^L, dan simbol umum.
- Resize: ukuran terminal dihitung dari layar lalu dikirim ke PTY lewat `TIOCSWINSZ`.
- Tombol **Pasang bash** menjalankan `apk add bash` di dalam rootfs. Minirootfs Alpine tidak punya `resolv.conf`, jadi file itu dibuat dulu dengan DNS 1.1.1.1 dan 8.8.8.8.

## Keterbatasan yang diketahui
- Emulator layar masih sederhana: warna diabaikan, dan aplikasi layar penuh seperti `vim`, `top`, atau `less` belum tampil dengan benar.
- Keluaran disimpan maksimal 2000 baris.
- Sesi berhenti saat aplikasi ditutup. Foreground service akan ditambahkan di Fase 5.
- Build sekarang membutuhkan NDK dan CMake. Workflow GitHub Actions sudah diperbarui.

## Pengujian
1. Build APK di GitHub Actions dan install ulang setelah uninstall versi lama.
2. Buka tab More, tekan Install, lalu Uji. Hasilnya tetap harus `aarch64` dan `3.21.0`.
3. Buka tab Terminal, tekan **Pasang bash**, tunggu sampai pesan error hilang.
4. Tekan **+ Tab**, lalu uji `ls`, `pwd`, `echo $HOME`, `sleep 30` lalu ^C, `sleep 100 &` lalu `jobs`, dan panah atas untuk history.
