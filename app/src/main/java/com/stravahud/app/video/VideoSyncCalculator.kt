package com.stravahud.app.video

import com.stravahud.app.telemetry.TelemetryTrack
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

data class VideoTimestampInfo(
    val durationMs: Long,
    val creationEpochMs: Long?,
    val timestampSource: TimestampSource? = null,
    val isAmbiguousUtcTag: Boolean = false,
    val isLocalNoTz: Boolean = false,
    val defaultAnchor: VideoTimeAnchor = VideoTimeAnchor.START,
    val isAnchorConfirmed: Boolean = false
)

fun VideoMetadata.toTimestampInfo(): VideoTimestampInfo = VideoTimestampInfo(
    durationMs = durationMs,
    creationEpochMs = creationEpochMs,
    timestampSource = timestampSource,
    isAmbiguousUtcTag = isAmbiguousUtcTag,
    isLocalNoTz = isLocalNoTz,
    defaultAnchor = defaultAnchor,
    isAnchorConfirmed = isAnchorConfirmed
)

data class AutoSyncResult(
    val offsetSec: Double,
    val matched: Boolean,
    val usedAnchor: VideoTimeAnchor,
    val timezoneAdjustedHours: Double? = null,
    val statusHint: String?
)

/**
 * Computes telemetry sync offset from video timestamp metadata.
 *
 * Telemetry time formula used across preview & export:
 *   telemetryTimeSec = videoTimeSec + syncOffsetSec
 * Therefore at videoTimeSec = 0 (first frame of video):
 *   syncOffsetSec = (videoStartEpochMs - track.startEpochMs) / 1000.0
 */
object VideoSyncCalculator {

    private const val OVERLAP_MARGIN_SEC = 60.0
    private const val MIN_NEGATIVE_CLAMP_SEC = 300.0

    fun computeAutoSync(
        video: VideoMetadata?,
        track: TelemetryTrack,
        forcedAnchor: VideoTimeAnchor? = null,
        deviceZone: ZoneId = ZoneId.systemDefault()
    ): AutoSyncResult = computeAutoSync(
        video = video?.toTimestampInfo(),
        track = track,
        forcedAnchor = forcedAnchor,
        deviceZone = deviceZone
    )

    fun computeAutoSync(
        video: VideoTimestampInfo?,
        track: TelemetryTrack,
        forcedAnchor: VideoTimeAnchor? = null,
        deviceZone: ZoneId = ZoneId.systemDefault()
    ): AutoSyncResult {
        if (video == null || track.sourceFormat == "DEMO" || track.startEpochMs <= 0L) {
            return AutoSyncResult(
                offsetSec = 0.0,
                matched = false,
                usedAnchor = video?.defaultAnchor ?: VideoTimeAnchor.START,
                statusHint = null
            )
        }

        val rawEpochMs = video.creationEpochMs
        if (rawEpochMs == null || rawEpochMs < VideoMetadataHelper.MIN_VALID_EPOCH_MS) {
            return AutoSyncResult(
                offsetSec = 0.0,
                matched = false,
                usedAnchor = video.defaultAnchor,
                statusHint = "Timestamp video tidak ada di metadata — atur Sync Offset manual"
            )
        }

        val vidDurSec = (video.durationMs / 1000.0).coerceAtLeast(0.0)
        val minNegBound = -maxOf(MIN_NEGATIVE_CLAMP_SEC, vidDurSec)
        val primaryAnchor = forcedAnchor ?: video.defaultAnchor
        val altAnchor = if (primaryAnchor == VideoTimeAnchor.END) VideoTimeAnchor.START else VideoTimeAnchor.END

        fun startOffsetFor(baseEpochMs: Long, anchor: VideoTimeAnchor): Double {
            val startEpochMs = when (anchor) {
                VideoTimeAnchor.START -> baseEpochMs
                VideoTimeAnchor.END -> baseEpochMs - video.durationMs.coerceAtLeast(0L)
            }
            return (startEpochMs - track.startEpochMs) / 1000.0
        }

        fun overlapsTrack(offsetSec: Double): Boolean {
            val videoEndOnTrack = offsetSec + vidDurSec
            return videoEndOnTrack >= -OVERLAP_MARGIN_SEC &&
                offsetSec <= track.durationSec + OVERLAP_MARGIN_SEC &&
                offsetSec >= minNegBound
        }

        fun insideTrackStrictly(offsetSec: Double): Boolean {
            return offsetSec >= 0.0 && offsetSec <= track.durationSec
        }

        fun buildMatch(offsetSec: Double, anchor: VideoTimeAnchor, tzDeltaHours: Double?): AutoSyncResult {
            val clamped = offsetSec.coerceIn(minNegBound, track.durationSec)
            val details = buildList {
                if (anchor == VideoTimeAnchor.END && vidDurSec >= 1.0) {
                    add(String.format(Locale.US, "akhir rekam -%.0fs", vidDurSec))
                } else {
                    add("awal rekam")
                }
                if (tzDeltaHours != null && abs(tzDeltaHours) >= 0.25) {
                    val sign = if (tzDeltaHours >= 0) "+" else ""
                    add(String.format(Locale.US, "koreksi TZ %s%.1fj", sign, tzDeltaHours))
                }
                if (video.timestampSource == TimestampSource.FILE_NAME) {
                    add("nama file")
                } else if (video.timestampSource == TimestampSource.MEDIA_STORE_TAKEN) {
                    add("MediaStore")
                }
            }
            return AutoSyncResult(
                offsetSec = clamped,
                matched = true,
                usedAnchor = anchor,
                timezoneAdjustedHours = tzDeltaHours,
                statusHint = "Auto-sync cocok (${details.joinToString(", ")})"
            )
        }

        // 1. Primary timezone interpretation (rawEpochMs as parsed)
        val primaryOffset = startOffsetFor(rawEpochMs, primaryAnchor)
        val altOffset = startOffsetFor(rawEpochMs, altAnchor)

        if (overlapsTrack(primaryOffset)) {
            // If anchor wasn't forced/confirmed, and primary lands negative before track start
            // while alternate lands cleanly inside the track, prefer the cleaner in-bounds fit.
            if (forcedAnchor == null && !video.isAnchorConfirmed &&
                !insideTrackStrictly(primaryOffset) && insideTrackStrictly(altOffset)
            ) {
                return buildMatch(altOffset, altAnchor, tzDeltaHours = null)
            }
            return buildMatch(primaryOffset, primaryAnchor, tzDeltaHours = null)
        }

        if (forcedAnchor == null && overlapsTrack(altOffset)) {
            return buildMatch(altOffset, altAnchor, tzDeltaHours = null)
        }

        // 2. Timezone correction fallback for ambiguous tags:
        //    - Action cams (GoPro/DJI/Insta360) writing local wall-clock time into MP4 'Z' field:
        //      subtract device UTC offset to recover true UTC epoch.
        //    - Filenames/timestamps without TZ that were actually UTC (e.g. Pixel / converted):
        //      add device UTC offset.
        val tzOffsetSec = deviceZone.rules.getOffset(Instant.ofEpochMilli(rawEpochMs)).totalSeconds
        if (tzOffsetSec != 0) {
            val tzOffsetMs = tzOffsetSec * 1000L
            val tzHours = tzOffsetSec / 3600.0

            val adjustedBaseMs: Long? = when {
                video.isAmbiguousUtcTag -> rawEpochMs - tzOffsetMs
                video.isLocalNoTz -> rawEpochMs + tzOffsetMs
                else -> null
            }
            val tzLabelHours: Double? = when {
                video.isAmbiguousUtcTag -> tzHours
                video.isLocalNoTz -> -tzHours
                else -> null
            }

            if (adjustedBaseMs != null) {
                val adjPrimary = startOffsetFor(adjustedBaseMs, primaryAnchor)
                val adjAlt = startOffsetFor(adjustedBaseMs, altAnchor)

                if (overlapsTrack(adjPrimary)) {
                    if (forcedAnchor == null && !video.isAnchorConfirmed &&
                        !insideTrackStrictly(adjPrimary) && insideTrackStrictly(adjAlt)
                    ) {
                        return buildMatch(adjAlt, altAnchor, tzDeltaHours = tzLabelHours)
                    }
                    return buildMatch(adjPrimary, primaryAnchor, tzDeltaHours = tzLabelHours)
                }

                if (forcedAnchor == null && overlapsTrack(adjAlt)) {
                    return buildMatch(adjAlt, altAnchor, tzDeltaHours = tzLabelHours)
                }
            }
        }

        return AutoSyncResult(
            offsetSec = 0.0,
            matched = false,
            usedAnchor = primaryAnchor,
            statusHint = "Timestamp video berbeda waktu/tanggal dengan GPS — atur Sync Offset manual"
        )
    }
}
