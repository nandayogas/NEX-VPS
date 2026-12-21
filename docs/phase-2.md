# Fase 2: Runtime PRoot dan Alpine Rootfs

## Cakupan
- Unduh Alpine minirootfs ARM64 dari dl-cdn.alpinelinux.org, verifikasi SHA-256 dari file .sha256 resminya, lalu ekstrak ke `filesDir/runtime/rootfs`.
- Ekstraksi memakai commons-compress: mendukung symlink, hardlink, dan mode file. Entri yang keluar dari rootfs ditolak.
- Menjalankan perintah lewat PRoot (`libproot.so`) dengan loader `libproot-loader.so`. Output ditampilkan apa adanya.
- Tab More sekarang berisi layar Runtime: Install, Uji (`uname -m && cat /etc/alpine-release`), dan Hapus.

## Menyiapkan binary PRoot (wajib sebelum build)
Sandbox tidak punya akses internet, sehingga binary PRoot tidak bisa diambil otomatis. Ambil dari Termux di perangkat, lalu salin ke jniLibs:

```bash
pkg install proot
ls $PREFIX/libexec/proot
cd ~/NEX-VPS
mkdir -p app/src/main/jniLibs/arm64-v8a
cp $PREFIX/bin/proot app/src/main/jniLibs/arm64-v8a/libproot.so
cp $PREFIX/libexec/proot/loader app/src/main/jniLibs/arm64-v8a/libproot-loader.so
```

Jika `ls $PREFIX/libexec/proot` tidak menampilkan `loader`, tempelkan hasilnya dulu.

## Pengujian
1. Build dan install APK di perangkat ARM64.
2. Buka tab More, lalu tekan Install. Log akan menampilkan unduhan, verifikasi checksum, dan ekstraksi.
3. Tekan Uji. Output yang diharapkan: `aarch64` dan versi Alpine.

## Batasan yang diketahui
- Versi Alpine ada di `RuntimeConfig.kt`. Perbarui bila ingin versi terbaru.
- Jika PRoot gagal memuat library lain (misalnya `libtalloc`), log Uji akan menampilkan pesan linker. Pesan itu perlu dianalisis sebelum menambahkan library.
- Mode `--link2symlink` dipakai karena Android tidak mendukung hardlink di storage aplikasi.
- Layar More masih sementara dan akan berubah menjadi menu lengkap di fase berikutnya.
- Belum dikompilasi. Build pertama mungkin memerlukan perbaikan kecil.
