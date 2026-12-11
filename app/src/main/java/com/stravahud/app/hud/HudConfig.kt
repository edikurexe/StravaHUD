package com.stravahud.app.hud

import android.graphics.Color

enum class SportCategory(val title: String, val subtitle: String) {
    CYCLING("HUD Sepeda", "Gowes · Road · MTB · Action Cam"),
    RUNNING("HUD Lari", "Road Run · Marathon · Trail")
}

enum class HudPreset(
    val title: String,
    val subtitle: String,
    val category: SportCategory
) {
    // --- CYCLING / ACTION-CAM PRESETS ---
    PRO_PELOTON_POWER(
        "Pro Peloton / Power Meter",
        "Grafik kurva Power Zone (Z1–Z6) + gauge & kurva Cadence RPM ala Tour de France / Zwift",
        SportCategory.CYCLING
    ),
    INSTA360_DUAL_ARC(
        "Insta360 Dual-Arc ( )",
        "Busur kiri ( HR & busur kanan ) Speed ala kokpit Insta360",
        SportCategory.CYCLING
    ),
    INSTA360_SPORT(
        "Insta360 Sport",
        "Arc speedometer + glass telemetry & GPS map",
        SportCategory.CYCLING
    ),
    GARMIN_VIRB(
        "Garmin VIRB Classic",
        "Dial jarum berangka + kompas pita atas + HR zone",
        SportCategory.CYCLING
    ),
    GARMIN_EDGE_CLIMBPRO(
        "Garmin Edge / ClimbPro",
        "Grid cyclocomp + grafik tanjakan berwarna ClimbPro",
        SportCategory.CYCLING
    ),
    DJI_MIMO(
        "DJI Mimo Action",
        "Kapsul tipis modern + grafik kecepatan live",
        SportCategory.CYCLING
    ),
    GOPRO_TELEMETRY(
        "GoPro Quik",
        "Radial dial gauge + vector GPS & terrain",
        SportCategory.CYCLING
    ),
    STRAVA_PRO(
        "Strava Pro",
        "Bold Strava stats + elevation graph & route",
        SportCategory.CYCLING
    ),
    REELS_VERTICAL(
        "Reels / TikTok",
        "Safe-zone layout khusus video vertikal 9:16",
        SportCategory.CYCLING
    ),
    MINIMAL_CINEMA(
        "Minimal Cinema",
        "Tipografi bersih transparan tanpa kotak berat",
        SportCategory.CYCLING
    ),

    // --- RUNNING PRESETS ---
    GARMIN_FORERUNNER(
        "Garmin Forerunner / COROS",
        "Ring jam tangan lari + busur HR Zone Z1–Z5, Pace besar, SPM & KM",
        SportCategory.RUNNING
    ),
    NRC_AESTHETIC_RUN(
        "NRC / Strava Aesthetic Run",
        "Tipografi editorial transparan viral Reels/TikTok + rute GPS polos",
        SportCategory.RUNNING
    ),
    MARATHON_BROADCAST(
        "Marathon Broadcast Ticker",
        "Bar siaran maraton + grafik batang KM Split, Live Pace & HR Zone",
        SportCategory.RUNNING
    ),
    TRAIL_RUN_PRO(
        "Trail Run / Ultra Pro",
        "Pace + Grade %, Elevation Gain, profil tanjakan gunung & minimap",
        SportCategory.RUNNING
    );

    val isRunning: Boolean get() = category == SportCategory.RUNNING
}

enum class SpeedUnit(val label: String, val shortSpeed: String, val shortDist: String, val shortElev: String) {
    METRIC_KMH("km/h (Cycling)", "KM/H", "KM", "M"),
    PACE_MIN_KM("min/km (Run)", "MIN/KM", "KM", "M"),
    IMPERIAL_MPH("mph (Imperial)", "MPH", "MI", "FT")
}

enum class AccentPalette(val label: String, val colorInt: Int) {
    STRAVA_ORANGE("Strava Orange", Color.parseColor("#FC4C02")),
    INSTA_CYAN("Insta Cyan", Color.parseColor("#00E5FF")),
    GOPRO_BLUE("GoPro Blue", Color.parseColor("#2979FF")),
    RACING_RED("Racing Red", Color.parseColor("#FF2D55")),
    NEON_AMBER("Solar Amber", Color.parseColor("#FFB300")),
    PURE_WHITE("Pure White", Color.parseColor("#FFFFFF"))
}

enum class OverlayBackgroundMode(val label: String, val hint: String, val bgColorInt: Int) {
    GREEN_SCREEN("Green Screen", "Chroma Key di CapCut / VN", Color.parseColor("#00FF00")),
    BLACK_SCREEN("Hitam (Blend/Screen)", "Blend -> Filter/Screen di CapCut (paling mulus!)", Color.parseColor("#000000")),
    BLUE_SCREEN("Blue Screen", "Alternatif Chroma Key", Color.parseColor("#0000FF"))
}

enum class ExportResolution(val label: String, val width: Int, val height: Int) {
    PORTRAIT_1080("9:16 Full HD (1080×1920)", 1080, 1920),
    LANDSCAPE_1080("16:9 Full HD (1920×1080)", 1920, 1080),
    SQUARE_1080("1:1 Square (1080×1080)", 1080, 1080),
    PORTRAIT_720("9:16 Fast HD (720×1280)", 720, 1280),
    LANDSCAPE_720("16:9 Fast HD (1280×720)", 1280, 720)
}

enum class AppMode(val title: String) {
    VIDEO_OVERLAY("Gabung Video"),
    STANDALONE_OVERLAY("Overlay Polos")
}

enum class GraphMetricMode(val label: String) {
    AUTO("Otomatis"),
    ELEVATION("Elevasi"),
    POWER("Power (W)"),
    CADENCE("Cadence"),
    SPEED("Speed")
}

data class HudConfig(
    val preset: HudPreset = HudPreset.INSTA360_SPORT,
    val unit: SpeedUnit = SpeedUnit.METRIC_KMH,
    val accent: AccentPalette = AccentPalette.STRAVA_ORANGE,
    val showSpeedometer: Boolean = true,
    val showMiniMap: Boolean = true,
    val showElevationGraph: Boolean = true,
    val showBiometrics: Boolean = true,
    val showTripStats: Boolean = true,
    val showCompassClock: Boolean = true,
    val scale: Float = 1.0f,
    val cardOpacity: Float = 0.72f,
    val maxGaugeSpeedKmh: Float = 60f,
    val highContrastDaylight: Boolean = true,
    val daylightScrim: Boolean = true,
    val showMiniMapCard: Boolean = false,
    val graphMetricMode: GraphMetricMode = GraphMetricMode.AUTO,
    val ftpWatts: Int = 250
)
