# TéGé Suara

Studio narasi Android untuk mengubah naskah menjadi audio secara lokal dengan [OmniVoice](https://github.com/k2-fsa/OmniVoice). Kode aplikasi ada di [Aplikasi Android](Aplikasi%20Android). Versi uji 0.1.0 menggunakan CPU ARM64, Android 10 ke atas, dan RAM yang disarankan minimal 8 GB.

## Memulai

1. Pasang APK uji. Buka **Unduh model** melalui Wi-Fi dan baca ketentuan penggunaan. Sediakan sekitar 2 GB ruang kosong. Biarkan aplikasi terbuka saat mengunduh atau membuat suara.
2. Bila unduhan terhenti, pilih **Lanjut unduh**. Jika perlu, gunakan **Impor GGUF** untuk memasukkan kedua berkas di bawah. Aplikasi memeriksa ukuran dan SHA-256 setiap berkas sebelum memakainya.
3. Pilih bahasa Indonesia, karakter suara dan 8 langkah untuk uji singkat. Ketuk **Buat suara**. Coba 16 atau 32 langkah untuk membandingkan hasilnya.
4. Putar dan simpan WAV mono 24 kHz atau SRT melalui pemilih berkas Android. Simpan hasil sebelum membuat narasi berikutnya karena hanya hasil terakhir yang disimpan otomatis. SRT mengikuti waktu mulai dan akhir tiap segmen hasil sintesis. Jeda antarsegmen 200 milidetik.
5. Untuk meniru suara yang telah diizinkan, pilih **Suara referensi**, tentukan salah satu dari tiga profil, lalu impor WAV PCM 16-bit mono atau stereo berdurasi 3–12 detik. Ketik transkrip persisnya. Usahakan suara jernih, satu pembicara tanpa musik. Naskah dan suara tetap di ponsel.

### Berkas untuk impor manual

| Model dari Serveurperso | Ukuran |
| --- | ---: |
| [OmniVoice Q8_0](https://huggingface.co/Serveurperso/OmniVoice-GGUF/resolve/361609388ae572a820d085185bbbe2a2aac4b30e/omnivoice-base-Q8_0.gguf) | 656.395.008 byte |
| [Tokenizer F32](https://huggingface.co/Serveurperso/OmniVoice-GGUF/resolve/361609388ae572a820d085185bbbe2a2aac4b30e/omnivoice-tokenizer-F32.gguf) | 734.300.704 byte |

## Batas versi uji

- Gunakan aplikasi di latar depan. Proses dapat dihentikan Android jika memori menipis. Tombol batalkan menunggu operasi yang sedang berjalan selesai jika operasi tersebut tidak mendukung interupsi.
- RTF dihitung dari waktu total pembuatan dibagi durasi suara. RTF 3 berarti 10 detik audio dibuat dalam 30 detik. Ukur pada perangkat tujuan.
- Pelafalan nama, angka dan singkatan perlu didengarkan kembali. Tuliskan tahun dan singkatan sesuai cara baca. Karakter suara bisa berbeda antarsegmen. Gunakan referensi untuk membantu konsistensi.
- Versi ini belum menyediakan MP3, GPU/Vulkan, penyelarasan per kata atau mesin TTS sistem Android.

## Membangun APK

Gunakan GitHub Actions **TeGe Suara Android** melalui Run workflow atau push perubahan kode Android. Artefak uji disimpan sementara selama satu hari dan tidak masuk Git. Build manual juga menjalankan pengujian model asli di Linux dan pengujian peluncuran di emulator. Mesin disematkan ke commit tertentu di native.sh dan bobot di src/Models.java.

Pada Linux dengan JDK 17+, Android SDK platform 35, Build Tools 35+, Android NDK r27+, Ninja, CMake dan zip, tetapkan ANDROID_HOME dan ANDROID_NDK_HOME. Jalankan dari root repo.

```bash
cd 'Aplikasi Android'
bash native.sh
bash build.sh
```

APK ada di `out/TeGe-Suara.apk`. Kunci uji dibuat lokal di `out/test.jks`. Setiap runner baru menghasilkan kunci berbeda. Untuk memasang build dengan kunci berbeda, ekspor hasil dahulu lalu hapus versi lama. Penghapusan aplikasi juga menghapus profil, data pribadi dan model. Gunakan kunci rilis yang disimpan aman untuk distribusi berkelanjutan.

## Atribusi dan penggunaan

- [OmniVoice, Han Zhu dkk.](https://huggingface.co/k2-fsa/OmniVoice) menggunakan kode Apache-2.0 dan bobot pralatih CC BY-NC. Gunakan model ini hanya untuk keperluan nonkomersial dan dengan izin pemilik suara.
- [OmniVoice.cpp](https://github.com/ServeurpersoCom/omnivoice.cpp) dan [GGML](https://github.com/ServeurpersoCom/ggml) disertakan bersama teks lisensi dalam menu Info.
- Model GGUF berasal dari [Serveurperso](https://huggingface.co/Serveurperso/OmniVoice-GGUF). Ukuran dan sidik berkas dicocokkan dengan katalog [VoiceStudio](https://github.com/debpalash/VoiceStudio/blob/main/mobile/contract/models.json).
