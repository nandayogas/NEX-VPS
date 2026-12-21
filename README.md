# NEX VPS

Your Android, Your Private Server.

Aplikasi Android yang menjalankan userspace Linux Alpine ARM64 di perangkat tanpa root.

## Status fase
- [x] Fase 1: Fondasi Android dan navigasi (lihat `docs/phase-1.md`)
- [ ] Fase 2: Runtime PRoot dan Alpine rootfs
- [x] Fase 3: Terminal GNU Bash
- [x] Fase 4: File manager (lihat `docs/phase-4.md`)
- [x] Fase 5: Process manager dan resource monitor (lihat `docs/phase-5.md`)
- [x] Fase 6: Alpine package manager (kode selesai, menunggu uji perangkat; lihat `docs/phase-6.md`)
- [ ] Fase 7: Python, Node.js, Nginx, Git, SSH
- [ ] Fase 8: Memory Manager
- [ ] Fase 9: Ollama (opsional)
- [ ] Fase 10: Testing, APK, release

## Membuka proyek
1. Buka folder ini di Android Studio (Ladybug atau lebih baru).
2. Tunggu Gradle sync. Android Studio akan membuat Gradle wrapper jika belum ada.
3. Jalankan di perangkat ARM64 dengan Android 8.0 atau lebih baru.
