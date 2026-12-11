# StravaHUD

Aplikasi Android untuk membuat video overlay statistik telemetri **Strava** ala **Insta360 Studio** & **GoPro Quik**, langsung di HP dengan akselerasi hardware **Media3**.

## Fitur Utama
- **Import Offline GPX, FIT & TCX**: Mendukung ekspor dari Strava, Garmin, Wahoo, RideComp, dll (termasuk GPS, kecepatan, elevasi, grade %, Heart Rate, Cadence, & Power) + Demo Ride bawaan untuk langsung coba.
- **2 Mode Export**:
  - **Gabung Video**: Tempel HUD langsung ke video MP4/MOV + auto-sync dari timestamp video & fine-tune offset manual (`±0.2s` s/d `±10s`).
  - **Overlay Polos (CapCut / VN)**: Export video overlay tanpa input video dengan background **Hitam (Blend/Screen)**, **Green Screen**, atau **Blue Screen** di rasio `9:16`, `16:9`, atau `1:1` (`30/60 FPS`).
- **5 Preset Gaya HUD**:
  1. `Insta360 Sport` — Arc speedometer + glass pills + mini-map GPS
  2. `GoPro Quik` — Radial tick dial gauge + vector GPS & elevasi
  3. `Strava Pro` — Bold athletic stats bar + Strava orange elevation graph
  4. `Reels / TikTok` — Layout safe-zone khusus video vertikal 9:16
  5. `Minimal Cinema` — Tipografi bersih transparan tanpa kotak berat
- **Kustomisasi Lengkap**: Toggle tiap widget, warna aksen, satuan (`km/h`, `min/km`, `mph`), skala HUD, transparansi kartu, & batas max dial.
- **Ringan di HP Low-End**: Release APK ter-sign dengan R8 minification & hardware Media3 Transformer (tanpa binary FFmpeg raksasa).
