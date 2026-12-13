package com.stravahud.app.telemetry

/**
 * Pure-Kotlin binary Garmin FIT file parser supporting Record (msg #20) and Session (msg #18)
 * messages, both little-endian & big-endian architectures, developer data fields, and
 * compressed timestamp headers.
 */
object FitParser {

    private const val FIT_EPOCH_OFFSET_SEC = 631065600L // 1989-12-31T00:00:00Z
    private const val SEMICIRCLE_TO_DEG = 180.0 / 2147483648.0

    private const val GLOBAL_MSG_SESSION = 18
    private const val GLOBAL_MSG_RECORD = 20
    private const val GLOBAL_MSG_EVENT = 21

    private const val EVENT_TIMER = 0
    private const val EVENT_TYPE_START = 0
    private const val EVENT_TYPE_STOP = 1
    private const val EVENT_TYPE_STOP_ALL = 4
    private const val EVENT_TYPE_STOP_DISABLE = 8
    private const val EVENT_TYPE_STOP_DISABLE_ALL = 9

    private data class FieldDef(
        val fieldNum: Int,
        val size: Int,
        val baseType: Int
    )

    private data class MessageDef(
        val globalMsgNum: Int,
        val isBigEndian: Boolean,
        val fields: List<FieldDef>,
        val devFieldTotalBytes: Int
    )

    data class ParseResult(
        val trackName: String?,
        val points: List<RawTelemetryPoint>,
        val activeIntervals: List<ActiveTimeInterval> = emptyList()
    )

    fun isFitHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 14) return false
        val headerSize = bytes[0].toInt() and 0xFF
        if (headerSize < 12) return false
        return bytes[8] == '.'.code.toByte() &&
            bytes[9] == 'F'.code.toByte() &&
            bytes[10] == 'I'.code.toByte() &&
            bytes[11] == 'T'.code.toByte()
    }

    fun parse(bytes: ByteArray): ParseResult {
        if (!isFitHeader(bytes)) {
            throw IllegalArgumentException("File FIT tidak valid (header .FIT tidak ditemukan)")
        }

        val headerSize = bytes[0].toInt() and 0xFF
        val dataSize = readU32LE(bytes, 4).toInt()
        val dataEnd = minOf(bytes.size, headerSize + dataSize)

        val localDefs = arrayOfNulls<MessageDef>(16)
        val points = ArrayList<RawTelemetryPoint>(1024)
        val activeIntervals = ArrayList<ActiveTimeInterval>()
        var timerRunning = false
        var timerStartEpochMs = 0L
        var sportName: String? = null
        var lastTimestampSec = 0L

        fun handleTimerEvent(epochMs: Long, isStart: Boolean) {
            if (isStart) {
                if (!timerRunning) {
                    timerRunning = true
                    timerStartEpochMs = epochMs
                }
            } else {
                if (timerRunning) {
                    timerRunning = false
                    if (epochMs > timerStartEpochMs) {
                        activeIntervals.add(ActiveTimeInterval(timerStartEpochMs, epochMs))
                    }
                }
            }
        }

        var pos = headerSize
        while (pos < dataEnd) {
            val header = bytes[pos++].toInt() and 0xFF

            val isCompressedTimestamp = (header and 0x80) != 0
            if (isCompressedTimestamp) {
                val localMsgType = (header ushr 5) and 0x03
                val timeOffset = (header and 0x1F).toLong()
                val delta = (timeOffset - (lastTimestampSec and 0x1FL)) and 0x1FL
                lastTimestampSec += delta

                val def = localDefs[localMsgType] ?: break
                pos = readDataRecord(
                    bytes = bytes,
                    startPos = pos,
                    dataEnd = dataEnd,
                    def = def,
                    fallbackTimestampSec = lastTimestampSec,
                    points = points,
                    onTimerEvent = ::handleTimerEvent,
                    onSport = { sport -> if (sportName == null) sportName = sport }
                )
            } else if ((header and 0x40) != 0) {
                // Definition Message
                val hasDevFields = (header and 0x20) != 0
                val localMsgType = header and 0x0F
                if (pos + 5 > dataEnd) break
                pos++ // reserved
                val arch = bytes[pos++].toInt() and 0xFF
                val isBigEndian = arch == 1
                val globalMsgNum = readU16(bytes, pos, isBigEndian)
                pos += 2
                val numFields = bytes[pos++].toInt() and 0xFF

                val fields = ArrayList<FieldDef>(numFields)
                for (i in 0 until numFields) {
                    if (pos + 3 > dataEnd) break
                    val fieldNum = bytes[pos++].toInt() and 0xFF
                    val fieldSize = bytes[pos++].toInt() and 0xFF
                    val baseType = bytes[pos++].toInt() and 0xFF
                    fields.add(FieldDef(fieldNum, fieldSize, baseType))
                }

                var devBytes = 0
                if (hasDevFields && pos < dataEnd) {
                    val numDevFields = bytes[pos++].toInt() and 0xFF
                    for (i in 0 until numDevFields) {
                        if (pos + 3 > dataEnd) break
                        pos++ // dev field num
                        val size = bytes[pos++].toInt() and 0xFF
                        pos++ // dev data index
                        devBytes += size
                    }
                }

                localDefs[localMsgType] = MessageDef(
                    globalMsgNum = globalMsgNum,
                    isBigEndian = isBigEndian,
                    fields = fields,
                    devFieldTotalBytes = devBytes
                )
            } else {
                // Normal Data Message
                val localMsgType = header and 0x0F
                val def = localDefs[localMsgType] ?: break
                val startPos = pos
                pos = readDataRecord(
                    bytes = bytes,
                    startPos = startPos,
                    dataEnd = dataEnd,
                    def = def,
                    fallbackTimestampSec = lastTimestampSec,
                    points = points,
                    onTimestamp = { ts -> lastTimestampSec = ts },
                    onTimerEvent = ::handleTimerEvent,
                    onSport = { sport -> if (sportName == null) sportName = sport }
                )
            }
        }

        if (timerRunning && points.isNotEmpty()) {
            val lastEpochMs = points.maxOf { it.epochMs }
            if (lastEpochMs > timerStartEpochMs) {
                activeIntervals.add(ActiveTimeInterval(timerStartEpochMs, lastEpochMs))
            }
        }

        return ParseResult(
            trackName = sportName,
            points = points,
            activeIntervals = activeIntervals
        )
    }

    private fun readDataRecord(
        bytes: ByteArray,
        startPos: Int,
        dataEnd: Int,
        def: MessageDef,
        fallbackTimestampSec: Long,
        points: MutableList<RawTelemetryPoint>,
        onTimestamp: ((Long) -> Unit)? = null,
        onTimerEvent: ((Long, Boolean) -> Unit)? = null,
        onSport: (String) -> Unit
    ): Int {
        var pos = startPos
        val recordSize = def.fields.sumOf { it.size } + def.devFieldTotalBytes
        if (pos + recordSize > dataEnd) return dataEnd

        when (def.globalMsgNum) {
            GLOBAL_MSG_RECORD -> {
                var tsSec = fallbackTimestampSec
                var lat: Double? = null
                var lon: Double? = null
                var altM: Double? = null
                var enhancedAltM: Double? = null
                var speedMps: Double? = null
                var enhancedSpeedMps: Double? = null
                var distM: Double? = null
                var hr: Int? = null
                var cad: Int? = null
                var power: Int? = null
                var grade: Double? = null
                var temp: Double? = null

                for (field in def.fields) {
                    val fPos = pos
                    pos += field.size
                    val be = def.isBigEndian

                    when (field.fieldNum) {
                        253 -> if (field.size == 4) {
                            val raw = readU32(bytes, fPos, be)
                            if (raw != 0xFFFFFFFFL && raw > 0L) {
                                tsSec = raw
                                onTimestamp?.invoke(raw)
                            }
                        }

                        0 -> if (field.size == 4) {
                            val raw = readS32(bytes, fPos, be)
                            if (raw != 0x7FFFFFFF) lat = raw * SEMICIRCLE_TO_DEG
                        }

                        1 -> if (field.size == 4) {
                            val raw = readS32(bytes, fPos, be)
                            if (raw != 0x7FFFFFFF) lon = raw * SEMICIRCLE_TO_DEG
                        }

                        2 -> if (field.size == 2) {
                            val raw = readU16(bytes, fPos, be)
                            if (raw != 0xFFFF) altM = raw / 5.0 - 500.0
                        }

                        78 -> if (field.size == 4) {
                            val raw = readU32(bytes, fPos, be)
                            if (raw != 0xFFFFFFFFL) enhancedAltM = raw / 5.0 - 500.0
                        }

                        3 -> if (field.size == 1) {
                            val raw = bytes[fPos].toInt() and 0xFF
                            if (raw != 0xFF) hr = raw
                        }

                        4 -> if (field.size == 1) {
                            val raw = bytes[fPos].toInt() and 0xFF
                            if (raw != 0xFF) cad = raw
                        }

                        5 -> if (field.size == 4) {
                            val raw = readU32(bytes, fPos, be)
                            if (raw != 0xFFFFFFFFL) distM = raw / 100.0
                        }

                        6 -> if (field.size == 2) {
                            val raw = readU16(bytes, fPos, be)
                            if (raw != 0xFFFF) speedMps = raw / 1000.0
                        }

                        73 -> if (field.size == 4) {
                            val raw = readU32(bytes, fPos, be)
                            if (raw != 0xFFFFFFFFL) enhancedSpeedMps = raw / 1000.0
                        }

                        7 -> if (field.size == 2) {
                            val raw = readU16(bytes, fPos, be)
                            if (raw != 0xFFFF) power = raw
                        }

                        9 -> if (field.size == 2) {
                            val raw = readS16(bytes, fPos, be)
                            if (raw != 0x7FFF) grade = raw / 100.0
                        }

                        13 -> if (field.size == 1) {
                            val raw = bytes[fPos].toInt()
                            if (raw != 0x7F) temp = raw.toDouble()
                        }
                    }
                }
                pos += def.devFieldTotalBytes

                if (tsSec > 0L || lat != null || speedMps != null || enhancedSpeedMps != null) {
                    val epochMs = if (tsSec > 0L) (tsSec + FIT_EPOCH_OFFSET_SEC) * 1000L else {
                        points.lastOrNull()?.epochMs?.plus(1000L) ?: 0L
                    }
                    points.add(
                        RawTelemetryPoint(
                            epochMs = epochMs,
                            lat = lat,
                            lon = lon,
                            elevationM = enhancedAltM ?: altM,
                            speedMps = enhancedSpeedMps ?: speedMps,
                            distanceM = distM,
                            gradePercent = grade,
                            heartRateBpm = hr,
                            cadenceRpm = cad,
                            powerWatts = power,
                            temperatureC = temp
                        )
                    )
                }
            }

            GLOBAL_MSG_EVENT -> {
                var tsSec = fallbackTimestampSec
                var eventCode = -1
                var eventType = -1
                for (field in def.fields) {
                    val fPos = pos
                    pos += field.size
                    val be = def.isBigEndian
                    when (field.fieldNum) {
                        253 -> if (field.size == 4) {
                            val raw = readU32(bytes, fPos, be)
                            if (raw != 0xFFFFFFFFL && raw > 0L) {
                                tsSec = raw
                                onTimestamp?.invoke(raw)
                            }
                        }

                        0 -> if (field.size == 1) {
                            eventCode = bytes[fPos].toInt() and 0xFF
                        }

                        1 -> if (field.size == 1) {
                            eventType = bytes[fPos].toInt() and 0xFF
                        }
                    }
                }
                pos += def.devFieldTotalBytes

                if (eventCode == EVENT_TIMER && tsSec > 0L) {
                    val epochMs = (tsSec + FIT_EPOCH_OFFSET_SEC) * 1000L
                    when (eventType) {
                        EVENT_TYPE_START -> onTimerEvent?.invoke(epochMs, true)
                        EVENT_TYPE_STOP,
                        EVENT_TYPE_STOP_ALL,
                        EVENT_TYPE_STOP_DISABLE,
                        EVENT_TYPE_STOP_DISABLE_ALL -> onTimerEvent?.invoke(epochMs, false)
                    }
                }
            }

            GLOBAL_MSG_SESSION -> {
                for (field in def.fields) {
                    val fPos = pos
                    pos += field.size
                    if (field.fieldNum == 5 && field.size == 1) {
                        val sportCode = bytes[fPos].toInt() and 0xFF
                        val label = when (sportCode) {
                            1 -> "Running"
                            2 -> "Cycling"
                            5 -> "Swimming"
                            11 -> "Walking"
                            17 -> "Hiking"
                            else -> "Strava Activity"
                        }
                        onSport(label)
                    }
                }
                pos += def.devFieldTotalBytes
            }

            else -> {
                pos += recordSize
            }
        }

        return pos
    }

    private fun readU16(b: ByteArray, o: Int, be: Boolean): Int {
        val b0 = b[o].toInt() and 0xFF
        val b1 = b[o + 1].toInt() and 0xFF
        return if (be) (b0 shl 8) or b1 else (b1 shl 8) or b0
    }

    private fun readS16(b: ByteArray, o: Int, be: Boolean): Int {
        return readU16(b, o, be).toShort().toInt()
    }

    private fun readU32LE(b: ByteArray, o: Int): Long {
        return ((b[o].toLong() and 0xFFL)) or
            ((b[o + 1].toLong() and 0xFFL) shl 8) or
            ((b[o + 2].toLong() and 0xFFL) shl 16) or
            ((b[o + 3].toLong() and 0xFFL) shl 24)
    }

    private fun readU32(b: ByteArray, o: Int, be: Boolean): Long {
        val b0 = b[o].toLong() and 0xFFL
        val b1 = b[o + 1].toLong() and 0xFFL
        val b2 = b[o + 2].toLong() and 0xFFL
        val b3 = b[o + 3].toLong() and 0xFFL
        return if (be) {
            (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        } else {
            b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        }
    }

    private fun readS32(b: ByteArray, o: Int, be: Boolean): Int {
        return readU32(b, o, be).toInt()
    }
}
