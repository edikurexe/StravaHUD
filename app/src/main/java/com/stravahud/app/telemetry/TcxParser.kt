package com.stravahud.app.telemetry

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

object TcxParser {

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

        var inTrackpoint = false
        var inHeartRate = false
        var curTimeMs: Long? = null
        var curLat: Double? = null
        var curLon: Double? = null
        var curEle: Double? = null
        var curDist: Double? = null
        var curHr: Int? = null
        var curCad: Int? = null
        var curSpeed: Double? = null
        var curPower: Int? = null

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
                        "activity" -> {
                            val sport = parser.getAttributeValue(null, "Sport")
                            if (!sport.isNullOrBlank() && trackName == null) {
                                trackName = "$sport Activity"
                            }
                        }

                        "trackpoint" -> {
                            inTrackpoint = true
                            inHeartRate = false
                            curTimeMs = null
                            curLat = null
                            curLon = null
                            curEle = null
                            curDist = null
                            curHr = null
                            curCad = null
                            curSpeed = null
                            curPower = null
                        }

                        "heartratebpm" -> if (inTrackpoint) inHeartRate = true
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

                    if (!inTrackpoint && tag == "notes" && value.isNotEmpty()) {
                        trackName = value
                    } else if (inTrackpoint) {
                        when (tag) {
                            "time" -> curTimeMs = GpxParser.parseIsoTime(value)
                            "latitudedegrees" -> curLat = value.toDoubleOrNull()
                            "longitudedegrees" -> curLon = value.toDoubleOrNull()
                            "altitudemeters" -> curEle = value.toDoubleOrNull()
                            "distancemeters" -> curDist = value.toDoubleOrNull()
                            "value" -> if (inHeartRate) curHr = value.toDoubleOrNull()?.toInt()
                            "heartratebpm" -> inHeartRate = false
                            "cadence", "runcadence" -> curCad = value.toDoubleOrNull()?.toInt()
                            "speed" -> curSpeed = value.toDoubleOrNull()
                            "watts", "power" -> curPower = value.toDoubleOrNull()?.toInt()
                            "trackpoint" -> {
                                val ts = curTimeMs ?: (points.lastOrNull()?.epochMs?.plus(1000L) ?: 0L)
                                points.add(
                                    RawTelemetryPoint(
                                        epochMs = ts,
                                        lat = curLat,
                                        lon = curLon,
                                        elevationM = curEle,
                                        speedMps = curSpeed,
                                        distanceM = curDist,
                                        heartRateBpm = curHr,
                                        cadenceRpm = curCad,
                                        powerWatts = curPower
                                    )
                                )
                                inTrackpoint = false
                            }
                        }
                    }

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
}
