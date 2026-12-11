package com.stravahud.app.telemetry

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.time.Instant
import java.time.OffsetDateTime

object GpxParser {

    data class ParseResult(
        val trackName: String?,
        val points: List<RawTelemetryPoint>
    )

    fun parse(inputStream: InputStream): ParseResult {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(inputStream, null)
        }

        var trackName: String? = null
        val points = ArrayList<RawTelemetryPoint>(1024)

        var inTrk = false
        var inTrkPt = false
        var curLat: Double? = null
        var curLon: Double? = null
        var curEle: Double? = null
        var curTimeMs: Long? = null
        var curHr: Int? = null
        var curCad: Int? = null
        var curPower: Int? = null
        var curSpeed: Double? = null
        var curTemp: Double? = null

        var currentTag: String? = null
        val textBuffer = StringBuilder()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = localTag(parser.name)
                    currentTag = tag
                    textBuffer.setLength(0)

                    when (tag) {
                        "trk" -> inTrk = true
                        "trkpt", "rtept" -> {
                            inTrkPt = true
                            curLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull()
                            curLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull()
                            curEle = null
                            curTimeMs = null
                            curHr = null
                            curCad = null
                            curPower = null
                            curSpeed = null
                            curTemp = null
                        }
                    }
                }

                XmlPullParser.TEXT -> {
                    if (currentTag != null) {
                        textBuffer.append(parser.text)
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = localTag(parser.name)
                    val value = textBuffer.toString().trim()

                    if (inTrk && !inTrkPt && tag == "name" && trackName.isNullOrBlank() && value.isNotEmpty()) {
                        trackName = value
                    } else if (inTrkPt) {
                        when (tag) {
                            "ele" -> curEle = value.toDoubleOrNull()
                            "time" -> curTimeMs = parseIsoTime(value)
                            "hr", "heartrate" -> curHr = value.toDoubleOrNull()?.toInt()
                            "cad", "cadence", "runcadence" -> curCad = value.toDoubleOrNull()?.toInt()
                            "power", "watts", "powerinwatts", "pwr" -> curPower = value.toDoubleOrNull()?.toInt()
                            "speed" -> curSpeed = value.toDoubleOrNull()
                            "atemp", "temp" -> curTemp = value.toDoubleOrNull()
                            "trkpt", "rtept" -> {
                                val ts = curTimeMs ?: (points.lastOrNull()?.epochMs?.plus(1000L) ?: 0L)
                                points.add(
                                    RawTelemetryPoint(
                                        epochMs = ts,
                                        lat = curLat,
                                        lon = curLon,
                                        elevationM = curEle,
                                        speedMps = curSpeed,
                                        heartRateBpm = curHr,
                                        cadenceRpm = curCad,
                                        powerWatts = curPower,
                                        temperatureC = curTemp
                                    )
                                )
                                inTrkPt = false
                            }
                        }
                    }

                    if (tag == "trk") inTrk = false
                    currentTag = null
                    textBuffer.setLength(0)
                }
            }
            eventType = parser.next()
        }

        return ParseResult(trackName = trackName, points = points)
    }

    private fun localTag(rawName: String): String {
        val idx = rawName.lastIndexOf(':')
        return if (idx >= 0) rawName.substring(idx + 1).lowercase() else rawName.lowercase()
    }

    internal fun parseIsoTime(raw: String): Long? {
        if (raw.isEmpty()) return null
        return try {
            Instant.parse(raw).toEpochMilli()
        } catch (_: Exception) {
            try {
                OffsetDateTime.parse(raw).toInstant().toEpochMilli()
            } catch (_: Exception) {
                null
            }
        }
    }
}
