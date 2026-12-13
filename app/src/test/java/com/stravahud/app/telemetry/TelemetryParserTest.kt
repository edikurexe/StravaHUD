package com.stravahud.app.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryParserTest {

    @Test
    fun demoTrackInterpolatesSmoothly() {
        val track = DemoTrackGenerator.createSampleRide()
        assertEquals(181, track.points.size)
        assertTrue(track.totalDistanceM > 1000.0)
        assertTrue(track.hasGps)
        assertTrue(track.hasHeartRate)
        assertTrue(track.hasPower)
        assertTrue(track.hasCadence)
        assertEquals(160, track.elevationProfile.size)
        assertEquals(160, track.gradeProfile.size)
        assertEquals(160, track.speedProfile.size)
        assertEquals(160, track.powerProfile.size)
        assertEquals(160, track.powerRawProfile.size)
        assertEquals(160, track.cadenceProfile.size)
        assertEquals(160, track.cadenceRawProfile.size)
        assertTrue(track.maxPowerWatts > 300)
        assertTrue(track.avgPowerWatts > 150)
        assertTrue(track.maxCadenceRpm > 80)
        assertTrue(track.highlights.any { it.type == HighlightType.MAX_SPEED })
        assertTrue(track.highlights.any { it.type == HighlightType.MAX_HR })
        assertTrue(track.highlights.any { it.type == HighlightType.MAX_GRADE })

        val mid = track.sampleAt(90.5)
        assertEquals(90.5, mid.timeSec, 1e-4)
        assertTrue(mid.speedKmh > 10.0)
        assertTrue(mid.progress in 0.49f..0.51f)
    }

    @Test
    fun demoRunGeneratesKmSplitsAndSpmCadence() {
        val runTrack = DemoTrackGenerator.createSampleRun()
        assertTrue(runTrack.totalDistanceM > 4500.0)
        assertTrue(runTrack.kmSplits.size >= 4)
        assertTrue(runTrack.kmSplits.all { it.paceSecPerKm in 200.0..420.0 })
        val maxSpeedHl = runTrack.highlights.firstOrNull { it.type == HighlightType.MAX_SPEED }
        assertTrue(maxSpeedHl?.paceLabel?.contains("/km") == true)

        val mid = runTrack.sampleAt(runTrack.durationSec * 0.5)
        assertTrue((mid.runningCadenceSpm ?: 0) in 160..200)
        assertTrue((mid.paceSecPerKm ?: 0.0) in 220.0..380.0)
    }

    @Test
    fun fitParserDecodesMinimalRecordMessage() {
        // Construct a valid minimal FIT file with 1 definition + 2 record messages (msg #20)
        val data = ArrayList<Byte>()
        // Definition msg local 0: global msg 20 (Record), little endian, 3 fields:
        // field 253 (timestamp, 4B), field 6 (speed, 2B), field 3 (hr, 1B)
        data.add(0x40.toByte()) // def header, local 0
        data.add(0x00)          // reserved
        data.add(0x00)          // little endian
        data.add(20)            // global msg low
        data.add(0)             // global msg high
        data.add(3)             // 3 fields
        // Field 253: 4 bytes uint32
        data.add(253.toByte()); data.add(4); data.add(0x86.toByte())
        // Field 6: 2 bytes uint16 (speed mm/s)
        data.add(6); data.add(2); data.add(0x84.toByte())
        // Field 3: 1 byte uint8 (hr)
        data.add(3); data.add(1); data.add(0x02)

        fun addRecord(ts: Int, speedMmPerSec: Int, hr: Int) {
            data.add(0x00) // data msg local 0
            data.add((ts and 0xFF).toByte())
            data.add(((ts ushr 8) and 0xFF).toByte())
            data.add(((ts ushr 16) and 0xFF).toByte())
            data.add(((ts ushr 24) and 0xFF).toByte())
            data.add((speedMmPerSec and 0xFF).toByte())
            data.add(((speedMmPerSec ushr 8) and 0xFF).toByte())
            data.add(hr.toByte())
        }

        addRecord(1_000_000_000, 10_000, 150) // 10 m/s = 36 km/h, 150 bpm
        addRecord(1_000_000_005, 12_000, 156) // 12 m/s = 43.2 km/h, 156 bpm

        val dataSize = data.size
        val full = ByteArray(14 + dataSize + 2)
        full[0] = 14 // header size
        full[1] = 0x20 // protocol version
        full[2] = 0x08; full[3] = 0x08 // profile version
        full[4] = (dataSize and 0xFF).toByte()
        full[5] = ((dataSize ushr 8) and 0xFF).toByte()
        full[6] = ((dataSize ushr 16) and 0xFF).toByte()
        full[7] = ((dataSize ushr 24) and 0xFF).toByte()
        full[8] = '.'.code.toByte()
        full[9] = 'F'.code.toByte()
        full[10] = 'I'.code.toByte()
        full[11] = 'T'.code.toByte()
        for (i in data.indices) full[14 + i] = data[i]

        assertTrue(FitParser.isFitHeader(full))
        val parsed = FitParser.parse(full)
        assertEquals(2, parsed.points.size)
        assertEquals(10.0, parsed.points[0].speedMps ?: 0.0, 1e-3)
        assertEquals(150, parsed.points[0].heartRateBpm)
        assertEquals(12.0, parsed.points[1].speedMps ?: 0.0, 1e-3)
        assertEquals(156, parsed.points[1].heartRateBpm)
    }

    @Test
    fun fitParserDecodesTimerEventsAndExcludesPauseFromAvgSpeed() {
        val data = ArrayList<Byte>()

        // Definition local 0: global msg 20 (Record), little endian, 3 fields:
        // field 253 (timestamp, 4B uint32), field 5 (distance cm, 4B uint32), field 73 (enhanced_speed mm/s, 4B uint32)
        data.add(0x40.toByte())
        data.add(0x00)
        data.add(0x00)
        data.add(20); data.add(0)
        data.add(3)
        data.add(253.toByte()); data.add(4); data.add(0x86.toByte())
        data.add(5); data.add(4); data.add(0x86.toByte())
        data.add(73); data.add(4); data.add(0x86.toByte())

        // Definition local 1: global msg 21 (Event), little endian, 3 fields:
        // field 253 (timestamp, 4B uint32), field 0 (event, 1B enum), field 1 (event_type, 1B enum)
        data.add(0x41.toByte())
        data.add(0x00)
        data.add(0x00)
        data.add(21); data.add(0)
        data.add(3)
        data.add(253.toByte()); data.add(4); data.add(0x86.toByte())
        data.add(0); data.add(1); data.add(0x00)
        data.add(1); data.add(1); data.add(0x00)

        fun addU32LE(v: Int) {
            data.add((v and 0xFF).toByte())
            data.add(((v ushr 8) and 0xFF).toByte())
            data.add(((v ushr 16) and 0xFF).toByte())
            data.add(((v ushr 24) and 0xFF).toByte())
        }

        fun addRecord(ts: Int, distCm: Int, spdMmPerSec: Int) {
            data.add(0x00)
            addU32LE(ts)
            addU32LE(distCm)
            addU32LE(spdMmPerSec)
        }

        fun addTimerEvent(ts: Int, eventType: Int) {
            data.add(0x01)
            addU32LE(ts)
            data.add(0) // timer event
            data.add(eventType.toByte())
        }

        val baseTs = 1_100_000_000
        // Leg 1: 0..100s at 7.0 m/s (25.2 km/h) -> 700m
        addTimerEvent(baseTs, 0) // START
        for (s in 0..100) {
            addRecord(baseTs + s, s * 700, 7_000)
        }
        addTimerEvent(baseTs + 100, 4) // STOP_ALL
        // 2 trailing stopped records after STOP_ALL (like RideComp)
        addRecord(baseTs + 101, 70_000, 200)
        addRecord(baseTs + 102, 70_000, 100)

        // 1000s cafe stop (102..1102s)
        addTimerEvent(baseTs + 1102, 0) // START
        // Leg 2: 1102..1202s at 7.0 m/s (25.2 km/h) -> 700..1400m
        for (s in 0..100) {
            addRecord(baseTs + 1102 + s, 70_000 + s * 700, 7_000)
        }
        addTimerEvent(baseTs + 1202, 4) // STOP_ALL

        val dataSize = data.size
        val full = ByteArray(14 + dataSize + 2)
        full[0] = 14
        full[1] = 0x20
        full[2] = 0x08; full[3] = 0x08
        full[4] = (dataSize and 0xFF).toByte()
        full[5] = ((dataSize ushr 8) and 0xFF).toByte()
        full[6] = ((dataSize ushr 16) and 0xFF).toByte()
        full[7] = ((dataSize ushr 24) and 0xFF).toByte()
        full[8] = '.'.code.toByte()
        full[9] = 'F'.code.toByte()
        full[10] = 'I'.code.toByte()
        full[11] = 'T'.code.toByte()
        for (i in data.indices) full[14 + i] = data[i]

        val parsed = FitParser.parse(full)
        assertEquals(2, parsed.activeIntervals.size)

        val track = TelemetryProcessor.buildTrack(
            name = "Ride Pause Test",
            sourceFormat = "FIT",
            rawPoints = parsed.points,
            activeIntervals = parsed.activeIntervals
        )
        assertEquals(1202.0, track.durationSec, 1e-3)
        assertEquals(200.0, track.movingDurationSec, 1.0)
        assertEquals(25.2, track.avgSpeedMps * 3.6, 0.2)

        // Halfway through leg 2: elapsed=1152s, moving=150s, dist=1050m -> avg must stay ~25.2 km/h
        val leg2Mid = track.sampleAt(1152.0)
        assertEquals(150.0, leg2Mid.movingTimeSec, 1.0)
        assertEquals(25.2, leg2Mid.avgSpeedKmh, 0.3)

        // During the cafe pause (t=600s): moving time frozen at 100s, avg stays ~25.2 km/h
        val midPause = track.sampleAt(600.0)
        assertEquals(100.0, midPause.movingTimeSec, 1.0)
        assertEquals(25.2, midPause.avgSpeedKmh, 0.3)

        // KM 1 split crossed during leg 2: split pace uses moving time (~142.9 s/km), not elapsed (~1143 s/km)
        assertTrue(track.kmSplits.isNotEmpty())
        assertEquals(142.9, track.kmSplits[0].paceSecPerKm, 2.0)
    }

    @Test
    fun gpxFallbackMovingTimeExcludesLongPauses() {
        val baseEpoch = 1_700_000_000_000L
        val raw = ArrayList<RawTelemetryPoint>()
        // 0..100s moving at 7.0 m/s -> 700m
        for (s in 0..100) {
            raw.add(
                RawTelemetryPoint(
                    epochMs = baseEpoch + s * 1000L,
                    distanceM = s * 7.0,
                    speedMps = 7.0
                )
            )
        }
        // 600s pause gap, then 700..800s moving at 7.0 m/s -> 700..1400m
        for (s in 1..100) {
            raw.add(
                RawTelemetryPoint(
                    epochMs = baseEpoch + (700 + s) * 1000L,
                    distanceM = 700.0 + s * 7.0,
                    speedMps = 7.0
                )
            )
        }

        val track = TelemetryProcessor.buildTrack(
            name = "GPX Pause Test",
            sourceFormat = "GPX",
            rawPoints = raw
        )
        assertEquals(800.0, track.durationSec, 1e-3)
        assertEquals(200.0, track.movingDurationSec, 2.0)
        assertEquals(25.2, track.avgSpeedMps * 3.6, 0.3)
    }

    @Test
    fun haversineComputesReasonableDistance() {
        // ~111.195m per 0.001 deg latitude
        val d = TelemetryProcessor.haversineMeters(-6.800, 107.600, -6.801, 107.600)
        assertEquals(111.2, d, 1.0)
    }
}
