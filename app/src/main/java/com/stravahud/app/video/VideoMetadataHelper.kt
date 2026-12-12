package com.stravahud.app.video

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs

enum class TimestampSource(val label: String) {
    MEDIA_METADATA("Metadata MP4/MOV"),
    MEDIA_STORE_TAKEN("MediaStore DATE_TAKEN"),
    FILE_NAME("Nama file video"),
    MEDIA_STORE_MODIFIED("Tanggal modifikasi file")
}

enum class VideoTimeAnchor(val shortLabel: String) {
    START("Awal Rekam"),
    END("Akhir Rekam")
}

data class ParsedDateResult(
    val epochMs: Long,
    /** True when the string ended in 'Z' (MP4 mvhd), which action cams sometimes fill with local time. */
    val isAmbiguousUtcTag: Boolean,
    /** True when the string had no timezone at all (parsed as local, may occasionally be UTC). */
    val isLocalNoTz: Boolean,
    /** True when an explicit numeric offset like +07:00 or +0700 was present. */
    val hasExplicitOffset: Boolean
)

data class VideoMetadata(
    val uri: Uri,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    /** Raw timestamp from the best available metadata source. */
    val creationEpochMs: Long?,
    val timestampSource: TimestampSource? = null,
    val isAmbiguousUtcTag: Boolean = false,
    val isLocalNoTz: Boolean = false,
    /** Best guess (or filename-confirmed) whether [creationEpochMs] marks recording START or END. */
    val defaultAnchor: VideoTimeAnchor = VideoTimeAnchor.START,
    val isAnchorConfirmed: Boolean = false
) {
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) width.toFloat() / height.toFloat() else 16f / 9f
}

object VideoMetadataHelper {

    /** Reject bogus MP4/Unix zero timestamps (1904-01-01, 1970-01-01, etc.). */
    internal const val MIN_VALID_EPOCH_MS = 946_684_800_000L // 2000-01-01T00:00:00Z

    private val COMPACT_ISO_REGEX = Regex(
        """^(\d{4})(\d{2})(\d{2})T(\d{2})(\d{2})(\d{2})(?:\.(\d{1,9}))?(Z|[+-]\d{2}:?\d{2})?$""",
        RegexOption.IGNORE_CASE
    )
    private val STANDARD_ISO_REGEX = Regex(
        """^(\d{4})[-/](\d{2})[-/](\d{2})[T ](\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,9}))?(Z|[+-]\d{2}:?\d{2})?$""",
        RegexOption.IGNORE_CASE
    )
    // Filename patterns:
    // - PXL_20261212_001530123.mp4 (UTC)
    // - VID_20261212_071530.mp4 / IMG_20261212_071530.mp4 / 20261212_071530.mp4 (Local)
    // - DJI_20261212071530_0001_D.MP4 (Local)
    // - 2026-12-12_07-15-30.mp4 / 2026-12-12 07.15.30.mp4 (Local)
    private val FILE_DATE_TIME_REGEX = Regex(
        """(?:^|[^0-9])(20\d{2})[-_.]?(\d{2})[-_.]?(\d{2})[-_ T.]?(\d{2})[-_.]?(\d{2})[-_.]?(\d{2})(?:\d{3})?(?:[^0-9]|$)"""
    )

    fun extract(context: Context, uri: Uri): VideoMetadata {
        val displayName = resolveDisplayName(context, uri) ?: "Video"
        val deviceZone = ZoneId.systemDefault()
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1920
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 1080
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val rawDate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)

            val (w, h) = if (rotation == 90 || rotation == 270) Pair(rawH, rawW) else Pair(rawW, rawH)

            val parsedMedia = parseMediaDate(rawDate, deviceZone)
            val parsedFile = parseFilenameTimestamp(displayName, deviceZone)
            val mediaStoreTimes = queryMediaStoreTimestamps(context, uri)

            resolveTimestampMetadata(
                uri = uri,
                displayName = displayName,
                durationMs = durationMs,
                width = w,
                height = h,
                parsedMedia = parsedMedia,
                parsedFile = parsedFile,
                dateTakenMs = mediaStoreTimes.first,
                dateModifiedMs = mediaStoreTimes.second,
                deviceZone = deviceZone
            )
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    internal fun resolveTimestampMetadata(
        uri: Uri,
        displayName: String,
        durationMs: Long,
        width: Int,
        height: Int,
        parsedMedia: ParsedDateResult?,
        parsedFile: ParsedDateResult?,
        dateTakenMs: Long?,
        dateModifiedMs: Long?,
        deviceZone: ZoneId = ZoneId.systemDefault()
    ): VideoMetadata {
        // 1. Primary source: MediaMetadataRetriever METADATA_KEY_DATE
        if (parsedMedia != null) {
            val (anchor, confirmed) = inferMediaAnchor(
                displayName = displayName,
                durationMs = durationMs,
                parsedMedia = parsedMedia,
                parsedFile = parsedFile,
                deviceZone = deviceZone
            )
            return VideoMetadata(
                uri = uri,
                displayName = displayName,
                durationMs = durationMs,
                width = width,
                height = height,
                creationEpochMs = parsedMedia.epochMs,
                timestampSource = TimestampSource.MEDIA_METADATA,
                isAmbiguousUtcTag = parsedMedia.isAmbiguousUtcTag,
                isLocalNoTz = parsedMedia.isLocalNoTz,
                defaultAnchor = anchor,
                isAnchorConfirmed = confirmed
            )
        }

        // 2. Fallback: MediaStore DATE_TAKEN (usually recording start time in epoch ms)
        if (dateTakenMs != null && dateTakenMs >= MIN_VALID_EPOCH_MS) {
            return VideoMetadata(
                uri = uri,
                displayName = displayName,
                durationMs = durationMs,
                width = width,
                height = height,
                creationEpochMs = dateTakenMs,
                timestampSource = TimestampSource.MEDIA_STORE_TAKEN,
                isAmbiguousUtcTag = false,
                isLocalNoTz = false,
                defaultAnchor = VideoTimeAnchor.START,
                isAnchorConfirmed = false
            )
        }

        // 3. Fallback: Timestamp embedded in filename (VID_YYYYMMDD_HHMMSS, PXL_..., DJI_...)
        if (parsedFile != null) {
            return VideoMetadata(
                uri = uri,
                displayName = displayName,
                durationMs = durationMs,
                width = width,
                height = height,
                creationEpochMs = parsedFile.epochMs,
                timestampSource = TimestampSource.FILE_NAME,
                isAmbiguousUtcTag = parsedFile.isAmbiguousUtcTag,
                isLocalNoTz = parsedFile.isLocalNoTz,
                defaultAnchor = VideoTimeAnchor.START,
                isAnchorConfirmed = false
            )
        }

        // 4. Last fallback: MediaStore DATE_MODIFIED (file finish time = recording END)
        if (dateModifiedMs != null && dateModifiedMs >= MIN_VALID_EPOCH_MS) {
            return VideoMetadata(
                uri = uri,
                displayName = displayName,
                durationMs = durationMs,
                width = width,
                height = height,
                creationEpochMs = dateModifiedMs,
                timestampSource = TimestampSource.MEDIA_STORE_MODIFIED,
                isAmbiguousUtcTag = false,
                isLocalNoTz = false,
                defaultAnchor = VideoTimeAnchor.END,
                isAnchorConfirmed = false
            )
        }

        return VideoMetadata(
            uri = uri,
            displayName = displayName,
            durationMs = durationMs,
            width = width,
            height = height,
            creationEpochMs = null
        )
    }

    /**
     * Determines whether [parsedMedia] represents recording START or END.
     * - Cross-checks against [parsedFile] (which is almost always created at START) when available.
     * - Explicit timezone offset (+07:00, QuickTime/iPhone) or known action-cam prefixes -> START.
     * - Android MediaMuxer MP4 mvhd ('Z' without explicit offset) -> END (written on MediaMuxer.stop()).
     */
    internal fun inferMediaAnchor(
        displayName: String,
        durationMs: Long,
        parsedMedia: ParsedDateResult,
        parsedFile: ParsedDateResult?,
        deviceZone: ZoneId = ZoneId.systemDefault()
    ): Pair<VideoTimeAnchor, Boolean> {
        if (parsedFile != null && durationMs >= 2_000L) {
            val tzOffsetMs = deviceZone.rules.getOffset(Instant.ofEpochMilli(parsedMedia.epochMs)).totalSeconds * 1000L
            val candidateDiffs = buildList {
                add(parsedMedia.epochMs - parsedFile.epochMs)
                if (parsedMedia.isAmbiguousUtcTag && tzOffsetMs != 0L) {
                    add((parsedMedia.epochMs - tzOffsetMs) - parsedFile.epochMs)
                }
                if (parsedFile.isLocalNoTz && tzOffsetMs != 0L) {
                    add(parsedMedia.epochMs - (parsedFile.epochMs + tzOffsetMs))
                }
            }
            val toleranceMs = 5_000L
            for (diff in candidateDiffs) {
                if (abs(diff - durationMs) <= toleranceMs) {
                    return Pair(VideoTimeAnchor.END, true)
                }
                if (abs(diff) <= toleranceMs) {
                    return Pair(VideoTimeAnchor.START, true)
                }
            }
        }

        if (parsedMedia.hasExplicitOffset) {
            return Pair(VideoTimeAnchor.START, false)
        }

        val upper = displayName.uppercase()
        val isLikelyStartTimeCamera = upper.startsWith("GX") ||
            upper.startsWith("GH") ||
            upper.startsWith("GOPR") ||
            upper.startsWith("GS") ||
            upper.startsWith("GP") ||
            upper.startsWith("IMG_") ||
            upper.startsWith("DJI_") ||
            upper.startsWith("INSV_") ||
            upper.startsWith("PRO_VID_") ||
            upper.startsWith("LRV_")

        if (isLikelyStartTimeCamera) {
            return Pair(VideoTimeAnchor.START, false)
        }

        // Standard Android camera MP4 (MediaMuxer writes mvhd creation_time when recording stops)
        return if (parsedMedia.isAmbiguousUtcTag && durationMs >= 2_000L) {
            Pair(VideoTimeAnchor.END, false)
        } else {
            Pair(VideoTimeAnchor.START, false)
        }
    }

    internal fun parseMediaDate(raw: String?, deviceZone: ZoneId = ZoneId.systemDefault()): ParsedDateResult? {
        val trimmed = raw?.trim()
        if (trimmed.isNullOrEmpty()) return null

        val match = COMPACT_ISO_REGEX.matchEntire(trimmed) ?: STANDARD_ISO_REGEX.matchEntire(trimmed)
            ?: return null

        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        val second = match.groupValues[6].toIntOrNull() ?: return null
        val fracRaw = match.groupValues[7]
        val tzRaw = match.groupValues[8]

        val nano = if (fracRaw.isNotEmpty()) {
            fracRaw.padEnd(9, '0').take(9).toIntOrNull() ?: 0
        } else {
            0
        }

        val ldt = try {
            LocalDateTime.of(year, month, day, hour, minute, second, nano)
        } catch (_: Exception) {
            return null
        }

        val result = when {
            tzRaw.equals("Z", ignoreCase = true) -> {
                val epochMs = ldt.toInstant(ZoneOffset.UTC).toEpochMilli()
                ParsedDateResult(
                    epochMs = epochMs,
                    isAmbiguousUtcTag = true,
                    isLocalNoTz = false,
                    hasExplicitOffset = false
                )
            }

            tzRaw.isNotEmpty() -> {
                val normalizedOffset = if (tzRaw.length == 5) {
                    "${tzRaw.substring(0, 3)}:${tzRaw.substring(3, 5)}"
                } else {
                    tzRaw
                }
                val offset = try {
                    ZoneOffset.of(normalizedOffset)
                } catch (_: Exception) {
                    return null
                }
                val epochMs = OffsetDateTime.of(ldt, offset).toInstant().toEpochMilli()
                ParsedDateResult(
                    epochMs = epochMs,
                    isAmbiguousUtcTag = false,
                    isLocalNoTz = false,
                    hasExplicitOffset = true
                )
            }

            else -> {
                val epochMs = ldt.atZone(deviceZone).toInstant().toEpochMilli()
                ParsedDateResult(
                    epochMs = epochMs,
                    isAmbiguousUtcTag = false,
                    isLocalNoTz = true,
                    hasExplicitOffset = false
                )
            }
        }

        return if (result.epochMs >= MIN_VALID_EPOCH_MS) result else null
    }

    internal fun parseFilenameTimestamp(
        displayName: String?,
        deviceZone: ZoneId = ZoneId.systemDefault()
    ): ParsedDateResult? {
        if (displayName.isNullOrBlank()) return null
        val match = FILE_DATE_TIME_REGEX.find(displayName) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        val second = match.groupValues[6].toIntOrNull() ?: return null

        val ldt = try {
            LocalDateTime.of(year, month, day, hour, minute, second)
        } catch (_: Exception) {
            return null
        }

        // Google Pixel (PXL_YYYYMMDD_HHMMSS...) writes UTC in filename; others write local time
        val isPixelUtc = displayName.uppercase().startsWith("PXL_")
        val epochMs = if (isPixelUtc) {
            ldt.toInstant(ZoneOffset.UTC).toEpochMilli()
        } else {
            ldt.atZone(deviceZone).toInstant().toEpochMilli()
        }
        if (epochMs < MIN_VALID_EPOCH_MS) return null

        return ParsedDateResult(
            epochMs = epochMs,
            isAmbiguousUtcTag = isPixelUtc,
            isLocalNoTz = !isPixelUtc,
            hasExplicitOffset = false
        )
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
            uri.lastPathSegment
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    private fun queryMediaStoreTimestamps(context: Context, uri: Uri): Pair<Long?, Long?> {
        return try {
            val cols = arrayOf(
                MediaStore.Video.Media.DATE_TAKEN,
                MediaStore.Video.Media.DATE_MODIFIED
            )
            context.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val takenIdx = c.getColumnIndex(MediaStore.Video.Media.DATE_TAKEN)
                    val modIdx = c.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                    val taken = if (takenIdx >= 0 && !c.isNull(takenIdx)) {
                        c.getLong(takenIdx).takeIf { it >= MIN_VALID_EPOCH_MS }
                    } else {
                        null
                    }
                    val modified = if (modIdx >= 0 && !c.isNull(modIdx)) {
                        val rawMod = c.getLong(modIdx)
                        // DATE_MODIFIED is in seconds; normalize to ms
                        val ms = if (rawMod in 1_000_000_000L..99_999_999_999L) rawMod * 1000L else rawMod
                        ms.takeIf { it >= MIN_VALID_EPOCH_MS }
                    } else {
                        null
                    }
                    return Pair(taken, modified)
                }
            }
            Pair(null, null)
        } catch (_: Exception) {
            Pair(null, null)
        }
    }
}
