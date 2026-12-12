package com.stravahud.app.video

import com.stravahud.app.telemetry.RawTelemetryPoint
import com.stravahud.app.telemetry.TelemetryProcessor
import com.stravahud.app.telemetry.TelemetryTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class VideoSyncTest {

    private val wibZone: ZoneId = ZoneId.of("Asia/Jakarta") // UTC+7

    private fun sampleTrack(startIso: String, durationSec: Int): TelemetryTrack {
        val startMs = Instant.parse(startIso).toEpochMilli()
        val pts = (0..durationSec step 10).map { sec ->
            RawTelemetryPoint(
                epochMs = startMs + sec * 1000L,
                lat = -6.9 + sec * 0.0001,
                lon = 107.6 + sec * 0.0001,
                elevationM = 700.0,
                speedMps = 8.0
            )
        }
        return TelemetryProcessor.buildTrack("Morning Ride", "FIT", pts)
    }

    @Test
    fun parsesAllCommonVideoTimestampFormatsAndRejectsEpochZero() {
        val compact = VideoMetadataHelper.parseMediaDate("20261212T001530.500Z", wibZone)
        assertNotNull(compact)
        assertEquals(Instant.parse("2026-12-12T00:15:30.500Z").toEpochMilli(), compact!!.epochMs)
        assertTrue(compact.isAmbiguousUtcTag)

        val isoOffsetNoColon = VideoMetadataHelper.parseMediaDate("2026-12-12T07:15:30+0700", wibZone)
        assertNotNull(isoOffsetNoColon)
        assertEquals(Instant.parse("2026-12-12T00:15:30Z").toEpochMilli(), isoOffsetNoColon!!.epochMs)
        assertTrue(isoOffsetNoColon.hasExplicitOffset)
        assertFalse(isoOffsetNoColon.isAmbiguousUtcTag)

        val isoOffsetColon = VideoMetadataHelper.parseMediaDate("2026-12-12T07:15:30.250+07:00", wibZone)
        assertNotNull(isoOffsetColon)
        assertEquals(Instant.parse("2026-12-12T00:15:30.250Z").toEpochMilli(), isoOffsetColon!!.epochMs)

        val localNoTz = VideoMetadataHelper.parseMediaDate("2026-12-12 07:15:30", wibZone)
        assertNotNull(localNoTz)
        assertEquals(Instant.parse("2026-12-12T00:15:30Z").toEpochMilli(), localNoTz!!.epochMs)
        assertTrue(localNoTz.isLocalNoTz)

        // Bogus MP4/Unix zero timestamps must be rejected
        assertNull(VideoMetadataHelper.parseMediaDate("19040101T000000.000Z", wibZone))
        assertNull(VideoMetadataHelper.parseMediaDate("19700101T000000Z", wibZone))
    }

    @Test
    fun parsesAndroidPixelAndDjiFilenamesCorrectly() {
        val vid = VideoMetadataHelper.parseFilenameTimestamp("VID_20261212_071530.mp4", wibZone)
        assertNotNull(vid)
        assertEquals(Instant.parse("2026-12-12T00:15:30Z").toEpochMilli(), vid!!.epochMs)

        val pxl = VideoMetadataHelper.parseFilenameTimestamp("PXL_20261212_001530123.mp4", wibZone)
        assertNotNull(pxl)
        assertEquals(Instant.parse("2026-12-12T00:15:30Z").toEpochMilli(), pxl!!.epochMs)

        val dji = VideoMetadataHelper.parseFilenameTimestamp("DJI_20261212071530_0001_D.MP4", wibZone)
        assertNotNull(dji)
        assertEquals(Instant.parse("2026-12-12T00:15:30Z").toEpochMilli(), dji!!.epochMs)

        // WhatsApp date-only filename has no HHMMSS -> must return null
        assertNull(VideoMetadataHelper.parseFilenameTimestamp("VID-20261212-WA0001.mp4", wibZone))
    }

    @Test
    fun androidCameraEndTimeSubtractsVideoDurationAccurately() {
        // Ride: 07:00:00 WIB (00:00:00Z) to 08:00:00 WIB (01:00:00Z)
        val track = sampleTrack("2026-12-12T00:00:00Z", 3600)
        // Android camera starts recording 60s video at 07:15:00 WIB (00:15:00Z),
        // MediaMuxer writes mvhd at stop() -> 00:16:00Z
        val parsedMedia = VideoMetadataHelper.parseMediaDate("20261212T001600.000Z", wibZone)!!
        val parsedFile = VideoMetadataHelper.parseFilenameTimestamp("VID_20261212_071500.mp4", wibZone)!!
        val (anchor, confirmed) = VideoMetadataHelper.inferMediaAnchor(
            displayName = "VID_20261212_071500.mp4",
            durationMs = 60_000L,
            parsedMedia = parsedMedia,
            parsedFile = parsedFile,
            deviceZone = wibZone
        )
        assertEquals(VideoTimeAnchor.END, anchor)
        assertTrue(confirmed)

        val result = VideoSyncCalculator.computeAutoSync(
            video = VideoTimestampInfo(
                durationMs = 60_000L,
                creationEpochMs = parsedMedia.epochMs,
                timestampSource = TimestampSource.MEDIA_METADATA,
                isAmbiguousUtcTag = parsedMedia.isAmbiguousUtcTag,
                defaultAnchor = anchor,
                isAnchorConfirmed = confirmed
            ),
            track = track,
            deviceZone = wibZone
        )
        assertTrue(result.matched)
        assertEquals(900.0, result.offsetSec, 0.01) // 15m00s, NOT 16m00s!
        assertEquals(VideoTimeAnchor.END, result.usedAnchor)
    }

    @Test
    fun actionCamLocalTimeTaggedAsUtcIsAutoCorrected() {
        // Ride: 07:00:00 WIB (00:00:00Z) to 08:00:00 WIB (01:00:00Z)
        val track = sampleTrack("2026-12-12T00:00:00Z", 3600)
        // GoPro writes local wall-clock 07:20:00 into mvhd -> Android reports "20261212T072000.000Z"
        val parsedMedia = VideoMetadataHelper.parseMediaDate("20261212T072000.000Z", wibZone)!!
        val (anchor, _) = VideoMetadataHelper.inferMediaAnchor(
            displayName = "GX010123.MP4",
            durationMs = 45_000L,
            parsedMedia = parsedMedia,
            parsedFile = null,
            deviceZone = wibZone
        )
        assertEquals(VideoTimeAnchor.START, anchor)

        val result = VideoSyncCalculator.computeAutoSync(
            video = VideoTimestampInfo(
                durationMs = 45_000L,
                creationEpochMs = parsedMedia.epochMs,
                timestampSource = TimestampSource.MEDIA_METADATA,
                isAmbiguousUtcTag = parsedMedia.isAmbiguousUtcTag,
                defaultAnchor = anchor
            ),
            track = track,
            deviceZone = wibZone
        )
        assertTrue(result.matched)
        assertEquals(1200.0, result.offsetSec, 0.01) // 20m00s into ride!
        assertEquals(7.0, result.timezoneAdjustedHours ?: 0.0, 0.01)
    }

    @Test
    fun videoStartedBeforeGpsPreservesNegativeSyncOffset() {
        // Ride starts at 07:00:00 WIB (00:00:00Z)
        val track = sampleTrack("2026-12-12T00:00:00Z", 1800)
        // iPhone starts recording 15 seconds earlier at 06:59:45 WIB (+0700), 60s clip
        val parsedMedia = VideoMetadataHelper.parseMediaDate("2026-12-12T06:59:45+0700", wibZone)!!
        val (anchor, _) = VideoMetadataHelper.inferMediaAnchor(
            displayName = "IMG_1234.MOV",
            durationMs = 60_000L,
            parsedMedia = parsedMedia,
            parsedFile = null,
            deviceZone = wibZone
        )

        val result = VideoSyncCalculator.computeAutoSync(
            video = VideoTimestampInfo(
                durationMs = 60_000L,
                creationEpochMs = parsedMedia.epochMs,
                timestampSource = TimestampSource.MEDIA_METADATA,
                isAmbiguousUtcTag = parsedMedia.isAmbiguousUtcTag,
                defaultAnchor = anchor
            ),
            track = track,
            deviceZone = wibZone
        )
        assertTrue(result.matched)
        assertEquals(-15.0, result.offsetSec, 0.01)
    }

    @Test
    fun forcedAnchorToggleShiftsOffsetByVideoDuration() {
        val track = sampleTrack("2026-12-12T00:00:00Z", 3600)
        val info = VideoTimestampInfo(
            durationMs = 60_000L,
            creationEpochMs = Instant.parse("2026-12-12T00:10:00Z").toEpochMilli(),
            timestampSource = TimestampSource.MEDIA_METADATA,
            isAmbiguousUtcTag = true,
            defaultAnchor = VideoTimeAnchor.END
        )

        val asEnd = VideoSyncCalculator.computeAutoSync(info, track, VideoTimeAnchor.END, wibZone)
        val asStart = VideoSyncCalculator.computeAutoSync(info, track, VideoTimeAnchor.START, wibZone)

        assertEquals(540.0, asEnd.offsetSec, 0.01)
        assertEquals(600.0, asStart.offsetSec, 0.01)
    }

    @Test
    fun missingVideoTimestampReportsClearHint() {
        val track = sampleTrack("2026-12-12T00:00:00Z", 3600)
        val result = VideoSyncCalculator.computeAutoSync(
            video = VideoTimestampInfo(durationMs = 30_000L, creationEpochMs = null),
            track = track,
            deviceZone = wibZone
        )
        assertFalse(result.matched)
        assertEquals(0.0, result.offsetSec, 0.01)
        assertNotNull(result.statusHint)
    }
}
