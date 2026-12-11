package com.stravahud.app.telemetry

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generates a realistic 3-minute scenic cycling ride (climb, hairpin turns, fast descent,
 * and sprint finish) so users can preview and export HUD overlays immediately on first launch.
 */
object DemoTrackGenerator {

    fun createSampleRide(): TelemetryTrack {
        val totalSeconds = 180
        val startEpochMs = 1749250800000L // Sample morning ride timestamp
        val baseLat = -6.8240
        val baseLon = 107.6180

        val rawPoints = ArrayList<RawTelemetryPoint>(totalSeconds + 1)
        var lat = baseLat
        var lon = baseLon
        var distM = 0.0
        var eleM = 745.0

        for (sec in 0..totalSeconds) {
            val p = sec.toDouble() / totalSeconds // 0..1

            // Realistic speed curve: warm up -> climb -> summit -> fast descent -> sprint finish
            val speedKmh = when {
                p < 0.15 -> 24.0 + (p / 0.15) * 8.0 + sin(sec * 0.3) * 1.2
                p < 0.48 -> {
                    val climbP = (p - 0.15) / 0.33
                    22.0 - sin(climbP * PI) * 6.5 + cos(sec * 0.25) * 0.9
                }
                p < 0.78 -> {
                    val descP = (p - 0.48) / 0.30
                    26.0 + sin(descP * PI) * 24.0 + sin(sec * 0.4) * 1.5
                }
                else -> {
                    val sprintP = (p - 0.78) / 0.22
                    34.0 + sprintP * 14.5 + sin(sec * 0.6) * 1.0
                }
            }.coerceIn(12.0, 54.0)

            val speedMps = speedKmh / 3.6

            // Grade curve: rolling -> 7.5% climb -> -6.8% descent -> flat sprint
            val gradePct = when {
                p < 0.15 -> 1.2 + sin(sec * 0.15) * 1.0
                p < 0.48 -> 4.2 + sin(((p - 0.15) / 0.33) * PI) * 5.2
                p < 0.78 -> -3.5 - sin(((p - 0.48) / 0.30) * PI) * 4.2
                else -> 0.5 + cos(sec * 0.2) * 0.8
            }

            // Sweeping mountain loop heading
            val headingRad = (p * 1.85 * PI) + sin(p * 6.0 * PI) * 0.38

            if (sec > 0) {
                distM += speedMps
                val dNorthM = speedMps * cos(headingRad)
                val dEastM = speedMps * sin(headingRad)
                lat += dNorthM / 111320.0
                lon += dEastM / (111320.0 * cos(Math.toRadians(lat)))
                eleM += (speedMps * (gradePct / 100.0))
            }

            val hr = when {
                p < 0.15 -> 136 + (p * 100).toInt()
                p < 0.48 -> 158 + (sin(((p - 0.15) / 0.33) * PI) * 18).toInt()
                p < 0.78 -> 146 - (sin(((p - 0.48) / 0.30) * PI) * 14).toInt()
                else -> 162 + (((p - 0.78) / 0.22) * 17).toInt()
            }

            val cadence = when {
                p < 0.48 -> 80 + (sin(sec * 0.2) * 5).toInt()
                p < 0.78 -> 92 + (cos(sec * 0.3) * 8).toInt()
                else -> 102 + (sin(sec * 0.5) * 6).toInt()
            }

            val power = when {
                p < 0.15 -> 210 + (sin(sec * 0.3) * 20).toInt()
                p < 0.48 -> 275 + (sin(((p - 0.15) / 0.33) * PI) * 65).toInt()
                p < 0.78 -> 160 + (cos(sec * 0.25) * 35).toInt()
                else -> 320 + (((p - 0.78) / 0.22) * 125).toInt()
            }

            rawPoints.add(
                RawTelemetryPoint(
                    epochMs = startEpochMs + sec * 1000L,
                    lat = lat,
                    lon = lon,
                    elevationM = eleM,
                    speedMps = speedMps,
                    distanceM = distM,
                    gradePercent = gradePct,
                    heartRateBpm = hr,
                    cadenceRpm = cadence,
                    powerWatts = power,
                    temperatureC = 23.0
                )
            )
        }

        return TelemetryProcessor.buildTrack(
            name = "Demo — Lembang Morning Climb",
            sourceFormat = "DEMO",
            rawPoints = rawPoints
        )
    }

    /**
     * Generates a realistic 5.2 km tempo run around GBK Senayan (negative split:
     * Zone 2 warm-up -> Zone 3 steady -> rolling hill -> Zone 4 tempo -> Zone 5 kick finish)
     * with realistic running pace (5:30 -> 4:18 /km), HR zones, and SPM cadence (168-188 spm).
     */
    fun createSampleRun(): TelemetryTrack {
        val totalSeconds = 1520 // ~25 min 20 sec (~5.1 km)
        val stepSec = 4
        val startEpochMs = 1749250800000L
        val baseLat = -6.2186
        val baseLon = 106.8020

        val rawPoints = ArrayList<RawTelemetryPoint>(totalSeconds / stepSec + 2)
        var lat = baseLat
        var lon = baseLon
        var distM = 0.0
        var eleM = 14.0

        var sec = 0
        while (sec <= totalSeconds) {
            val p = sec.toDouble() / totalSeconds

            // Pace (sec/km): 330s (5:30) warm-up -> 306s (5:06) steady -> 318s (5:18) bridge hill
            // -> 286s (4:46) tempo -> 256s (4:16) fast finish kick
            val paceSecPerKm = when {
                p < 0.20 -> 334.0 - (p / 0.20) * 18.0 + sin(sec * 0.08) * 5.0
                p < 0.45 -> 308.0 - sin(((p - 0.20) / 0.25) * PI) * 8.0 + cos(sec * 0.07) * 4.0
                p < 0.65 -> 314.0 + sin(((p - 0.45) / 0.20) * PI) * 14.0 + sin(sec * 0.09) * 4.0
                p < 0.85 -> 292.0 - ((p - 0.65) / 0.20) * 14.0 + cos(sec * 0.1) * 3.5
                else -> 276.0 - ((p - 0.85) / 0.15) * 22.0 + sin(sec * 0.12) * 3.0
            }.coerceIn(245.0, 360.0)

            val speedMps = 1000.0 / paceSecPerKm

            // Gentle city + overpass/park hill elevation profile
            val gradePct = when {
                p < 0.42 -> 0.4 + sin(sec * 0.03) * 0.9
                p < 0.56 -> 3.2 + sin(((p - 0.42) / 0.14) * PI) * 3.6
                p < 0.68 -> -2.6 - sin(((p - 0.56) / 0.12) * PI) * 2.8
                else -> 0.3 + cos(sec * 0.04) * 0.7
            }

            // Scenic stadium + city park loop
            val headingRad = (p * 2.0 * PI) + sin(p * 4.0 * PI) * 0.42

            if (sec > 0) {
                val stepDist = speedMps * stepSec
                distM += stepDist
                val dNorthM = stepDist * cos(headingRad)
                val dEastM = stepDist * sin(headingRad)
                lat += dNorthM / 111320.0
                lon += dEastM / (111320.0 * cos(Math.toRadians(lat)))
                eleM += stepDist * (gradePct / 100.0)
            }

            // Realistic HR progression across Z2 -> Z3 -> Z4 -> Z5
            val hr = when {
                p < 0.20 -> 128 + (p / 0.20 * 12).toInt()
                p < 0.45 -> 140 + (((p - 0.20) / 0.25) * 12).toInt()
                p < 0.65 -> 152 + (sin(((p - 0.45) / 0.20) * PI) * 14).toInt()
                p < 0.85 -> 162 + (((p - 0.65) / 0.20) * 10).toInt()
                else -> 172 + (((p - 0.85) / 0.15) * 12).toInt()
            }

            // Realistic running cadence (SPM)
            val spm = when {
                p < 0.20 -> 168 + (sin(sec * 0.05) * 2).toInt()
                p < 0.65 -> 174 + (cos(sec * 0.06) * 3).toInt()
                p < 0.85 -> 179 + (sin(sec * 0.08) * 3).toInt()
                else -> 185 + (cos(sec * 0.1) * 3).toInt()
            }

            val runningPower = when {
                p < 0.20 -> 225 + (sin(sec * 0.06) * 10).toInt()
                p < 0.65 -> 255 + (sin(((p - 0.20) / 0.45) * PI) * 32).toInt()
                else -> 285 + (((p - 0.65) / 0.35) * 45).toInt()
            }

            rawPoints.add(
                RawTelemetryPoint(
                    epochMs = startEpochMs + sec * 1000L,
                    lat = lat,
                    lon = lon,
                    elevationM = eleM,
                    speedMps = speedMps,
                    distanceM = distM,
                    gradePercent = gradePct,
                    heartRateBpm = hr,
                    cadenceRpm = spm,
                    powerWatts = runningPower,
                    temperatureC = 26.0
                )
            )
            sec += stepSec
        }

        return TelemetryProcessor.buildTrack(
            name = "Demo — GBK 5K Tempo Run",
            sourceFormat = "DEMO",
            rawPoints = rawPoints
        )
    }
}
