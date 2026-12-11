<div align="center">

# StravaHUD

**Aplikasi Android overlay statistik video Strava ala Insta360, Garmin, GoPro & DJI — 100% Offline, Ringan (~3.7 MB), langsung di HP!**

[![Latest Release](https://img.shields.io/github/v/release/edikurexe/StravaHUD?color=FC4C02&label=Download%20APK&style=for-the-badge)](https://github.com/edikurexe/StravaHUD/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/edikurexe/StravaHUD/releases/latest)
[![Offline](https://img.shields.io/badge/Mode-100%25%20Offline-00E5FF?style=for-the-badge)](#fitur-unggulan)

<br/>

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/images/poster_01_hero.jpg" alt="StravaHUD Hero" width="100%" /><br/>
      <sub><b>Hero Overview &amp; Dual-Arc HUD</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/images/poster_02_hud_styles.jpg" alt="8 Gaya Overlay HUD" width="100%" /><br/>
      <sub><b>8 Pilihan Gaya Overlay Pro</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/images/poster_03_features.jpg" alt="Fitur Unggulan StravaHUD" width="100%" /><br/>
      <sub><b>Fitur Unggulan &amp; Workflow Cepat</b></sub>
    </td>
  </tr>
</table>

</div>

---

## Download APK

Unduh versi terbaru langsung dari halaman **[GitHub Releases](https://github.com/edikurexe/StravaHUD/releases/latest)**:
- **`arm64-v8a`** — Direkomendasikan untuk mayoritas HP Android 64-bit modern (~3.7 MB)
- **`armeabi-v7a`** — Untuk HP Android 32-bit / lawas
- **`universal`** — Kompatibel untuk semua arsitektur perangkat

---

## 14 Pilihan Gaya Overlay (Terpisah: HUD Sepeda & HUD Lari)

### HUD Sepeda (10 Gaya — Cycling & Action Cam)
1. **Pro Peloton / Power Meter** — Grafik kurva **Power Zone (Z1–Z6)** berwarna otomatis sesuai FTP + **Gauge & Kurva Cadence (RPM)** dengan zona ideal (*sweet-spot* 85–95 RPM) ala *Tour de France / Zwift*.
2. **Insta360 Dual-Arc `( )`** — Busur lengkung kiri `(` untuk Heart Rate (warna zona Z1–Z5) & busur lengkung kanan `)` untuk Kecepatan, tengah tetap lega & transparan ala kokpit POV Insta360.
3. **Insta360 Sport** — Speedometer arc melingkar dengan titik glow + kartu kaca transparan, grafik elevasi, & sensor lengkap.
4. **Garmin VIRB Classic** — Dial speedometer analog bulat dengan angka & jarum panjang, pita kompas horizontal bergerak di atas, & bar zona Heart Rate (Z1–Z5).
5. **Garmin Edge / ClimbPro** — Grid kotak data cyclocomp dengan strip kategori + grafik tanjakan **ClimbPro** berwarna otomatis sesuai kemiringan %.
6. **DJI Mimo Action** — Kapsul tipis modern + grafik kecepatan live (*Speed Curve*).
7. **GoPro Quik** — Radial tick dial gauge + tipografi telemetri tegas tanpa kotak berat.
8. **Strava Pro** — Bar statistik atletis dengan aksen khas Strava Orange & grafik elevasi.
9. **Reels / TikTok 9:16** — Tata letak *safe-zone* khusus video vertikal.
10. **Minimal Cinema** — Tipografi bersih transparan tanpa kotak berat.

### HUD Lari / Running (4 Gaya — Road Run, Marathon & Trail)
11. **Garmin Forerunner / COROS** — Ring jam tangan lari dengan busur **HR Zone Z1–Z5**, angka **Pace (`/km`)** besar di tengah, **Avg Pace**, **SPM** (*Steps Per Minute*), & **KM**.
12. **NRC / Strava Aesthetic Run** — Tipografi editorial tebal transparan ala Reels/TikTok lari pagi tanpa kotak berat + garis rute GPS polos.
13. **Marathon Broadcast Ticker** — Bar siaran maraton + **grafik batang KM Split** otomatis, Live Pace, Elapsed Time, & badge HR Zone.
14. **Trail Run / Ultra Pro** — Pace + Grade %, Elevation Gain, grafik tanjakan **ClimbPro** berwarna, & minimap rute gunung.

---

## Fitur Unggulan

- **Import Offline `GPX`, `FIT`, & `TCX`**: Baca file ekspor dari Strava, Garmin, Wahoo, maupun RideComp tanpa login API. Mendukung GPS, Kecepatan, Elevasi, Kemiringan (Grade %), Heart Rate (BPM), Cadence (RPM), Power (Watt), & Kompas — lengkap dengan **Demo Ride** bawaan untuk langsung dicoba.
- **2 Mode Export Hardware-Accelerated (AndroidX Media3)**:
  - **Gabung Video**: Tempel HUD langsung ke video MP4/MOV dengan auto-sync timestamp + fine-tune manual (`±0.2s` s/d `±10s`).
  - **Overlay Polos (CapCut / VN)**: Export video overlay tanpa input video (`9:16`, `16:9`, `1:1`, `720p/1080p`, `30/60 FPS`) dengan pilihan **Hitam (Blend → Filter/Screen)**, **Green Screen**, atau **Blue Screen**.
- **Deteksi Titik Puncak / Highlight Otomatis**: Pin warna di grafik timeline untuk **Max Speed**, **Max HR**, **Max Tanjakan (%)**, **Max Power**, & **Puncak Elevasi** — sekali tap langsung lompat & otomatis mengarahkan potongan klip ke momen terbaik!
- **Potong Awal → Akhir Bebas (`RangeSlider`)**: Geser menit:detik awal & akhir secara presisi (baik di mode Gabung Video maupun Overlay Polos) + tombol geser `-10s / -1s / +1s / +10s`.
- **Minimap Rute Polos Sinkron Timestamp**: Garis putih (belum dilewati) & oranye (sudah dilewati) bertemu presisi di titik GPS bergerak — melayang bersih tanpa kotak hitam (dengan toggle opsional bingkai kotak).
- **Mode Kontras Siang Hari**: Outline gelap di setiap teks/angka, *dark casing* di belakang busur/tick, dan *vignette* gradien halus atas-bawah agar HUD tetap tajam di bawah terik matahari.
- **Kustomisasi Lengkap**: Toggle tiap widget, 6 pilihan warna aksen, satuan `km/h`, `min/km` (lari), atau `mph`, skala ukuran HUD, opasitas kartu, dan batas max dial speedometer.

---

## Cara Pakai Overlay Polos di CapCut / VN

1. Export di StravaHUD menggunakan mode **Overlay Polos** dengan background **Hitam (Blend/Screen)**.
2. Di **CapCut**, masukkan video utama dulu di track atas.
3. Tap menu **Overlay → Tambahkan Overlay** lalu pilih video `StravaHUD_Overlay_...mp4` agar masuk ke track bawah.
4. Tap klip overlay → pilih **Campuran / Gabungkan (Blend) → Filter (Screen)** — background hitam langsung hilang 100% mulus!

---

## Tech Stack
- **Kotlin** + **Jetpack Compose (Material 3)**
- **AndroidX Media3 (`1.6.1`)** — `ExoPlayer` live preview + `Transformer` hardware H.264 video & `BitmapOverlay` rendering
- **Pure-Kotlin Telemetry Parsers** — GPX, TCX, dan binary Garmin FIT protocol parser
- **Signed Release R8 Build** via GitHub Actions CI
