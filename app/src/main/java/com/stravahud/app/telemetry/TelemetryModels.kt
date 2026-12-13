package com.stravahud.app.telemetry

import kotlin.math.abs

/**
 * Active (non-paused) timer interval in Unix epoch milliseconds, typically decoded from
 * FIT Event (msg #21) timer START / STOP_ALL messages.
 */
data class ActiveTimeInterval(
    val startEpochMs: Long,
    val endEpochMs: Long
)

data class RawTelemetryPoint(
    val epochMs: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val elevationM: Double? = null,
    val speedMps: Double? = null,
    val distanceM: Double? = null,
    val gradePercent: Double? = null,
    val heartRateBpm: Int? = null,
    val cadenceRpm: Int? = null,
    val powerWatts: Int? = null,
    val temperatureC: Double? = null
)

data class TelemetryPoint(
    val timeSec: Double,
    val movingTimeSec: Double = timeSec,
    val epochMs: Long,
    val lat: Double,
    val lon: Double,
    val elevationM: Double,
    val speedMps: Double,
    val distanceM: Double,
    val elevationGainM: Double,
    val gradePercent: Double,
    val heartRateBpm: Int?,
    val cadenceRpm: Int?,
    val powerWatts: Int?,
    val avgPowerWatts: Int? = null,
    val maxPowerWatts: Int? = null,
    val avgCadenceRpm: Int? = null,
    val headingDeg: Double,
    val temperatureC: Double?
)

data class TelemetryFrame(
    val timeSec: Double,
    val movingTimeSec: Double = timeSec,
    val epochMs: Long,
    val progress: Float,
    val lat: Double,
    val lon: Double,
    val mapNormX: Float,
    val mapNormY: Float,
    val speedMps: Double,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double,
    val distanceM: Double,
    val elevationM: Double,
    val elevationGainM: Double,
    val gradePercent: Double,
    val heartRateBpm: Int?,
    val cadenceRpm: Int?,
    val powerWatts: Int?,
    val avgPowerWatts: Int? = null,
    val maxPowerWatts: Int? = null,
    val avgCadenceRpm: Int? = null,
    val headingDeg: Double,
    val temperatureC: Double?
) {
    val speedKmh: Double get() = speedMps * 3.6
    val speedMph: Double get() = speedMps * 2.23693629
    val avgSpeedKmh: Double get() = avgSpeedMps * 3.6
    val avgSpeedMph: Double get() = avgSpeedMps * 2.23693629
    val maxSpeedKmh: Double get() = maxSpeedMps * 3.6
    val distanceKm: Double get() = distanceM / 1000.0
    val distanceMiles: Double get() = distanceM / 1609.344

    /** Pace in seconds per km, or null if stationary. */
    val paceSecPerKm: Double? get() = if (speedMps > 0.3) 1000.0 / speedMps else null

    /** Average pace in seconds per km, or null if stationary. */
    val avgPaceSecPerKm: Double? get() = if (avgSpeedMps > 0.3) 1000.0 / avgSpeedMps else null

    /**
     * Running cadence in Steps Per Minute (SPM).
     * Garmin/COROS FIT files often record single-foot cadence (e.g. 88 -> 176 spm),
     * while some apps already export full dual-foot cadence (150-210 spm).
     */
    val runningCadenceSpm: Int?
        get() = cadenceRpm?.let { raw ->
            if (raw in 55..118) raw * 2 else raw
        }
}

data class MapProjection(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
    val cosLat: Double,
    val spanX: Double,
    val spanY: Double,
    val scale: Double,
    val offsetX: Double,
    val offsetY: Double
) {
    fun project(lat: Double, lon: Double): Pair<Float, Float> {
        val x = ((lon - minLon) * cosLat) * scale + offsetX
        val y = (maxLat - lat) * scale + offsetY
        return Pair(x.toFloat().coerceIn(0f, 1f), y.toFloat().coerceIn(0f, 1f))
    }
}

enum class HighlightType(val label: String, val colorHex: Long) {
    MAX_SPEED("Max Speed", 0xFF00E5FF),
    MAX_HR("Max HR", 0xFFFF453A),
    MAX_GRADE("Max Tanjakan", 0xFFFF9F0A),
    MAX_ELEVATION("Puncak Elev", 0xFF30D158),
    MAX_POWER("Max Power", 0xFFFFD60A)
}

data class TrackHighlight(
    val type: HighlightType,
    val timeSec: Double,
    val valueLabel: String,
    val paceLabel: String? = null
)

data class KmSplit(
    val kmIndex: Int,
    val paceSecPerKm: Double,
    val startTimeSec: Double,
    val endTimeSec: Double,
    val avgHrBpm: Int? = null,
    val elevDeltaM: Double = 0.0,
    val isPartial: Boolean = false
)

data class TelemetryTrack(
    val name: String,
    val sourceFormat: String,
    val points: List<TelemetryPoint>,
    val durationSec: Double,
    val movingDurationSec: Double = durationSec,
    val totalDistanceM: Double,
    val maxSpeedMps: Double,
    val avgSpeedMps: Double,
    val minElevationM: Double,
    val maxElevationM: Double,
    val totalElevationGainM: Double,
    val maxPowerWatts: Int = 0,
    val avgPowerWatts: Int = 0,
    val maxCadenceRpm: Int = 0,
    val avgCadenceRpm: Int = 0,
    val hasGps: Boolean,
    val hasHeartRate: Boolean,
    val hasCadence: Boolean,
    val hasPower: Boolean,
    val startEpochMs: Long,
    val mapProjection: MapProjection,
    val mapPoints: List<Pair<Float, Float>>,
    val mapPointTimes: DoubleArray = DoubleArray(0),
    val elevationProfile: FloatArray,
    val gradeProfile: FloatArray = FloatArray(0),
    val speedProfile: FloatArray = FloatArray(0),
    val powerProfile: FloatArray = FloatArray(0),
    val powerRawProfile: FloatArray = FloatArray(0),
    val cadenceProfile: FloatArray = FloatArray(0),
    val cadenceRawProfile: FloatArray = FloatArray(0),
    val highlights: List<TrackHighlight> = emptyList(),
    val kmSplits: List<KmSplit> = emptyList()
) {
    fun sampleAt(timeSecInput: Double): TelemetryFrame {
        if (points.isEmpty()) {
            return TelemetryFrame(
                timeSec = 0.0,
                movingTimeSec = 0.0,
                epochMs = startEpochMs,
                progress = 0f,
                lat = 0.0,
                lon = 0.0,
                mapNormX = 0.5f,
                mapNormY = 0.5f,
                speedMps = 0.0,
                avgSpeedMps = 0.0,
                maxSpeedMps = 0.0,
                distanceM = 0.0,
                elevationM = 0.0,
                elevationGainM = 0.0,
                gradePercent = 0.0,
                heartRateBpm = null,
                cadenceRpm = null,
                powerWatts = null,
                headingDeg = 0.0,
                temperatureC = null
            )
        }

        val t = timeSecInput.coerceIn(0.0, durationSec.coerceAtLeast(0.0))
        if (points.size == 1 || t <= points.first().timeSec) {
            return pointToFrame(points.first(), 0f)
        }
        if (t >= points.last().timeSec) {
            return pointToFrame(points.last(), 1f)
        }

        // Binary search for surrounding trackpoints
        var low = 0
        var high = points.lastIndex
        while (low + 1 < high) {
            val mid = (low + high) ushr 1
            if (points[mid].timeSec <= t) {
                low = mid
            } else {
                high = mid
            }
        }

        val p0 = points[low]
        val p1 = points[high]
        val dt = (p1.timeSec - p0.timeSec).coerceAtLeast(1e-6)
        val f = ((t - p0.timeSec) / dt).coerceIn(0.0, 1.0)

        val lat = lerp(p0.lat, p1.lat, f)
        val lon = lerp(p0.lon, p1.lon, f)
        val (nx, ny) = mapProjection.project(lat, lon)
        val dist = lerp(p0.distanceM, p1.distanceM, f)
        val movingTime = lerp(p0.movingTimeSec, p1.movingTimeSec, f)
        val avgSpd = if (dist > 0.0) {
            val denom = if (movingTime > 0.5) movingTime.coerceAtLeast(1.0) else t.coerceAtLeast(1.0)
            dist / denom
        } else {
            avgSpeedMps
        }

        return TelemetryFrame(
            timeSec = t,
            movingTimeSec = movingTime,
            epochMs = (p0.epochMs + ((p1.epochMs - p0.epochMs) * f).toLong()),
            progress = if (durationSec > 0.0) (t / durationSec).toFloat().coerceIn(0f, 1f) else 0f,
            lat = lat,
            lon = lon,
            mapNormX = nx,
            mapNormY = ny,
            speedMps = lerp(p0.speedMps, p1.speedMps, f),
            avgSpeedMps = avgSpd,
            maxSpeedMps = maxSpeedMps,
            distanceM = dist,
            elevationM = lerp(p0.elevationM, p1.elevationM, f),
            elevationGainM = lerp(p0.elevationGainM, p1.elevationGainM, f),
            gradePercent = lerp(p0.gradePercent, p1.gradePercent, f),
            heartRateBpm = lerpNullableInt(p0.heartRateBpm, p1.heartRateBpm, f),
            cadenceRpm = lerpNullableInt(p0.cadenceRpm, p1.cadenceRpm, f),
            powerWatts = lerpNullableInt(p0.powerWatts, p1.powerWatts, f),
            avgPowerWatts = if (hasPower && avgPowerWatts > 0) avgPowerWatts else null,
            maxPowerWatts = if (hasPower && maxPowerWatts > 0) maxPowerWatts else null,
            avgCadenceRpm = if (hasCadence && avgCadenceRpm > 0) avgCadenceRpm else null,
            headingDeg = lerpAngleDeg(p0.headingDeg, p1.headingDeg, f),
            temperatureC = lerpNullableDouble(p0.temperatureC, p1.temperatureC, f)
        )
    }

    private fun pointToFrame(p: TelemetryPoint, progress: Float): TelemetryFrame {
        val (nx, ny) = mapProjection.project(p.lat, p.lon)
        val effectiveMoving = if (p.movingTimeSec >= 1.0) p.movingTimeSec else p.timeSec
        val avgSpd = if (effectiveMoving > 1.0 && p.distanceM > 0.0) p.distanceM / effectiveMoving else p.speedMps
        return TelemetryFrame(
            timeSec = p.timeSec,
            movingTimeSec = p.movingTimeSec,
            epochMs = p.epochMs,
            progress = progress,
            lat = p.lat,
            lon = p.lon,
            mapNormX = nx,
            mapNormY = ny,
            speedMps = p.speedMps,
            avgSpeedMps = avgSpd,
            maxSpeedMps = maxSpeedMps,
            distanceM = p.distanceM,
            elevationM = p.elevationM,
            elevationGainM = p.elevationGainM,
            gradePercent = p.gradePercent,
            heartRateBpm = p.heartRateBpm,
            cadenceRpm = p.cadenceRpm,
            powerWatts = p.powerWatts,
            avgPowerWatts = if (hasPower && avgPowerWatts > 0) avgPowerWatts else null,
            maxPowerWatts = if (hasPower && maxPowerWatts > 0) maxPowerWatts else null,
            avgCadenceRpm = if (hasCadence && avgCadenceRpm > 0) avgCadenceRpm else null,
            headingDeg = p.headingDeg,
            temperatureC = p.temperatureC
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TelemetryTrack) return false
        return name == other.name &&
            sourceFormat == other.sourceFormat &&
            startEpochMs == other.startEpochMs &&
            points.size == other.points.size &&
            abs(durationSec - other.durationSec) < 1e-3
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + sourceFormat.hashCode()
        result = 31 * result + startEpochMs.hashCode()
        result = 31 * result + points.size
        return result
    }

    companion object {
        private fun lerp(a: Double, b: Double, f: Double): Double = a + (b - a) * f

        private fun lerpNullableInt(a: Int?, b: Int?, f: Double): Int? {
            if (a != null && b != null) return (a + (b - a) * f).toInt()
            return a ?: b
        }

        private fun lerpNullableDouble(a: Double?, b: Double?, f: Double): Double? {
            if (a != null && b != null) return a + (b - a) * f
            return a ?: b
        }

        private fun lerpAngleDeg(a: Double, b: Double, f: Double): Double {
            var diff = ((b - a + 540.0) % 360.0) - 180.0
            if (diff < -180.0) diff += 360.0
            return (a + diff * f + 360.0) % 360.0
        }
    }
}
