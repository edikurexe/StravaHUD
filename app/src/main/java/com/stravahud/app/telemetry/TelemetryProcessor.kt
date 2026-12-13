package com.stravahud.app.telemetry

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object TelemetryProcessor {

    private const val EARTH_RADIUS_M = 6371000.0

    fun loadFromUri(context: Context, uri: Uri): TelemetryTrack {
        val fileName = resolveFileName(context, uri) ?: "Activity"
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Tidak bisa membuka file telemetri")

        if (bytes.isEmpty()) {
            throw IllegalArgumentException("File kosong")
        }

        val ext = fileName.substringAfterLast('.', "").lowercase()
        var activeIntervals: List<ActiveTimeInterval> = emptyList()
        val (format, trackName, rawPoints) = when {
            ext == "fit" || FitParser.isFitHeader(bytes) -> {
                val res = FitParser.parse(bytes)
                activeIntervals = res.activeIntervals
                Triple("FIT", res.trackName ?: fileName.substringBeforeLast('.'), res.points)
            }

            ext == "tcx" || looksLikeTcx(bytes) -> {
                val res = TcxParser.parse(ByteArrayInputStream(bytes))
                Triple("TCX", res.trackName ?: fileName.substringBeforeLast('.'), res.points)
            }

            else -> {
                val res = GpxParser.parse(ByteArrayInputStream(bytes))
                Triple("GPX", res.trackName ?: fileName.substringBeforeLast('.'), res.points)
            }
        }

        if (rawPoints.size < 2) {
            throw IllegalArgumentException("Data GPS/telemetri terlalu sedikit (minimal 2 titik)")
        }

        return buildTrack(
            name = trackName.ifBlank { "Strava Activity" },
            sourceFormat = format,
            rawPoints = rawPoints,
            activeIntervals = activeIntervals
        )
    }

    fun buildTrack(
        name: String,
        sourceFormat: String,
        rawPoints: List<RawTelemetryPoint>,
        activeIntervals: List<ActiveTimeInterval> = emptyList()
    ): TelemetryTrack {
        val sorted = rawPoints.sortedBy { it.epochMs }
        val startEpochMs = sorted.first().epochMs
        val mergedActiveIntervals = mergeActiveIntervalsSec(activeIntervals, startEpochMs)

        var lastLat = sorted.firstNotNullOfOrNull { it.lat } ?: 0.0
        var lastLon = sorted.firstNotNullOfOrNull { it.lon } ?: 0.0
        var lastEle = sorted.firstNotNullOfOrNull { it.elevationM } ?: 0.0
        val hasGps = sorted.any { it.lat != null && it.lon != null }

        val n = sorted.size
        val times = DoubleArray(n)
        val movingTimes = DoubleArray(n)
        val lats = DoubleArray(n)
        val lons = DoubleArray(n)
        val eles = DoubleArray(n)
        val dists = DoubleArray(n)
        val rawSpeeds = DoubleArray(n)
        val rawGrades = DoubleArray(n)
        val headings = DoubleArray(n)
        val elevGains = DoubleArray(n)

        var cumDist = 0.0
        var cumMoving = 0.0
        var activeIvCursor = 0
        var cumGain = 0.0
        var lastGainRefEle = lastEle
        var lastHeading = 0.0

        for (i in 0 until n) {
            val r = sorted[i]
            val tSec = if (i == 0) 0.0 else max(times[i - 1], (r.epochMs - startEpochMs) / 1000.0)
            times[i] = tSec

            val lat = r.lat ?: lastLat
            val lon = r.lon ?: lastLon
            val ele = r.elevationM ?: lastEle
            lats[i] = lat
            lons[i] = lon
            eles[i] = ele

            if (i > 0) {
                val stepDist = if (r.distanceM != null && r.distanceM >= cumDist) {
                    r.distanceM - cumDist
                } else if (hasGps) {
                    haversineMeters(lastLat, lastLon, lat, lon)
                } else {
                    0.0
                }
                cumDist = r.distanceM?.coerceAtLeast(cumDist) ?: (cumDist + stepDist)

                val tPrev = times[i - 1]
                val dt = (tSec - tPrev).coerceAtLeast(0.0)
                val computedSpd = if (dt > 0.05) stepDist / dt else 0.0
                rawSpeeds[i] = (r.speedMps ?: computedSpd).coerceIn(0.0, 45.0)

                val stepMoving = if (dt <= 0.0) {
                    0.0
                } else if (mergedActiveIntervals.isNotEmpty()) {
                    while (activeIvCursor < mergedActiveIntervals.size &&
                        mergedActiveIntervals[activeIvCursor].second <= tPrev
                    ) {
                        activeIvCursor++
                    }
                    var overlap = 0.0
                    var k = activeIvCursor
                    while (k < mergedActiveIntervals.size && mergedActiveIntervals[k].first < tSec) {
                        val lo = max(mergedActiveIntervals[k].first, tPrev)
                        val hi = min(mergedActiveIntervals[k].second, tSec)
                        if (hi > lo) overlap += (hi - lo)
                        k++
                    }
                    // Guard against un-evented long pauses inside a running FIT timer
                    if (overlap > 15.0 && dt > 15.0 && (stepDist / dt) < 0.5) 0.0 else overlap
                } else {
                    val stepSpd = stepDist / dt
                    val recSpd = r.speedMps ?: stepSpd
                    if (dt > 10.0) {
                        if (dt <= 60.0 && stepSpd >= 0.8) dt else 0.0
                    } else {
                        if (stepSpd >= 0.35 || recSpd >= 0.45) dt else 0.0
                    }
                }
                cumMoving += stepMoving

                if (hasGps && stepDist > 0.8) {
                    lastHeading = computeBearingDeg(lastLat, lastLon, lat, lon)
                }

                // Elevation gain with 1.5m hysteresis to suppress GPS altitude jitter
                val deltaEle = ele - lastGainRefEle
                if (deltaEle >= 1.5) {
                    cumGain += deltaEle
                    lastGainRefEle = ele
                } else if (deltaEle <= -1.5) {
                    lastGainRefEle = ele
                }
            } else {
                rawSpeeds[i] = (r.speedMps ?: 0.0).coerceIn(0.0, 45.0)
            }

            dists[i] = cumDist
            movingTimes[i] = cumMoving
            elevGains[i] = cumGain
            headings[i] = lastHeading
            lastLat = lat
            lastLon = lon
            lastEle = ele
        }

        // Smooth speed with small 3-point weighted window so dial doesn't jitter
        val smoothSpeeds = DoubleArray(n)
        for (i in 0 until n) {
            var sum = 0.0
            var wSum = 0.0
            for (k in (i - 2).coerceAtLeast(0)..(i + 2).coerceAtMost(n - 1)) {
                val w = 3.0 - kotlin.math.abs(k - i)
                sum += rawSpeeds[k] * w
                wSum += w
            }
            smoothSpeeds[i] = if (wSum > 0.0) sum / wSum else rawSpeeds[i]
        }

        // Compute smoothed gradient (%) over ~30m horizontal window (or use FIT grade if available)
        for (i in 0 until n) {
            val fitGrade = sorted[i].gradePercent
            if (fitGrade != null) {
                rawGrades[i] = fitGrade.coerceIn(-30.0, 35.0)
            } else {
                var back = i
                while (back > 0 && (dists[i] - dists[back]) < 25.0) back--
                var fwd = i
                while (fwd < n - 1 && (dists[fwd] - dists[i]) < 25.0) fwd++
                val dDist = dists[fwd] - dists[back]
                val dEle = eles[fwd] - eles[back]
                rawGrades[i] = if (dDist >= 10.0) ((dEle / dDist) * 100.0).coerceIn(-30.0, 35.0) else 0.0
            }
        }

        val points = ArrayList<TelemetryPoint>(n)
        var maxSpeed = 0.0
        var minEle = Double.MAX_VALUE
        var maxEle = -Double.MAX_VALUE
        var hasHr = false
        var hasCad = false
        var hasPower = false
        var maxPower = 0
        var powerSum = 0L
        var powerCount = 0
        var maxCadence = 0
        var cadenceSum = 0L
        var cadenceCount = 0

        for (i in 0 until n) {
            val r = sorted[i]
            val spd = smoothSpeeds[i]
            val ele = eles[i]
            if (spd > maxSpeed) maxSpeed = spd
            if (ele < minEle) minEle = ele
            if (ele > maxEle) maxEle = ele
            if (r.heartRateBpm != null) hasHr = true
            if (r.cadenceRpm != null) {
                hasCad = true
                if (r.cadenceRpm > maxCadence) maxCadence = r.cadenceRpm
                if (r.cadenceRpm > 0) {
                    cadenceSum += r.cadenceRpm
                    cadenceCount++
                }
            }
            if (r.powerWatts != null) {
                hasPower = true
                if (r.powerWatts > maxPower) maxPower = r.powerWatts
                if (r.powerWatts > 0) {
                    powerSum += r.powerWatts
                    powerCount++
                }
            }

            points.add(
                TelemetryPoint(
                    timeSec = times[i],
                    movingTimeSec = movingTimes[i],
                    epochMs = r.epochMs,
                    lat = lats[i],
                    lon = lons[i],
                    elevationM = ele,
                    speedMps = spd,
                    distanceM = dists[i],
                    elevationGainM = elevGains[i],
                    gradePercent = rawGrades[i],
                    heartRateBpm = r.heartRateBpm,
                    cadenceRpm = r.cadenceRpm,
                    powerWatts = r.powerWatts,
                    headingDeg = headings[i],
                    temperatureC = r.temperatureC
                )
            )
        }

        if (minEle == Double.MAX_VALUE) {
            minEle = 0.0
            maxEle = 0.0
        }

        val durationSec = points.last().timeSec.coerceAtLeast(1.0)
        val movingDurationSec = if (cumMoving >= 1.0) cumMoving else durationSec
        val totalDistanceM = points.last().distanceM
        val avgSpeed = totalDistanceM / movingDurationSec

        val avgPower = if (powerCount > 0) (powerSum / powerCount).toInt() else 0
        val avgCadence = if (cadenceCount > 0) (cadenceSum / cadenceCount).toInt() else 0

        val projection = computeMapProjection(lats, lons)
        val (mapPoints, mapPointTimes) = downsampleMapPoints(lats, lons, times, projection, maxCount = 320)
        val elevProfile = buildElevationProfile(points, minEle, maxEle, sampleCount = 160)
        val gradeProfile = buildGradeProfile(points, sampleCount = 160)
        val speedProfile = buildSpeedProfile(points, maxSpeed, sampleCount = 160)
        val (powerProfile, powerRawProfile) = if (hasPower) {
            buildPowerProfiles(points, maxPower, sampleCount = 160)
        } else {
            Pair(FloatArray(0), FloatArray(0))
        }
        val (cadenceProfile, cadenceRawProfile) = if (hasCad) {
            buildCadenceProfiles(points, maxCadence, sampleCount = 160)
        } else {
            Pair(FloatArray(0), FloatArray(0))
        }
        val highlights = detectHighlights(points)
        val kmSplits = computeKmSplits(points)

        return TelemetryTrack(
            name = name,
            sourceFormat = sourceFormat,
            points = points,
            durationSec = durationSec,
            movingDurationSec = movingDurationSec,
            totalDistanceM = totalDistanceM,
            maxSpeedMps = maxSpeed,
            avgSpeedMps = avgSpeed,
            minElevationM = minEle,
            maxElevationM = maxEle,
            totalElevationGainM = points.last().elevationGainM,
            maxPowerWatts = maxPower,
            avgPowerWatts = avgPower,
            maxCadenceRpm = maxCadence,
            avgCadenceRpm = avgCadence,
            hasGps = hasGps,
            hasHeartRate = hasHr,
            hasCadence = hasCad,
            hasPower = hasPower,
            startEpochMs = startEpochMs,
            mapProjection = projection,
            mapPoints = mapPoints,
            mapPointTimes = mapPointTimes,
            elevationProfile = elevProfile,
            gradeProfile = gradeProfile,
            speedProfile = speedProfile,
            powerProfile = powerProfile,
            powerRawProfile = powerRawProfile,
            cadenceProfile = cadenceProfile,
            cadenceRawProfile = cadenceRawProfile,
            highlights = highlights,
            kmSplits = kmSplits
        )
    }

    private fun computeMapProjection(lats: DoubleArray, lons: DoubleArray): MapProjection {
        var minLat = Double.MAX_VALUE
        var maxLat = -Double.MAX_VALUE
        var minLon = Double.MAX_VALUE
        var maxLon = -Double.MAX_VALUE
        for (i in lats.indices) {
            // Skip uninitialized (0, 0) GPS points when computing map bounds
            if (lats[i] == 0.0 && lons[i] == 0.0) continue
            if (lats[i] < minLat) minLat = lats[i]
            if (lats[i] > maxLat) maxLat = lats[i]
            if (lons[i] < minLon) minLon = lons[i]
            if (lons[i] > maxLon) maxLon = lons[i]
        }
        if (minLat == Double.MAX_VALUE) {
            minLat = 0.0; maxLat = 0.0; minLon = 0.0; maxLon = 0.0
        }
        val avgLat = (minLat + maxLat) * 0.5
        val cosLat = cos(avgLat * PI / 180.0).coerceAtLeast(0.1)
        val spanX = ((maxLon - minLon) * cosLat).coerceAtLeast(1e-6)
        val spanY = (maxLat - minLat).coerceAtLeast(1e-6)
        val maxSpan = max(spanX, spanY)
        val pad = 0.08
        val usable = 1.0 - pad * 2.0
        val scale = usable / maxSpan
        val offsetX = (1.0 - spanX * scale) * 0.5
        val offsetY = (1.0 - spanY * scale) * 0.5
        return MapProjection(
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
            cosLat = cosLat,
            spanX = spanX,
            spanY = spanY,
            scale = scale,
            offsetX = offsetX,
            offsetY = offsetY
        )
    }

    private fun downsampleMapPoints(
        lats: DoubleArray,
        lons: DoubleArray,
        times: DoubleArray,
        projection: MapProjection,
        maxCount: Int
    ): Pair<List<Pair<Float, Float>>, DoubleArray> {
        val validIndices = IntArray(lats.size)
        var validCount = 0
        for (i in lats.indices) {
            if (lats[i] != 0.0 || lons[i] != 0.0) {
                validIndices[validCount++] = i
            }
        }
        if (validCount == 0) return Pair(emptyList(), DoubleArray(0))
        if (validCount <= maxCount) {
            val pts = ArrayList<Pair<Float, Float>>(validCount)
            val ptTimes = DoubleArray(validCount)
            for (k in 0 until validCount) {
                val idx = validIndices[k]
                pts.add(projection.project(lats[idx], lons[idx]))
                ptTimes[k] = times[idx]
            }
            return Pair(pts, ptTimes)
        }
        val pts = ArrayList<Pair<Float, Float>>(maxCount)
        val ptTimes = DoubleArray(maxCount)
        val step = (validCount - 1).toDouble() / (maxCount - 1)
        for (i in 0 until maxCount) {
            val k = min(validCount - 1, (i * step).toInt())
            val idx = validIndices[k]
            pts.add(projection.project(lats[idx], lons[idx]))
            ptTimes[i] = times[idx]
        }
        return Pair(pts, ptTimes)
    }

    private fun buildElevationProfile(
        points: List<TelemetryPoint>,
        minEle: Double,
        maxEle: Double,
        sampleCount: Int
    ): FloatArray {
        val arr = FloatArray(sampleCount)
        val span = (maxEle - minEle).coerceAtLeast(10.0)
        val maxTime = points.last().timeSec.coerceAtLeast(1.0)
        var cursor = 0
        for (i in 0 until sampleCount) {
            val t = (i.toDouble() / (sampleCount - 1)) * maxTime
            while (cursor < points.lastIndex - 1 && points[cursor + 1].timeSec < t) {
                cursor++
            }
            val ele = points[cursor].elevationM
            arr[i] = ((ele - minEle) / span).toFloat().coerceIn(0f, 1f)
        }
        return arr
    }

    private fun buildGradeProfile(
        points: List<TelemetryPoint>,
        sampleCount: Int
    ): FloatArray {
        val arr = FloatArray(sampleCount)
        val maxTime = points.last().timeSec.coerceAtLeast(1.0)
        var cursor = 0
        for (i in 0 until sampleCount) {
            val t = (i.toDouble() / (sampleCount - 1)) * maxTime
            while (cursor < points.lastIndex - 1 && points[cursor + 1].timeSec < t) {
                cursor++
            }
            arr[i] = points[cursor].gradePercent.toFloat()
        }
        return arr
    }

    private fun buildSpeedProfile(
        points: List<TelemetryPoint>,
        maxSpeedMps: Double,
        sampleCount: Int
    ): FloatArray {
        val arr = FloatArray(sampleCount)
        val ceiling = maxSpeedMps.coerceAtLeast(5.0)
        val maxTime = points.last().timeSec.coerceAtLeast(1.0)
        var cursor = 0
        for (i in 0 until sampleCount) {
            val t = (i.toDouble() / (sampleCount - 1)) * maxTime
            while (cursor < points.lastIndex - 1 && points[cursor + 1].timeSec < t) {
                cursor++
            }
            arr[i] = (points[cursor].speedMps / ceiling).toFloat().coerceIn(0f, 1f)
        }
        return arr
    }

    private fun buildPowerProfiles(
        points: List<TelemetryPoint>,
        maxPowerWatts: Int,
        sampleCount: Int
    ): Pair<FloatArray, FloatArray> {
        val norm = FloatArray(sampleCount)
        val raw = FloatArray(sampleCount)
        val ceiling = maxPowerWatts.coerceAtLeast(150).toFloat()
        val maxTime = points.last().timeSec.coerceAtLeast(1.0)
        var cursor = 0
        var lastKnown = 0f
        for (i in 0 until sampleCount) {
            val t = (i.toDouble() / (sampleCount - 1)) * maxTime
            while (cursor < points.lastIndex - 1 && points[cursor + 1].timeSec < t) {
                cursor++
            }
            val pwr = points[cursor].powerWatts?.toFloat() ?: lastKnown
            lastKnown = pwr
            raw[i] = pwr
            norm[i] = (pwr / ceiling).coerceIn(0f, 1f)
        }
        return Pair(norm, raw)
    }

    private fun buildCadenceProfiles(
        points: List<TelemetryPoint>,
        maxCadenceRpm: Int,
        sampleCount: Int
    ): Pair<FloatArray, FloatArray> {
        val norm = FloatArray(sampleCount)
        val raw = FloatArray(sampleCount)
        val ceiling = maxCadenceRpm.coerceAtLeast(110).toFloat()
        val maxTime = points.last().timeSec.coerceAtLeast(1.0)
        var cursor = 0
        var lastKnown = 0f
        for (i in 0 until sampleCount) {
            val t = (i.toDouble() / (sampleCount - 1)) * maxTime
            while (cursor < points.lastIndex - 1 && points[cursor + 1].timeSec < t) {
                cursor++
            }
            val cad = points[cursor].cadenceRpm?.toFloat() ?: lastKnown
            lastKnown = cad
            raw[i] = cad
            norm[i] = (cad / ceiling).coerceIn(0f, 1f)
        }
        return Pair(norm, raw)
    }

    private fun detectHighlights(points: List<TelemetryPoint>): List<TrackHighlight> {
        if (points.isEmpty()) return emptyList()
        val list = mutableListOf<TrackHighlight>()

        // 1. Max Speed / Fastest Pace
        val maxSpdPt = points.maxByOrNull { it.speedMps }
        if (maxSpdPt != null && maxSpdPt.speedMps > 0.5) {
            val paceSec = (1000.0 / maxSpdPt.speedMps).toInt()
            val paceStr = String.format(java.util.Locale.US, "%d:%02d /km", paceSec / 60, paceSec % 60)
            list.add(
                TrackHighlight(
                    type = HighlightType.MAX_SPEED,
                    timeSec = maxSpdPt.timeSec,
                    valueLabel = String.format(java.util.Locale.US, "%.1f km/h", maxSpdPt.speedMps * 3.6),
                    paceLabel = paceStr
                )
            )
        }

        // 2. Max Heart Rate
        val maxHrPt = points.filter { it.heartRateBpm != null }.maxByOrNull { it.heartRateBpm ?: 0 }
        if (maxHrPt?.heartRateBpm != null) {
            list.add(
                TrackHighlight(
                    type = HighlightType.MAX_HR,
                    timeSec = maxHrPt.timeSec,
                    valueLabel = "${maxHrPt.heartRateBpm} BPM"
                )
            )
        }

        // 3. Max Gradient (steepest climb)
        val maxGradePt = points.maxByOrNull { it.gradePercent }
        if (maxGradePt != null && maxGradePt.gradePercent >= 1.0) {
            list.add(
                TrackHighlight(
                    type = HighlightType.MAX_GRADE,
                    timeSec = maxGradePt.timeSec,
                    valueLabel = String.format(java.util.Locale.US, "+%.1f%%", maxGradePt.gradePercent)
                )
            )
        }

        // 4. Max Power
        val maxPwrPt = points.filter { it.powerWatts != null }.maxByOrNull { it.powerWatts ?: 0 }
        if (maxPwrPt?.powerWatts != null && maxPwrPt.powerWatts > 0) {
            list.add(
                TrackHighlight(
                    type = HighlightType.MAX_POWER,
                    timeSec = maxPwrPt.timeSec,
                    valueLabel = "${maxPwrPt.powerWatts}W"
                )
            )
        }

        // 5. Highest Elevation Peak
        val maxElePt = points.maxByOrNull { it.elevationM }
        if (maxElePt != null && maxElePt.elevationM > 1.0) {
            list.add(
                TrackHighlight(
                    type = HighlightType.MAX_ELEVATION,
                    timeSec = maxElePt.timeSec,
                    valueLabel = "${kotlin.math.round(maxElePt.elevationM).toInt()} m"
                )
            )
        }

        return list
    }

    private fun computeKmSplits(points: List<TelemetryPoint>): List<KmSplit> {
        if (points.size < 2) return emptyList()
        val splits = mutableListOf<KmSplit>()
        var nextKm = 1
        var splitStartTime = points.first().timeSec
        var splitStartMovingTime = points.first().movingTimeSec
        var splitStartEle = points.first().elevationM
        var splitStartDist = points.first().distanceM
        var hrSum = 0L
        var hrCount = 0

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val cur = points[i]
            cur.heartRateBpm?.let {
                hrSum += it
                hrCount++
            }

            while (cur.distanceM >= nextKm * 1000.0 && nextKm <= 100) {
                val targetDist = nextKm * 1000.0
                val segDist = (cur.distanceM - prev.distanceM).coerceAtLeast(1e-6)
                val frac = ((targetDist - prev.distanceM) / segDist).coerceIn(0.0, 1.0)
                val crossTime = prev.timeSec + (cur.timeSec - prev.timeSec) * frac
                val crossMovingTime = prev.movingTimeSec + (cur.movingTimeSec - prev.movingTimeSec) * frac
                val crossEle = prev.elevationM + (cur.elevationM - prev.elevationM) * frac
                val rawMovingDur = crossMovingTime - splitStartMovingTime
                val splitDur = (if (rawMovingDur > 0.5) rawMovingDur else (crossTime - splitStartTime)).coerceAtLeast(1.0)
                val kmDist = (targetDist - splitStartDist).coerceAtLeast(1.0)
                val paceSecPerKm = splitDur / (kmDist / 1000.0)

                splits.add(
                    KmSplit(
                        kmIndex = nextKm,
                        paceSecPerKm = paceSecPerKm.coerceIn(120.0, 1800.0),
                        startTimeSec = splitStartTime,
                        endTimeSec = crossTime,
                        avgHrBpm = if (hrCount > 0) (hrSum / hrCount).toInt() else null,
                        elevDeltaM = crossEle - splitStartEle,
                        isPartial = false
                    )
                )

                splitStartTime = crossTime
                splitStartMovingTime = crossMovingTime
                splitStartEle = crossEle
                splitStartDist = targetDist
                hrSum = 0L
                hrCount = 0
                nextKm++
            }
        }

        // Include final partial split if runner covered at least 200m into the next km
        val last = points.last()
        val remDist = last.distanceM - splitStartDist
        val rawRemMoving = last.movingTimeSec - splitStartMovingTime
        val remDur = if (rawRemMoving > 0.5) rawRemMoving else (last.timeSec - splitStartTime)
        if (remDist >= 200.0 && remDur >= 10.0) {
            val paceSecPerKm = remDur / (remDist / 1000.0)
            splits.add(
                KmSplit(
                    kmIndex = nextKm,
                    paceSecPerKm = paceSecPerKm.coerceIn(120.0, 1800.0),
                    startTimeSec = splitStartTime,
                    endTimeSec = last.timeSec,
                    avgHrBpm = if (hrCount > 0) (hrSum / hrCount).toInt() else null,
                    elevDeltaM = last.elevationM - splitStartEle,
                    isPartial = true
                )
            )
        }

        return splits
    }

    private fun mergeActiveIntervalsSec(
        intervals: List<ActiveTimeInterval>,
        startEpochMs: Long
    ): List<Pair<Double, Double>> {
        if (intervals.isEmpty()) return emptyList()
        val relative = intervals
            .mapNotNull { iv ->
                val s = (iv.startEpochMs - startEpochMs) / 1000.0
                val e = (iv.endEpochMs - startEpochMs) / 1000.0
                if (e > s && e > 0.0) Pair(s.coerceAtLeast(0.0), e) else null
            }
            .sortedBy { it.first }
        if (relative.isEmpty()) return emptyList()

        val merged = ArrayList<Pair<Double, Double>>(relative.size)
        var curStart = relative[0].first
        var curEnd = relative[0].second
        for (i in 1 until relative.size) {
            val (s, e) = relative[i]
            if (s <= curEnd) {
                if (e > curEnd) curEnd = e
            } else {
                merged.add(Pair(curStart, curEnd))
                curStart = s
                curEnd = e
            }
        }
        merged.add(Pair(curStart, curEnd))
        return merged
    }

    private fun looksLikeTcx(bytes: ByteArray): Boolean {
        val preview = String(bytes, 0, min(bytes.size, 600), Charsets.UTF_8)
        return preview.contains("TrainingCenterDatabase", ignoreCase = true)
    }

    private fun resolveFileName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    internal fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_M * c
    }

    private fun computeBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }
}
