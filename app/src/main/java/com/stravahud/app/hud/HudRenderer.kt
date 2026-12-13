package com.stravahud.app.hud

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.stravahud.app.telemetry.TelemetryFrame
import com.stravahud.app.telemetry.TelemetryTrack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * High-performance Canvas HUD renderer shared between live Compose preview and
 * hardware-accelerated Media3 Transformer CanvasOverlay export.
 * Reuses Paint/Path/RectF objects to minimize allocations at 30/60fps.
 */
class HudRenderer {

    private val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val accentFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val arcTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcActivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bigNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.LEFT
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 220, 228, 240)
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textAlign = Paint.Align.LEFT
    }
    private val subtleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(235, 5, 8, 14)
    }
    private val arcCasingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(205, 4, 7, 12)
    }
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var highContrastActive = true
    private var isRunningMode = false
    private val rectF = RectF()
    private val pathA = Path()
    private val pathB = Path()
    private val clockFormat = SimpleDateFormat("HH:mm", Locale.US)

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        isBlackBlendMode: Boolean = false
    ) {
        if (width <= 0 || height <= 0) return

        val w = width.toFloat()
        val h = height.toFloat()
        val isPortrait = h > w * 1.05f
        val u = (min(w, h) / 1000f) * config.scale.coerceIn(0.65f, 1.35f)

        val effectiveOpacity = if (isBlackBlendMode) 0f else config.cardOpacity.coerceIn(0f, 0.92f)
        highContrastActive = config.highContrastDaylight && !isBlackBlendMode
        isRunningMode = config.preset.isRunning || config.unit == SpeedUnit.PACE_MIN_KM

        if (config.daylightScrim && !isBlackBlendMode) {
            drawDaylightScrim(canvas, w, h)
        }

        when (config.preset) {
            HudPreset.PRO_PELOTON_POWER -> drawProPelotonPower(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.INSTA360_DUAL_ARC -> drawInsta360DualArc(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.INSTA360_SPORT -> drawInsta360Sport(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.GARMIN_VIRB -> drawGarminVirb(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.GARMIN_EDGE_CLIMBPRO -> drawGarminEdgeClimbPro(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.DJI_MIMO -> drawDjiMimo(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.GOPRO_TELEMETRY -> drawGoProTelemetry(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.STRAVA_PRO -> drawStravaPro(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.REELS_VERTICAL -> drawReelsVertical(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.MINIMAL_CINEMA -> drawMinimalCinema(canvas, w, h, u, isPortrait, track, frame, config)
            HudPreset.GARMIN_FORERUNNER -> drawGarminForerunner(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.NRC_AESTHETIC_RUN -> drawNrcAestheticRun(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.MARATHON_BROADCAST -> drawMarathonBroadcast(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
            HudPreset.TRAIL_RUN_PRO -> drawTrailRunPro(canvas, w, h, u, isPortrait, track, frame, config, effectiveOpacity)
        }
    }

    // -------------------------------------------------------------------------
    // PRESET 0: INSTA360 DUAL-ARC ( ) COCKPIT HUD (Left Arc HR, Right Arc Speed)
    // -------------------------------------------------------------------------
    private fun drawInsta360DualArc(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 38f * u
        val bottomY = h - (if (isPortrait) h * 0.085f else margin)
        val accent = config.accent.colorInt

        // Top-Left: Subtle Compass & Clock Stamp
        if (config.showCompassClock) {
            setDropShadow(valuePaint, u)
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 23f * u
            valuePaint.color = Color.argb(245, 250, 252, 255)
            drawCrispText(
                canvas,
                "${cardinalFromDeg(frame.headingDeg)} ${frame.headingDeg.roundToInt()}°   •   ${formatClock(frame.epochMs)}",
                margin,
                margin + 26f * u,
                valuePaint
            )
            clearDropShadow(valuePaint)
        }

        // Top-Right: Classic Clean Full-Route GPS Mini-Map
        if (config.showMiniMap && track.hasGps) {
            val mapSize = (if (isPortrait) 205f else 215f) * u
            drawMiniMapCard(
                canvas,
                w - margin - mapSize,
                margin,
                mapSize,
                mapSize,
                track,
                frame,
                config,
                cardOpacity,
                u,
                showCard = true
            )
        }

        // CENTER DUAL-ARC BRACKETS: (   )
        // Left arc '(' = Heart Rate (or Grade fallback if no HR sensor)
        // Right arc ')' = Speed
        if (config.showSpeedometer || config.showBiometrics) {
            val cx = w * 0.5f
            val cy = if (isPortrait) h * 0.56f else h * 0.54f
            val maxRByW = (w * 0.5f) - (if (isPortrait) 96f * u else 160f * u)
            val maxRByH = (h * 0.36f)
            val baseR = (if (isPortrait) w * 0.42f else min(w, h) * 0.40f) * config.scale.coerceIn(0.7f, 1.25f)
            val radius = baseR.coerceIn(135f * u, min(maxRByW, maxRByH).coerceAtLeast(145f * u))

            val arcHalfSweep = 38f // 76-degree tall symmetrical curved brackets (  )
            val arcStroke = 11f * u
            rectF.set(cx - radius, cy - radius, cx + radius, cy + radius)

            // Subtle ticks along outer edge of both brackets
            val tickCount = 16
            val tickOuterR = radius + 16f * u
            val tickInnerR = radius + 8f * u

            // --- LEFT BRACKET '(' : HEART RATE (or Grade fallback) ---
            if (config.showBiometrics) {
                val leftStart = 180f - arcHalfSweep // 142 deg (bottom-left)
                val leftSweep = arcHalfSweep * 2f   // +76 deg clockwise UP to 218 deg (top-left)

                val hr = frame.heartRateBpm
                val leftFrac: Float
                val leftColor: Int
                val leftMainVal: String
                val leftUnit: String
                val leftSub: String

                if (hr != null) {
                    leftFrac = ((hr - 60f) / 140f).coerceIn(0.05f, 1f)
                    val z = hrZoneIndex(hr)
                    leftColor = hrZoneColor(z)
                    leftMainVal = "$hr"
                    leftUnit = "BPM"
                    leftSub = "♥ ZONE $z"
                } else {
                    leftFrac = ((frame.gradePercent.toFloat() + 10f) / 25f).coerceIn(0.05f, 1f)
                    leftColor = gradeColor(frame.gradePercent)
                    leftMainVal = formatGrade(frame.gradePercent)
                    leftUnit = "GRADE"
                    leftSub = "${formatElev(frame.elevationM, config.unit)} ${config.unit.shortElev}"
                }

                // Ticks along left '(' (with dark daylight backing)
                for (i in 0..tickCount) {
                    val f = i.toFloat() / tickCount
                    val deg = leftStart + leftSweep * f
                    val rad = Math.toRadians(deg.toDouble())
                    val isMaj = i % 4 == 0
                    val lit = f <= leftFrac + 0.01f
                    val rIn = if (isMaj) tickInnerR - 2f * u else tickInnerR + 1f * u
                    val x0 = cx + (rIn * cos(rad)).toFloat()
                    val y0 = cy + (rIn * sin(rad)).toFloat()
                    val x1 = cx + (tickOuterR * cos(rad)).toFloat()
                    val y1 = cy + (tickOuterR * sin(rad)).toFloat()
                    val tickW = (if (isMaj) 3.4f else 2.0f) * u
                    if (highContrastActive) {
                        arcCasingPaint.strokeWidth = tickW + 4f * u
                        canvas.drawLine(x0, y0, x1, y1, arcCasingPaint)
                    }
                    strokePaint.color = if (lit) leftColor else Color.argb(175, 255, 255, 255)
                    strokePaint.strokeWidth = tickW
                    canvas.drawLine(x0, y0, x1, y1, strokePaint)
                }

                // Track + Active HR Arc (with tight dark daylight rim casing)
                if (highContrastActive) {
                    arcCasingPaint.strokeWidth = arcStroke + 7.5f * u
                    canvas.drawArc(rectF, leftStart, leftSweep, false, arcCasingPaint)
                }
                arcTrackPaint.color = Color.argb(if (highContrastActive) 135 else 85, 255, 255, 255)
                arcTrackPaint.strokeWidth = arcStroke
                canvas.drawArc(rectF, leftStart, leftSweep, false, arcTrackPaint)

                val activeLeftSweep = leftSweep * leftFrac
                arcActivePaint.color = leftColor
                arcActivePaint.strokeWidth = arcStroke
                canvas.drawArc(rectF, leftStart, activeLeftSweep, false, arcActivePaint)

                // Glowing tip dot on left arc
                val tipRad = Math.toRadians((leftStart + activeLeftSweep).toDouble())
                val tx = cx + (radius * cos(tipRad)).toFloat()
                val ty = cy + (radius * sin(tipRad)).toFloat()
                accentFillPaint.color = Color.argb(120, Color.red(leftColor), Color.green(leftColor), Color.blue(leftColor))
                canvas.drawCircle(tx, ty, 12f * u, accentFillPaint)
                accentFillPaint.color = Color.WHITE
                canvas.drawCircle(tx, ty, 5.5f * u, accentFillPaint)

                // HR Numeric Readout tucked neatly beside left '(' apex
                val textX = cx - radius + 28f * u
                setDropShadow(valuePaint, u)
                setDropShadow(labelPaint, u)
                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 18f * u
                labelPaint.color = leftColor
                drawCrispText(canvas, leftSub, textX, cy - 34f * u, labelPaint)

                valuePaint.textAlign = Paint.Align.LEFT
                valuePaint.textSize = (if (isPortrait) 52f else 62f) * u
                valuePaint.color = Color.WHITE
                drawCrispText(canvas, leftMainVal, textX, cy + 20f * u, valuePaint)

                labelPaint.textSize = 18f * u
                labelPaint.color = Color.argb(235, 238, 244, 255)
                drawCrispText(canvas, leftUnit, textX, cy + 46f * u, labelPaint)
                clearDropShadow(valuePaint)
                clearDropShadow(labelPaint)
            }

            // --- RIGHT BRACKET ')' : SPEED ---
            if (config.showSpeedometer) {
                val rightStart = arcHalfSweep          // +38 deg (bottom-right)
                val rightSweep = -arcHalfSweep * 2f    // -76 deg counter-clockwise UP to -38 deg (top-right)
                val spdFrac = (frame.speedKmh.toFloat() / config.maxGaugeSpeedKmh.coerceAtLeast(15f)).coerceIn(0f, 1f)

                // Ticks along right ')' (with dark daylight backing)
                for (i in 0..tickCount) {
                    val f = i.toFloat() / tickCount
                    val deg = rightStart + rightSweep * f
                    val rad = Math.toRadians(deg.toDouble())
                    val isMaj = i % 4 == 0
                    val lit = f <= spdFrac + 0.01f
                    val rIn = if (isMaj) tickInnerR - 2f * u else tickInnerR + 1f * u
                    val x0 = cx + (rIn * cos(rad)).toFloat()
                    val y0 = cy + (rIn * sin(rad)).toFloat()
                    val x1 = cx + (tickOuterR * cos(rad)).toFloat()
                    val y1 = cy + (tickOuterR * sin(rad)).toFloat()
                    val tickW = (if (isMaj) 3.4f else 2.0f) * u
                    if (highContrastActive) {
                        arcCasingPaint.strokeWidth = tickW + 4f * u
                        canvas.drawLine(x0, y0, x1, y1, arcCasingPaint)
                    }
                    strokePaint.color = if (lit) accent else Color.argb(175, 255, 255, 255)
                    strokePaint.strokeWidth = tickW
                    canvas.drawLine(x0, y0, x1, y1, strokePaint)
                }

                // Track + Active Speed Arc (with tight dark daylight rim casing)
                if (highContrastActive) {
                    arcCasingPaint.strokeWidth = arcStroke + 7.5f * u
                    canvas.drawArc(rectF, rightStart, rightSweep, false, arcCasingPaint)
                }
                arcTrackPaint.color = Color.argb(if (highContrastActive) 135 else 85, 255, 255, 255)
                arcTrackPaint.strokeWidth = arcStroke
                canvas.drawArc(rectF, rightStart, rightSweep, false, arcTrackPaint)

                val activeRightSweep = rightSweep * spdFrac
                if (kotlin.math.abs(activeRightSweep) > 0.5f) {
                    arcActivePaint.color = accent
                    arcActivePaint.strokeWidth = arcStroke
                    canvas.drawArc(rectF, rightStart, activeRightSweep, false, arcActivePaint)

                    val tipRad = Math.toRadians((rightStart + activeRightSweep).toDouble())
                    val tx = cx + (radius * cos(tipRad)).toFloat()
                    val ty = cy + (radius * sin(tipRad)).toFloat()
                    accentFillPaint.color = Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent))
                    canvas.drawCircle(tx, ty, 12f * u, accentFillPaint)
                    accentFillPaint.color = Color.WHITE
                    canvas.drawCircle(tx, ty, 5.5f * u, accentFillPaint)
                }

                // Speed Numeric Readout tucked neatly beside right ')' apex
                val textX = cx + radius - 28f * u
                setDropShadow(valuePaint, u)
                setDropShadow(labelPaint, u)
                labelPaint.textAlign = Paint.Align.RIGHT
                labelPaint.textSize = 18f * u
                labelPaint.color = accent
                drawCrispText(canvas, config.unit.shortSpeed, textX, cy - 34f * u, labelPaint)

                valuePaint.textAlign = Paint.Align.RIGHT
                valuePaint.textSize = (if (isPortrait) 54f else 66f) * u
                valuePaint.color = Color.WHITE
                drawCrispText(canvas, formatPrimarySpeed(frame, config.unit), textX, cy + 20f * u, valuePaint)

                labelPaint.textSize = 17f * u
                labelPaint.color = Color.argb(230, 232, 240, 252)
                drawCrispText(canvas, "AVG ${formatAvgSpeed(frame, config.unit)}", textX, cy + 46f * u, labelPaint)
                clearDropShadow(valuePaint)
                clearDropShadow(labelPaint)
            }
        }

        // Bottom Strip: Clean Compact Trip Metrics + Optional Elevation Profile
        var curBottom = bottomY
        if (config.showTripStats) {
            val parts = mutableListOf<String>()
            parts.add("${formatDistance(frame, config.unit)} ${config.unit.shortDist}")
            parts.add("${formatElev(frame.elevationM, config.unit)} ${config.unit.shortElev}")
            parts.add(formatGrade(frame.gradePercent))
            frame.powerWatts?.let { if (config.showBiometrics) parts.add("⚡ ${it}W") }
            frame.cadenceRpm?.let { if (config.showBiometrics) parts.add("${it} RPM") }
            parts.add(formatElapsed(frame.movingTimeSec))

            val pillH = 54f * u
            val pillTop = curBottom - pillH
            val pillW = (w - margin * 2f).coerceAtMost(760f * u)
            val pillLeft = (w - pillW) * 0.5f
            drawGlassCard(canvas, pillLeft, pillTop, pillLeft + pillW, curBottom, 27f * u, cardOpacity * 0.8f, u)

            setDropShadow(valuePaint, u)
            valuePaint.textAlign = Paint.Align.CENTER
            valuePaint.textSize = (if (isPortrait) 20f else 23f) * u
            valuePaint.color = Color.WHITE
            drawCrispText(canvas, parts.joinToString("   •   "), w * 0.5f, pillTop + pillH * 0.66f, valuePaint)
            clearDropShadow(valuePaint)
            curBottom = pillTop - 12f * u
        }

        if (config.showElevationGraph) {
            val gW = (w - margin * 2f).coerceAtMost(540f * u)
            val gH = 62f * u
            drawElevationGraphCard(
                canvas,
                (w - gW) * 0.5f,
                curBottom - gH,
                gW,
                gH,
                track,
                frame,
                config,
                cardOpacity * 0.65f,
                u,
                showCard = false
            )
        }
    }

    // -------------------------------------------------------------------------
    // PRESET 1: INSTA360 SPORT (Arc Speedometer + Translucent Glass Pills + Map)
    // -------------------------------------------------------------------------
    private fun drawInsta360Sport(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 38f * u
        val bottomY = h - (if (isPortrait) h * 0.08f else margin)

        // Top-Left: Compass + Clock + Activity Pill
        if (config.showCompassClock) {
            val pillW = 240f * u
            val pillH = 54f * u
            drawGlassCard(canvas, margin, margin, margin + pillW, margin + pillH, 27f * u, cardOpacity, u)
            // Accent dot
            accentFillPaint.color = config.accent.colorInt
            canvas.drawCircle(margin + 24f * u, margin + pillH * 0.5f, 7f * u, accentFillPaint)

            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 24f * u
            valuePaint.color = Color.WHITE
            val compassStr = "${cardinalFromDeg(frame.headingDeg)} ${frame.headingDeg.roundToInt()}°"
            val clockStr = formatClock(frame.epochMs)
            canvas.drawText("$compassStr   •   $clockStr", margin + 44f * u, margin + pillH * 0.66f, valuePaint)
        }

        // Top-Right: GPS Mini-Map
        if (config.showMiniMap && track.hasGps) {
            val mapSize = (if (isPortrait) 215f else 220f) * u
            val mapLeft = w - margin - mapSize
            val mapTop = margin
            drawMiniMapCard(canvas, mapLeft, mapTop, mapSize, mapSize, track, frame, config, cardOpacity, u, showCard = true)
        }

        // Bottom-Left: Dynamic Arc Speedometer
        val gaugeSize = (if (isPortrait) 235f else 255f) * u
        val gaugeLeft = margin
        val gaugeTop = bottomY - gaugeSize
        if (config.showSpeedometer) {
            drawInstaArcSpeedometer(canvas, gaugeLeft, gaugeTop, gaugeSize, frame, config, cardOpacity, u)
        }

        // Bottom-Right / Center: Stats & Elevation Stack
        val statsLeft = if (config.showSpeedometer && !isPortrait) gaugeLeft + gaugeSize + 24f * u else if (config.showSpeedometer) gaugeLeft + gaugeSize + 18f * u else margin
        val statsRight = w - margin
        val statsWidth = (statsRight - statsLeft).coerceAtLeast(220f * u)

        var currentBottom = bottomY

        // Trip Stats Capsule
        if (config.showTripStats) {
            val stripH = (if (isPortrait) 108f else 112f) * u
            val top = currentBottom - stripH
            drawGlassCard(canvas, statsLeft, top, statsRight, currentBottom, 22f * u, cardOpacity, u)

            // Accent left vertical bar
            accentFillPaint.color = config.accent.colorInt
            rectF.set(statsLeft + 10f * u, top + 16f * u, statsLeft + 17f * u, currentBottom - 16f * u)
            canvas.drawRoundRect(rectF, 4f * u, 4f * u, accentFillPaint)

            val cols = if (isPortrait) 2 else 4
            val items = listOf(
                Pair("DIST", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}"),
                Pair("ELEV", "${formatElev(frame.elevationM, config.unit)} ${config.unit.shortElev}"),
                Pair("GRADE", formatGrade(frame.gradePercent)),
                Pair("TIME", formatElapsed(frame.movingTimeSec))
            )

            val innerLeft = statsLeft + 28f * u
            val innerW = (statsRight - innerLeft - 14f * u).coerceAtLeast(100f * u)
            if (cols == 4) {
                val colW = innerW / 4f
                for (i in items.indices) {
                    val cx = innerLeft + i * colW
                    val isGrade = i == 2
                    val valColor = if (isGrade) gradeColor(frame.gradePercent) else Color.WHITE
                    drawStatCell(canvas, cx, top + 34f * u, items[i].first, items[i].second, 18f * u, 30f * u, valColor, u)
                }
            } else {
                val colW = innerW / 2f
                drawStatCell(canvas, innerLeft, top + 24f * u, items[0].first, items[0].second, 15f * u, 26f * u, Color.WHITE, u)
                drawStatCell(canvas, innerLeft + colW, top + 24f * u, items[2].first, items[2].second, 15f * u, 26f * u, gradeColor(frame.gradePercent), u)
                drawStatCell(canvas, innerLeft, top + 72f * u, items[1].first, items[1].second, 15f * u, 24f * u, Color.WHITE, u)
                drawStatCell(canvas, innerLeft + colW, top + 72f * u, items[3].first, items[3].second, 15f * u, 24f * u, Color.WHITE, u)
            }

            currentBottom = top - 14f * u
        }

        // Elevation Profile Graph
        if (config.showElevationGraph) {
            val graphH = (if (isPortrait) 82f else 90f) * u
            val top = currentBottom - graphH
            drawElevationGraphCard(canvas, statsLeft, top, statsWidth, graphH, track, frame, config, cardOpacity, u, showCard = true)
            currentBottom = top - 14f * u
        }

        // Biometrics Pill (HR / Power / Cadence)
        if (config.showBiometrics && (frame.heartRateBpm != null || frame.powerWatts != null || frame.cadenceRpm != null)) {
            val bioH = 56f * u
            val bioTop = currentBottom - bioH
            drawBiometricsRow(canvas, statsLeft, bioTop, statsWidth, bioH, frame, cardOpacity, u, showCard = true)
        }
    }

    // -------------------------------------------------------------------------
    // PRESET 2: GOPRO QUIK TELEMETRY (Radial Tick Dial + Shadow Vector HUD)
    // -------------------------------------------------------------------------
    private fun drawGoProTelemetry(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 42f * u
        val bottomY = h - (if (isPortrait) h * 0.08f else margin)

        // Top-Left: Crisp GoPro Time & Heading Stamp
        if (config.showCompassClock) {
            setDropShadow(valuePaint, u)
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 26f * u
            valuePaint.color = Color.WHITE
            val text = "${formatElapsed(frame.movingTimeSec)}   |   ${cardinalFromDeg(frame.headingDeg)} ${frame.headingDeg.roundToInt()}°   |   ${formatClock(frame.epochMs)}"
            canvas.drawText(text, margin, margin + 28f * u, valuePaint)
            clearDropShadow(valuePaint)
        }

        // Top-Right: Floating Vector GPS Path (classic GoPro transparent style)
        if (config.showMiniMap && track.hasGps) {
            val mapSize = 225f * u
            drawMiniMapCard(
                canvas, w - margin - mapSize, margin, mapSize, mapSize,
                track, frame, config, cardOpacity * 0.45f, u, showCard = false
            )
        }

        // Bottom-Left: Full Radial GoPro Dial Gauge
        val dialSize = (if (isPortrait) 250f else 285f) * u
        if (config.showSpeedometer) {
            drawGoProRadialDial(canvas, margin, bottomY - dialSize, dialSize, frame, config, u)
        }

        // Bottom-Right: Clean GoPro Uppercase Telemetry Stack (no heavy box, crisp drop shadow)
        val rightX = w - margin
        var bioY = bottomY - 12f * u

        if (config.showBiometrics && (frame.heartRateBpm != null || frame.powerWatts != null || frame.cadenceRpm != null)) {
            val parts = buildList {
                frame.heartRateBpm?.let { add("♥ $it BPM") }
                frame.powerWatts?.let { add("⚡ ${it}W") }
                frame.cadenceRpm?.let { add("⟳ $it RPM") }
            }.joinToString("   ")
            setDropShadow(valuePaint, u)
            valuePaint.textAlign = Paint.Align.RIGHT
            valuePaint.textSize = 28f * u
            valuePaint.color = Color.WHITE
            drawCrispText(canvas, parts, rightX, bioY, valuePaint)
            clearDropShadow(valuePaint)
            bioY -= 44f * u
        }

        if (config.showTripStats) {
            setDropShadow(valuePaint, u)
            setDropShadow(labelPaint, u)
            val cols = listOf(
                Triple("DISTANCE", formatDistance(frame, config.unit), config.unit.shortDist),
                Triple("ALTITUDE", formatElev(frame.elevationM, config.unit), config.unit.shortElev),
                Triple("SLOPE", formatGrade(frame.gradePercent), "")
            )
            var cursorX = rightX
            val spacing = (if (isPortrait) 138f else 165f) * u
            for (i in cols.indices.reversed()) {
                val (lbl, mainVal, unitStr) = cols[i]
                labelPaint.textAlign = Paint.Align.RIGHT
                labelPaint.textSize = 18f * u
                labelPaint.color = Color.argb(235, 232, 240, 252)
                drawCrispText(canvas, lbl, cursorX, bioY - 40f * u, labelPaint)

                valuePaint.textAlign = Paint.Align.RIGHT
                valuePaint.textSize = 38f * u
                valuePaint.color = if (i == 2) gradeColor(frame.gradePercent) else Color.WHITE
                drawCrispText(canvas, "$mainVal $unitStr".trim(), cursorX, bioY, valuePaint)
                cursorX -= spacing
            }
            clearDropShadow(valuePaint)
            clearDropShadow(labelPaint)
            bioY -= 72f * u
        }

        // Elevation Ribbon above right telemetry or center
        if (config.showElevationGraph) {
            val graphW = if (isPortrait) (w - margin * 2f - (if (config.showSpeedometer) dialSize + 20f * u else 0f)).coerceAtLeast(220f * u) else 440f * u
            val graphH = 82f * u
            val graphLeft = rightX - graphW
            val graphTop = bioY - graphH
            drawElevationGraphCard(canvas, graphLeft, graphTop, graphW, graphH, track, frame, config, cardOpacity * 0.4f, u, showCard = false)
        }
    }

    // -------------------------------------------------------------------------
    // PRESET 3: STRAVA PRO (Signature Strava Orange Bar + Bold Athletic Layout)
    // -------------------------------------------------------------------------
    private fun drawStravaPro(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 38f * u
        val bottomY = h - (if (isPortrait) h * 0.08f else margin)
        val accent = config.accent.colorInt

        // Top-Left: Strava Activity Badge
        if (config.showCompassClock) {
            val badgeH = 54f * u
            val badgeW = 310f * u
            drawGlassCard(canvas, margin, margin, margin + badgeW, margin + badgeH, 12f * u, cardOpacity, u)
            accentFillPaint.color = accent
            canvas.drawRect(margin, margin, margin + 10f * u, margin + badgeH, accentFillPaint)

            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 23f * u
            valuePaint.color = Color.WHITE
            val title = track.name.take(20)
            canvas.drawText(title, margin + 24f * u, margin + 35f * u, valuePaint)
        }

        // Top-Right: Strava Route Map Card
        if (config.showMiniMap && track.hasGps) {
            val mapSize = 215f * u
            drawMiniMapCard(canvas, w - margin - mapSize, margin, mapSize, mapSize, track, frame, config, cardOpacity, u, showCard = true)
        }

        // Bottom Full-Width Athletic Telemetry Bar
        val barH = (if (isPortrait) 215f else 178f) * u
        val barTop = bottomY - barH
        drawGlassCard(canvas, margin, barTop, w - margin, bottomY, 20f * u, cardOpacity, u)

        // Signature top accent progress line across the card!
        accentFillPaint.color = Color.argb(70, 255, 255, 255)
        canvas.drawRect(margin + 20f * u, barTop, w - margin - 20f * u, barTop + 5f * u, accentFillPaint)
        accentFillPaint.color = accent
        val progW = (w - margin * 2f - 40f * u) * frame.progress.coerceIn(0f, 1f)
        canvas.drawRect(margin + 20f * u, barTop, margin + 20f * u + progW, barTop + 5f * u, accentFillPaint)

        var cursorX = margin + 26f * u

        // Big Bold Speed Block
        if (config.showSpeedometer) {
            val speedStr = formatPrimarySpeed(frame, config.unit)
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = (if (isPortrait) 86f else 98f) * u
            valuePaint.color = Color.WHITE
            canvas.drawText(speedStr, cursorX, barTop + (if (isPortrait) 104f else 112f) * u, valuePaint)

            labelPaint.textAlign = Paint.Align.LEFT
            labelPaint.textSize = 22f * u
            labelPaint.color = accent
            canvas.drawText(config.unit.shortSpeed, cursorX + 4f * u, barTop + (if (isPortrait) 136f else 146f) * u, labelPaint)

            // Avg speed subtitle
            labelPaint.textSize = 17f * u
            labelPaint.color = Color.argb(185, 220, 228, 240)
            canvas.drawText("AVG ${formatAvgSpeed(frame, config.unit)}", cursorX + 4f * u, barTop + (if (isPortrait) 164f else 166f) * u, labelPaint)

            cursorX += (if (isPortrait) 210f else 245f) * u
        }

        // Divider
        strokePaint.color = Color.argb(55, 255, 255, 255)
        strokePaint.strokeWidth = 2f * u
        canvas.drawLine(cursorX - 12f * u, barTop + 26f * u, cursorX - 12f * u, bottomY - 22f * u, strokePaint)

        // Middle: Key Stats Grid
        val rightEdge = w - margin - 22f * u
        val graphW = if (config.showElevationGraph && !isPortrait) 340f * u else 0f
        val statsRight = (rightEdge - graphW - (if (graphW > 0f) 20f * u else 0f)).coerceAtLeast(cursorX + 180f * u)

        if (config.showTripStats) {
            val areaW = statsRight - cursorX
            val colW = areaW / 2f
            drawStatCell(canvas, cursorX, barTop + 34f * u, "DISTANCE", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}", 17f * u, 32f * u, Color.WHITE, u)
            drawStatCell(canvas, cursorX + colW, barTop + 34f * u, "ELEV GAIN", "+${formatElev(frame.elevationGainM, config.unit)} ${config.unit.shortElev}", 17f * u, 32f * u, Color.WHITE, u)
            drawStatCell(canvas, cursorX, barTop + 106f * u, "GRADE", formatGrade(frame.gradePercent), 17f * u, 30f * u, gradeColor(frame.gradePercent), u)
            drawStatCell(canvas, cursorX + colW, barTop + 106f * u, "TIME", formatElapsed(frame.movingTimeSec), 17f * u, 30f * u, Color.WHITE, u)
        }

        // Biometrics row at bottom of card or above card
        if (config.showBiometrics && (frame.heartRateBpm != null || frame.powerWatts != null || frame.cadenceRpm != null)) {
            val bioH = 48f * u
            drawBiometricsRow(canvas, margin, barTop - bioH - 12f * u, (if (isPortrait) w - margin * 2f else 440f * u), bioH, frame, cardOpacity, u, showCard = true)
        }

        // Elevation Graph on right side (landscape) or above biometrics (portrait)
        if (config.showElevationGraph) {
            if (!isPortrait && graphW > 0f) {
                drawElevationGraphCard(
                    canvas, rightEdge - graphW, barTop + 20f * u, graphW, barH - 36f * u,
                    track, frame, config, 0f, u, showCard = false
                )
            } else {
                val elevY = barTop - 134f * u
                drawElevationGraphCard(
                    canvas, margin, elevY, w - margin * 2f, 64f * u,
                    track, frame, config, cardOpacity, u, showCard = true
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // PRESET 4: REELS / TIKTOK VERTICAL 9:16 (Respects Social UI Safe Zones)
    // -------------------------------------------------------------------------
    private fun drawReelsVertical(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 40f * u
        val topSafeY = if (isPortrait) h * 0.10f else margin
        val bottomSafeY = if (isPortrait) h * 0.80f else h - margin

        // Top-Left: Mini Map
        if (config.showMiniMap && track.hasGps) {
            val mapSize = 195f * u
            drawMiniMapCard(canvas, margin, topSafeY, mapSize, mapSize, track, frame, config, cardOpacity, u, showCard = true)
        }

        // Top-Right: Compact Speed + Grade Pill
        if (config.showCompassClock) {
            val pillW = 220f * u
            val pillH = 74f * u
            val left = w - margin - pillW
            drawGlassCard(canvas, left, topSafeY, w - margin, topSafeY + pillH, 20f * u, cardOpacity, u)
            drawStatCell(canvas, left + 20f * u, topSafeY + 22f * u, "ELEVATION", "${formatElev(frame.elevationM, config.unit)} ${config.unit.shortElev}", 15f * u, 28f * u, Color.WHITE, u)
            valuePaint.textAlign = Paint.Align.RIGHT
            valuePaint.textSize = 26f * u
            valuePaint.color = gradeColor(frame.gradePercent)
            canvas.drawText(formatGrade(frame.gradePercent), w - margin - 18f * u, topSafeY + 50f * u, valuePaint)
        }

        // Lower-Third Floating Dashboard (clear of TikTok/Reels caption & right-side icons!)
        val dashRight = if (isPortrait) w - margin - 30f * u else w - margin
        val dashH = 225f * u
        val dashTop = bottomSafeY - dashH
        drawGlassCard(canvas, margin, dashTop, dashRight, bottomSafeY, 26f * u, cardOpacity, u)

        var contentLeft = margin + 20f * u

        if (config.showSpeedometer) {
            val arcSize = 185f * u
            drawInstaArcSpeedometer(canvas, contentLeft, dashTop + 20f * u, arcSize, frame, config, 0f, u)
            contentLeft += arcSize + 18f * u
        }

        val rightBoxW = (dashRight - contentLeft - 20f * u).coerceAtLeast(160f * u)

        if (config.showTripStats) {
            val halfW = rightBoxW / 2f
            drawStatCell(canvas, contentLeft, dashTop + 34f * u, "DISTANCE", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}", 15f * u, 28f * u, Color.WHITE, u)
            drawStatCell(canvas, contentLeft + halfW, dashTop + 34f * u, "TIME", formatElapsed(frame.movingTimeSec), 15f * u, 28f * u, Color.WHITE, u)
        }

        if (config.showBiometrics && (frame.heartRateBpm != null || frame.powerWatts != null || frame.cadenceRpm != null)) {
            drawBiometricsRow(canvas, contentLeft, dashTop + 92f * u, rightBoxW, 44f * u, frame, 0f, u, showCard = false)
        }

        if (config.showElevationGraph) {
            drawElevationGraphCard(
                canvas, contentLeft, dashTop + 144f * u, rightBoxW, 64f * u,
                track, frame, config, 0f, u, showCard = false
            )
        }
    }

    // -------------------------------------------------------------------------
    // PRESET 5: MINIMAL CINEMA (Clean Editorial Typography, Zero Heavy Boxes)
    // -------------------------------------------------------------------------
    private fun drawMinimalCinema(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig
    ) {
        val margin = 44f * u
        val bottomY = h - (if (isPortrait) h * 0.09f else margin)

        if (config.showMiniMap && track.hasGps) {
            val mapSize = 185f * u
            drawMiniMapCard(canvas, w - margin - mapSize, margin, mapSize, mapSize, track, frame, config, 0f, u, showCard = false)
        }

        if (config.showSpeedometer) {
            setDropShadow(valuePaint, u)
            setDropShadow(labelPaint, u)
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 112f * u
            valuePaint.color = Color.WHITE
            val spdText = formatPrimarySpeed(frame, config.unit)
            drawCrispText(canvas, spdText, margin, bottomY - 58f * u, valuePaint)

            val spdWidth = valuePaint.measureText(spdText)
            labelPaint.textAlign = Paint.Align.LEFT
            labelPaint.textSize = 24f * u
            labelPaint.color = config.accent.colorInt
            drawCrispText(canvas, config.unit.shortSpeed, margin + spdWidth + 12f * u, bottomY - 64f * u, labelPaint)
            clearDropShadow(valuePaint)
            clearDropShadow(labelPaint)
        }

        if (config.showElevationGraph) {
            val graphW = if (isPortrait) (w - margin * 2f) * 0.45f else 320f * u
            drawElevationGraphCard(canvas, w - margin - graphW, bottomY - 135f * u, graphW, 64f * u, track, frame, config, 0f, u, showCard = false)
        }

        // Single clean bottom telemetry ticker line
        if (config.showTripStats || config.showBiometrics) {
            val tickerParts = mutableListOf<String>()
            if (config.showTripStats) {
                tickerParts.add("${formatDistance(frame, config.unit)} ${config.unit.shortDist}")
                tickerParts.add("${formatElev(frame.elevationM, config.unit)} ${config.unit.shortElev}")
                tickerParts.add(formatGrade(frame.gradePercent))
                tickerParts.add(formatElapsed(frame.movingTimeSec))
            }
            if (config.showBiometrics) {
                frame.heartRateBpm?.let { tickerParts.add("♥ $it") }
                frame.powerWatts?.let { tickerParts.add("${it}W") }
                frame.cadenceRpm?.let { tickerParts.add("${it}RPM") }
            }

            // Hairline accent bar
            accentFillPaint.color = config.accent.colorInt
            canvas.drawRect(margin, bottomY - 38f * u, margin + 44f * u, bottomY - 34f * u, accentFillPaint)

            setDropShadow(valuePaint, u)
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 24f * u
            valuePaint.color = Color.argb(235, 245, 248, 255)
            canvas.drawText(tickerParts.joinToString("   •   "), margin, bottomY - 6f * u, valuePaint)
            clearDropShadow(valuePaint)
        }
    }

    // =========================================================================
    // REUSABLE HUD WIDGET RENDERERS
    // =========================================================================

    private fun drawInstaArcSpeedometer(
        canvas: Canvas,
        left: Float,
        top: Float,
        size: Float,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float
    ) {
        val cx = left + size * 0.5f
        val cy = top + size * 0.5f
        val radius = size * 0.41f

        if (cardOpacity > 0.01f) {
            cardFillPaint.color = Color.argb((cardOpacity * 255).toInt(), 10, 14, 22)
            canvas.drawCircle(cx, cy, size * 0.49f, cardFillPaint)
            cardBorderPaint.color = Color.argb(45, 255, 255, 255)
            cardBorderPaint.strokeWidth = 2f * u
            canvas.drawCircle(cx, cy, size * 0.49f, cardBorderPaint)
        }

        val startAngle = 140f
        val totalSweep = 260f
        rectF.set(cx - radius, cy - radius, cx + radius, cy + radius)

        // Track background arc (with dark daylight casing)
        if (highContrastActive) {
            arcCasingPaint.strokeWidth = 21f * u
            canvas.drawArc(rectF, startAngle, totalSweep, false, arcCasingPaint)
        }
        arcTrackPaint.color = Color.argb(if (highContrastActive) 125 else 75, 255, 255, 255)
        arcTrackPaint.strokeWidth = 14f * u
        canvas.drawArc(rectF, startAngle, totalSweep, false, arcTrackPaint)

        // Active sweep arc
        val speedFrac = (frame.speedKmh.toFloat() / config.maxGaugeSpeedKmh.coerceAtLeast(15f)).coerceIn(0f, 1f)
        val activeSweep = totalSweep * speedFrac
        if (activeSweep > 1f) {
            arcActivePaint.color = config.accent.colorInt
            arcActivePaint.strokeWidth = 14f * u
            canvas.drawArc(rectF, startAngle, activeSweep, false, arcActivePaint)

            // Glowing tip indicator dot
            val tipRad = Math.toRadians((startAngle + activeSweep).toDouble())
            val tx = cx + (radius * cos(tipRad)).toFloat()
            val ty = cy + (radius * sin(tipRad)).toFloat()
            accentFillPaint.color = Color.argb(95, Color.red(config.accent.colorInt), Color.green(config.accent.colorInt), Color.blue(config.accent.colorInt))
            canvas.drawCircle(tx, ty, 13f * u, accentFillPaint)
            accentFillPaint.color = Color.WHITE
            canvas.drawCircle(tx, ty, 6f * u, accentFillPaint)
        }

        // Center big speed value
        setDropShadow(bigNumPaint, u)
        bigNumPaint.textAlign = Paint.Align.CENTER
        bigNumPaint.color = Color.WHITE
        bigNumPaint.textSize = size * 0.30f
        val spdText = formatPrimarySpeed(frame, config.unit)
        drawCrispText(canvas, spdText, cx, cy + size * 0.08f, bigNumPaint)
        clearDropShadow(bigNumPaint)

        // Unit label
        labelPaint.textAlign = Paint.Align.CENTER
        labelPaint.textSize = size * 0.095f
        labelPaint.color = config.accent.colorInt
        drawCrispText(canvas, config.unit.shortSpeed, cx, cy + size * 0.24f, labelPaint)

        // Bottom Avg speed mini tag
        labelPaint.textSize = size * 0.075f
        labelPaint.color = Color.argb(225, 228, 236, 248)
        drawCrispText(canvas, "AVG ${formatAvgSpeed(frame, config.unit)}", cx, cy + size * 0.38f, labelPaint)
    }

    private fun drawGoProRadialDial(
        canvas: Canvas,
        left: Float,
        top: Float,
        size: Float,
        frame: TelemetryFrame,
        config: HudConfig,
        u: Float
    ) {
        val cx = left + size * 0.5f
        val cy = top + size * 0.5f
        val outerR = size * 0.45f
        val innerR = size * 0.37f
        val startAngle = 135f
        val totalSweep = 270f
        val speedFrac = (frame.speedKmh.toFloat() / config.maxGaugeSpeedKmh.coerceAtLeast(15f)).coerceIn(0f, 1f)

        // Subtle dark circular vignette for readability on bright snow/sky
        subtleFillPaint.color = Color.argb(if (highContrastActive) 150 else 95, 6, 10, 18)
        canvas.drawCircle(cx, cy, size * 0.48f, subtleFillPaint)

        // Tick marks (24 minor + 6 major ticks)
        val tickCount = 24
        for (i in 0..tickCount) {
            val frac = i.toFloat() / tickCount
            val angleDeg = startAngle + totalSweep * frac
            val rad = Math.toRadians(angleDeg.toDouble())
            val isMajor = i % 4 == 0
            val r0 = if (isMajor) innerR - 6f * u else innerR + 2f * u
            val r1 = outerR
            val isLit = frac <= speedFrac + 0.005f
            strokePaint.color = if (isLit) config.accent.colorInt else Color.argb(165, 255, 255, 255)
            strokePaint.strokeWidth = (if (isMajor) 4.5f else 2.2f) * u
            canvas.drawLine(
                cx + (r0 * cos(rad)).toFloat(),
                cy + (r0 * sin(rad)).toFloat(),
                cx + (r1 * cos(rad)).toFloat(),
                cy + (r1 * sin(rad)).toFloat(),
                strokePaint
            )
        }

        // Sweep needle
        val needleRad = Math.toRadians((startAngle + totalSweep * speedFrac).toDouble())
        strokePaint.color = config.accent.colorInt
        strokePaint.strokeWidth = 5.5f * u
        canvas.drawLine(
            cx + (size * 0.16f * cos(needleRad)).toFloat(),
            cy + (size * 0.16f * sin(needleRad)).toFloat(),
            cx + ((outerR - 4f * u) * cos(needleRad)).toFloat(),
            cy + ((outerR - 4f * u) * sin(needleRad)).toFloat(),
            strokePaint
        )

        // Center digital readout
        setDropShadow(bigNumPaint, u)
        bigNumPaint.textAlign = Paint.Align.CENTER
        bigNumPaint.color = Color.WHITE
        bigNumPaint.textSize = size * 0.27f
        drawCrispText(canvas, formatPrimarySpeed(frame, config.unit), cx, cy + size * 0.09f, bigNumPaint)
        clearDropShadow(bigNumPaint)

        labelPaint.textAlign = Paint.Align.CENTER
        labelPaint.textSize = size * 0.088f
        labelPaint.color = Color.argb(235, 240, 245, 255)
        drawCrispText(canvas, config.unit.shortSpeed, cx, cy + size * 0.25f, labelPaint)
    }

    private fun drawMiniMapCard(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float,
        showCard: Boolean
    ) {
        if (config.showMiniMapCard && cardOpacity > 0.01f) {
            drawGlassCard(canvas, left, top, left + width, top + height, 22f * u, cardOpacity, u)
        }

        val pts = track.mapPoints
        if (pts.size < 2) return

        val pad = 20f * u
        val drawW = (width - pad * 2f).coerceAtLeast(10f)
        val drawH = (height - pad * 2f).coerceAtLeast(10f)

        // 1. Full route dark outline casing (single crisp full map silhouette)
        pathA.reset()
        for (i in pts.indices) {
            val px = left + pad + pts[i].first * drawW
            val py = top + pad + pts[i].second * drawH
            if (i == 0) pathA.moveTo(px, py) else pathA.lineTo(px, py)
        }
        strokePaint.color = Color.argb(if (highContrastActive) 210 else 160, 0, 0, 0)
        strokePaint.strokeWidth = 8.8f * u
        canvas.drawPath(pathA, strokePaint)

        // Find exact timestamp-matched index on the downsampled mapPoints (prevents jumping/collisions on pauses!)
        val curX = left + pad + frame.mapNormX * drawW
        val curY = top + pad + frame.mapNormY * drawH
        val ptTimes = track.mapPointTimes
        val completedIdx = if (ptTimes.size == pts.size && ptTimes.isNotEmpty()) {
            var lo = 0
            var hi = ptTimes.lastIndex
            if (frame.timeSec < ptTimes[0]) {
                -1
            } else {
                while (lo < hi) {
                    val mid = (lo + hi + 1) ushr 1
                    if (ptTimes[mid] <= frame.timeSec) lo = mid else hi = mid - 1
                }
                lo
            }
        } else {
            ((pts.size - 1) * frame.progress).toInt().coerceIn(0, pts.lastIndex)
        }

        // 2. Remaining (unvisited) route AHEAD of the dot in crisp white (no overlap with passed trail!)
        if (completedIdx < pts.lastIndex) {
            pathA.reset()
            pathA.moveTo(curX, curY)
            for (i in (completedIdx + 1)..pts.lastIndex) {
                val px = left + pad + pts[i].first * drawW
                val py = top + pad + pts[i].second * drawH
                pathA.lineTo(px, py)
            }
            strokePaint.color = Color.argb(190, 255, 255, 255)
            strokePaint.strokeWidth = 4.4f * u
            canvas.drawPath(pathA, strokePaint)
        }

        // 3. Passed (completed) route BEHIND the dot in crisp accent/orange color
        if (completedIdx >= 0) {
            pathB.reset()
            for (i in 0..completedIdx) {
                val px = left + pad + pts[i].first * drawW
                val py = top + pad + pts[i].second * drawH
                if (i == 0) pathB.moveTo(px, py) else pathB.lineTo(px, py)
            }
            pathB.lineTo(curX, curY)
            strokePaint.color = config.accent.colorInt
            strokePaint.strokeWidth = 4.6f * u
            canvas.drawPath(pathB, strokePaint)
        }

        // 4. Current position glowing halo + accent ring + bright core dot
        val ac = config.accent.colorInt
        accentFillPaint.color = Color.argb(110, Color.red(ac), Color.green(ac), Color.blue(ac))
        canvas.drawCircle(curX, curY, 15f * u, accentFillPaint)
        accentFillPaint.color = ac
        canvas.drawCircle(curX, curY, 8.8f * u, accentFillPaint)
        accentFillPaint.color = Color.WHITE
        canvas.drawCircle(curX, curY, 4.4f * u, accentFillPaint)

        // Small "N" north indicator in top-right corner of map
        labelPaint.textAlign = Paint.Align.RIGHT
        labelPaint.textSize = 15f * u
        labelPaint.color = Color.argb(225, 255, 255, 255)
        drawCrispText(canvas, "N ▲", left + width - 12f * u, top + 20f * u, labelPaint)
    }

    private fun drawElevationGraphCard(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float,
        showCard: Boolean
    ) {
        when (config.graphMetricMode) {
            GraphMetricMode.POWER -> {
                drawPowerCurveGraph(canvas, left, top, width, height, track, frame, config, cardOpacity, u, showCard)
                return
            }
            GraphMetricMode.CADENCE -> {
                drawCadenceCurveGraph(canvas, left, top, width, height, track, frame, config, cardOpacity, u, showCard)
                return
            }
            GraphMetricMode.SPEED -> {
                drawSpeedCurveCard(canvas, left, top, width, height, track, frame, config, cardOpacity, u, showCard)
                return
            }
            GraphMetricMode.AUTO, GraphMetricMode.ELEVATION -> Unit
        }

        if (showCard && cardOpacity > 0.01f) {
            drawGlassCard(canvas, left, top, left + width, top + height, 18f * u, cardOpacity, u)
        }

        val profile = track.elevationProfile
        if (profile.size < 2) return

        val padX = 14f * u
        val padTop = 22f * u
        val padBottom = 10f * u
        val gLeft = left + padX
        val gTop = top + padTop
        val gW = (width - padX * 2f).coerceAtLeast(20f)
        val gH = (height - padTop - padBottom).coerceAtLeast(14f)
        val gBottom = gTop + gH

        // Top mini header: ELEVATION + current altitude & grade
        labelPaint.textAlign = Paint.Align.LEFT
        labelPaint.textSize = 14f * u
        labelPaint.color = Color.argb(185, 220, 228, 240)
        canvas.drawText("ELEVATION PROFILE", gLeft, top + 16f * u, labelPaint)

        valuePaint.textAlign = Paint.Align.RIGHT
        valuePaint.textSize = 16f * u
        valuePaint.color = gradeColor(frame.gradePercent)
        canvas.drawText(
            "${formatElev(frame.elevationM, config.unit)}${config.unit.shortElev.lowercase()}  (${formatGrade(frame.gradePercent)})",
            left + width - padX,
            top + 16f * u,
            valuePaint
        )

        // Build terrain curve path + filled polygon
        pathA.reset()
        pathB.reset()
        for (i in profile.indices) {
            val frac = i.toFloat() / (profile.size - 1)
            val px = gLeft + frac * gW
            val py = gBottom - profile[i] * gH
            if (i == 0) {
                pathA.moveTo(px, py)
                pathB.moveTo(px, gBottom)
                pathB.lineTo(px, py)
            } else {
                pathA.lineTo(px, py)
                pathB.lineTo(px, py)
            }
        }
        pathB.lineTo(gLeft + gW, gBottom)
        pathB.close()

        val ac = config.accent.colorInt
        subtleFillPaint.shader = LinearGradient(
            0f, gTop, 0f, gBottom,
            Color.argb(110, Color.red(ac), Color.green(ac), Color.blue(ac)),
            Color.argb(15, Color.red(ac), Color.green(ac), Color.blue(ac)),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(pathB, subtleFillPaint)
        subtleFillPaint.shader = null

        strokePaint.color = Color.argb(220, 255, 255, 255)
        strokePaint.strokeWidth = 2.6f * u
        canvas.drawPath(pathA, strokePaint)

        // Current progress marker vertical line + glowing dot
        val prog = frame.progress.coerceIn(0f, 1f)
        val markerX = gLeft + prog * gW
        val idxF = prog * (profile.size - 1)
        val idx0 = idxF.toInt().coerceIn(0, profile.lastIndex)
        val idx1 = min(profile.lastIndex, idx0 + 1)
        val fracIdx = idxF - idx0
        val elevNorm = profile[idx0] + (profile[idx1] - profile[idx0]) * fracIdx
        val markerY = gBottom - elevNorm * gH

        strokePaint.color = Color.argb(160, Color.red(ac), Color.green(ac), Color.blue(ac))
        strokePaint.strokeWidth = 2f * u
        canvas.drawLine(markerX, gTop, markerX, gBottom, strokePaint)

        accentFillPaint.color = ac
        canvas.drawCircle(markerX, markerY, 6.5f * u, accentFillPaint)
        accentFillPaint.color = Color.WHITE
        canvas.drawCircle(markerX, markerY, 3.2f * u, accentFillPaint)
    }

    private fun drawBiometricsRow(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        frame: TelemetryFrame,
        cardOpacity: Float,
        u: Float,
        showCard: Boolean
    ) {
        if (showCard && cardOpacity > 0.01f) {
            drawGlassCard(canvas, left, top, left + width, top + height, height * 0.45f, cardOpacity, u)
        }

        val items = mutableListOf<Triple<String, String, Int>>()
        frame.heartRateBpm?.let { bpm ->
            val hrTxt = if (isRunningMode) "$bpm BPM · Z${hrZoneIndex(bpm)}" else "$bpm BPM"
            items.add(Triple("♥", hrTxt, Color.parseColor("#FF453A")))
        }
        if (isRunningMode) {
            frame.runningCadenceSpm?.let { items.add(Triple("⟳", "$it SPM", Color.parseColor("#32D74B"))) }
            frame.powerWatts?.let { items.add(Triple("⚡", "${it}W", Color.parseColor("#FFD60A"))) }
        } else {
            frame.powerWatts?.let { items.add(Triple("⚡", "${it}W", Color.parseColor("#FFD60A"))) }
            frame.cadenceRpm?.let { items.add(Triple("⟳", "$it RPM", Color.parseColor("#32D74B"))) }
        }

        if (items.isEmpty()) return

        val slotW = width / items.size
        val centerY = top + height * 0.65f
        valuePaint.textAlign = Paint.Align.CENTER
        valuePaint.textSize = (height * 0.44f).coerceIn(18f * u, 28f * u)

        for (i in items.indices) {
            val (icon, text, iconColor) = items[i]
            val cx = left + slotW * (i + 0.5f)
            val fullText = "$icon $text"
            val iconW = valuePaint.measureText("$icon ")
            val totalW = valuePaint.measureText(fullText)
            val startX = cx - totalW * 0.5f

            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.color = iconColor
            drawCrispText(canvas, icon, startX, centerY, valuePaint)
            valuePaint.color = Color.WHITE
            drawCrispText(canvas, text, startX + iconW, centerY, valuePaint)
        }
    }

    private fun drawStatCell(
        canvas: Canvas,
        x: Float,
        y: Float,
        label: String,
        value: String,
        labelSize: Float,
        valueSize: Float,
        valueColor: Int,
        u: Float
    ) {
        labelPaint.textAlign = Paint.Align.LEFT
        labelPaint.textSize = labelSize
        labelPaint.color = Color.argb(210, 220, 230, 244)
        drawCrispText(canvas, label, x, y, labelPaint)

        valuePaint.textAlign = Paint.Align.LEFT
        valuePaint.textSize = valueSize
        valuePaint.color = valueColor
        drawCrispText(canvas, value, x, y + valueSize + 4f * u, valuePaint)
    }

    private fun drawGlassCard(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        radius: Float,
        opacity: Float,
        u: Float
    ) {
        if (opacity <= 0.01f) return
        val boosted = if (highContrastActive) (opacity + 0.12f).coerceAtMost(0.92f) else opacity
        rectF.set(left, top, right, bottom)
        cardFillPaint.color = Color.argb((boosted * 255).toInt().coerceIn(0, 255), 8, 12, 19)
        canvas.drawRoundRect(rectF, radius, radius, cardFillPaint)

        cardBorderPaint.color = Color.argb(if (highContrastActive) 75 else 45, 255, 255, 255)
        cardBorderPaint.strokeWidth = 2.0f * u
        canvas.drawRoundRect(rectF, radius, radius, cardBorderPaint)
    }

    private fun drawDaylightScrim(canvas: Canvas, w: Float, h: Float) {
        // Subtle top sky gradient scrim
        val topH = h * 0.18f
        scrimPaint.shader = LinearGradient(
            0f, 0f, 0f, topH,
            Color.argb(120, 0, 0, 0),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, topH, scrimPaint)

        // Smooth bottom road gradient scrim for razor-sharp daylight HUD legibility
        val botStart = h * 0.58f
        scrimPaint.shader = LinearGradient(
            0f, botStart, 0f, h,
            Color.TRANSPARENT,
            Color.argb(175, 0, 0, 0),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, botStart, w, h, scrimPaint)
        scrimPaint.shader = null
    }

    private fun drawCrispText(canvas: Canvas, text: String, x: Float, y: Float, paint: Paint) {
        if (highContrastActive) {
            textOutlinePaint.typeface = paint.typeface
            textOutlinePaint.textSize = paint.textSize
            textOutlinePaint.textAlign = paint.textAlign
            textOutlinePaint.strokeWidth = (paint.textSize * 0.15f).coerceIn(2.4f, 11f)
            canvas.drawText(text, x, y, textOutlinePaint)
        }
        canvas.drawText(text, x, y, paint)
    }

    private fun setDropShadow(paint: Paint, u: Float) {
        paint.setShadowLayer(
            (if (highContrastActive) 8f else 6f) * u,
            0f,
            2.2f * u,
            Color.argb(if (highContrastActive) 240 else 200, 0, 0, 0)
        )
    }

    private fun clearDropShadow(paint: Paint) {
        paint.clearShadowLayer()
    }

    // -------------------------------------------------------------------------
    // PRESET 6: GARMIN VIRB CLASSIC (Analog Numbered Dial + Top Compass Tape + HR Zones)
    // -------------------------------------------------------------------------
    private fun drawGarminVirb(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 38f * u
        val bottomY = h - (if (isPortrait) h * 0.08f else margin)

        // Top-Left / Center: Classic Garmin VIRB Scrolling Horizontal Compass Tape
        val mapSize = (if (isPortrait) 200f else 210f) * u
        if (config.showCompassClock) {
            val maxAvailW = if (isPortrait && config.showMiniMap && track.hasGps) {
                (w - margin * 2f - mapSize - 14f * u).coerceAtLeast(180f * u)
            } else {
                430f * u
            }
            val tapeW = maxAvailW.coerceAtMost(w - margin * 2f)
            val tapeH = 66f * u
            val tapeLeft = if (isPortrait && config.showMiniMap && track.hasGps) margin else (w - tapeW) * 0.5f
            drawGarminCompassTape(canvas, tapeLeft, margin, tapeW, tapeH, frame, config, cardOpacity, u)
        }

        // Top-Right: Classic Garmin VIRB Route Map at consistent top-right corner
        if (config.showMiniMap && track.hasGps) {
            drawMiniMapCard(canvas, w - margin - mapSize, margin, mapSize, mapSize, track, frame, config, cardOpacity, u, showCard = true)
        }

        // Bottom-Left: Classic Full-Circle Garmin VIRB Analog Dial with Numbers & Long Needle
        val dialSize = (if (isPortrait) 265f else 310f) * u
        if (config.showSpeedometer) {
            drawGarminVirbAnalogDial(canvas, margin, bottomY - dialSize, dialSize, frame, config, cardOpacity, u)
        }

        // Bottom-Right Stack: Telemetry Stats + 5-Zone HR Bar + Elevation Profile
        val rightLeft = if (config.showSpeedometer) margin + dialSize + 20f * u else margin
        val rightEdge = w - margin
        val rightW = (rightEdge - rightLeft).coerceAtLeast(210f * u)
        var cursorBottom = bottomY

        // Trip Stats Box (Distance, Elevation, Grade, Time)
        if (config.showTripStats) {
            val statsH = (if (isPortrait) 110f else 104f) * u
            val top = cursorBottom - statsH
            drawGlassCard(canvas, rightLeft, top, rightEdge, cursorBottom, 16f * u, cardOpacity, u)

            val pad = 16f * u
            val innerW = (rightW - pad * 2f).coerceAtLeast(100f * u)
            if (isPortrait) {
                val colW = innerW / 2f
                drawStatCell(canvas, rightLeft + pad, top + 24f * u, "DIST", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}", 14f * u, 25f * u, Color.WHITE, u)
                drawStatCell(canvas, rightLeft + pad + colW, top + 24f * u, "GRADE", formatGrade(frame.gradePercent), 14f * u, 25f * u, gradeColor(frame.gradePercent), u)
                drawStatCell(canvas, rightLeft + pad, top + 72f * u, "ELEV", "${formatElev(frame.elevationM, config.unit)} ${config.unit.shortElev}", 14f * u, 24f * u, Color.WHITE, u)
                drawStatCell(canvas, rightLeft + pad + colW, top + 72f * u, "TIME", formatElapsed(frame.movingTimeSec), 14f * u, 24f * u, Color.WHITE, u)
            } else {
                val colW = innerW / 4f
                drawStatCell(canvas, rightLeft + pad, top + 30f * u, "DISTANCE", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}", 15f * u, 30f * u, Color.WHITE, u)
                drawStatCell(canvas, rightLeft + pad + colW, top + 30f * u, "ELEVATION", "${formatElev(frame.elevationM, config.unit)} ${config.unit.shortElev}", 15f * u, 30f * u, Color.WHITE, u)
                drawStatCell(canvas, rightLeft + pad + colW * 2f, top + 30f * u, "GRADE", formatGrade(frame.gradePercent), 15f * u, 30f * u, gradeColor(frame.gradePercent), u)
                drawStatCell(canvas, rightLeft + pad + colW * 3f, top + 30f * u, "DURATION", formatElapsed(frame.movingTimeSec), 15f * u, 30f * u, Color.WHITE, u)
            }
            cursorBottom = top - 12f * u
        }

        // Classic Garmin 5-Zone Heart Rate Bar + Power/Cadence
        if (config.showBiometrics && (frame.heartRateBpm != null || frame.powerWatts != null || frame.cadenceRpm != null)) {
            val bioH = 74f * u
            val bioTop = cursorBottom - bioH
            drawGarminHrZoneBar(canvas, rightLeft, bioTop, rightW, bioH, frame, cardOpacity, u)
            cursorBottom = bioTop - 12f * u
        }

        // Elevation Profile Graph
        if (config.showElevationGraph) {
            val gH = (if (isPortrait) 76f else 84f) * u
            drawElevationGraphCard(canvas, rightLeft, cursorBottom - gH, rightW, gH, track, frame, config, cardOpacity, u, showCard = true)
        }
    }

    // -------------------------------------------------------------------------
    // PRESET 7: GARMIN EDGE / CLIMBPRO (Cyclocomp Data Grid + Color-Graded ClimbPro)
    // -------------------------------------------------------------------------
    private fun drawGarminEdgeClimbPro(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 34f * u
        val bottomY = h - (if (isPortrait) h * 0.08f else margin)
        val gap = 10f * u
        val tileOpacity = if (cardOpacity <= 0.01f) 0f else (cardOpacity + 0.14f).coerceAtMost(0.92f)

        // Top-Left: Compact Garmin Edge Status Pill (Time + Heading + GPS)
        if (config.showCompassClock) {
            val pillW = 245f * u
            val pillH = 46f * u
            drawGlassCard(canvas, margin, margin, margin + pillW, margin + pillH, 10f * u, tileOpacity, u)
            accentFillPaint.color = Color.parseColor("#30D158")
            canvas.drawCircle(margin + 20f * u, margin + pillH * 0.5f, 6f * u, accentFillPaint)
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 20f * u
            valuePaint.color = Color.WHITE
            canvas.drawText("GPS  •  ${formatClock(frame.epochMs)}  •  ${cardinalFromDeg(frame.headingDeg)}", margin + 36f * u, margin + pillH * 0.68f, valuePaint)
        }

        // Top-Right: Garmin Edge Route Map
        if (config.showMiniMap && track.hasGps) {
            val mapSize = (if (isPortrait) 195f else 210f) * u
            drawMiniMapCard(canvas, w - margin - mapSize, margin, mapSize, mapSize, track, frame, config, tileOpacity, u, showCard = true)
        }

        // Bottom: Garmin Edge Cyclocomp Data Tiles Grid
        val fullW = w - margin * 2f
        val tileH = (if (isPortrait) 96f else 108f) * u
        var cursorBottom = bottomY

        if (config.showSpeedometer || config.showTripStats || config.showBiometrics) {
            val tiles = mutableListOf<QuadTile>()
            if (config.showSpeedometer) {
                tiles.add(
                    QuadTile(
                        label = "SPEED (${config.unit.shortSpeed})",
                        value = formatPrimarySpeed(frame, config.unit),
                        sub = "AVG ${formatAvgSpeed(frame, config.unit)}",
                        barColor = Color.parseColor("#00E5FF"),
                        valueColor = Color.WHITE
                    )
                )
            }
            if (config.showTripStats) {
                tiles.add(
                    QuadTile(
                        label = "GRADE / ELEV",
                        value = formatGrade(frame.gradePercent),
                        sub = "${formatElev(frame.elevationM, config.unit)} ${config.unit.shortElev}",
                        barColor = climbProColor(frame.gradePercent.toFloat()),
                        valueColor = climbProColor(frame.gradePercent.toFloat())
                    )
                )
            }
            if (config.showBiometrics && frame.heartRateBpm != null) {
                val zone = hrZoneIndex(frame.heartRateBpm)
                tiles.add(
                    QuadTile(
                        label = "HEART RATE",
                        value = "${frame.heartRateBpm}",
                        sub = "BPM · Z$zone",
                        barColor = Color.parseColor("#FF453A"),
                        valueColor = Color.WHITE
                    )
                )
            }
            if (config.showBiometrics && (frame.powerWatts != null || frame.cadenceRpm != null)) {
                val pVal = frame.powerWatts?.let { "${it}W" } ?: "${frame.cadenceRpm} RPM"
                val pSub = if (frame.powerWatts != null && frame.cadenceRpm != null) "${frame.cadenceRpm} RPM" else "SENSOR"
                tiles.add(
                    QuadTile(
                        label = if (frame.powerWatts != null) "POWER" else "CADENCE",
                        value = pVal,
                        sub = pSub,
                        barColor = Color.parseColor("#FFD60A"),
                        valueColor = Color.WHITE
                    )
                )
            } else if (config.showTripStats) {
                tiles.add(
                    QuadTile(
                        label = "DISTANCE",
                        value = formatDistance(frame, config.unit),
                        sub = "${config.unit.shortDist} · ${formatElapsed(frame.movingTimeSec)}",
                        barColor = config.accent.colorInt,
                        valueColor = Color.WHITE
                    )
                )
            }

            if (tiles.isNotEmpty()) {
                if (isPortrait && tiles.size > 2) {
                    // 2x2 cyclocomp grid for crisp legibility on vertical video
                    val row1 = tiles.take(2)
                    val row2 = tiles.drop(2).take(2)
                    val row2Top = cursorBottom - tileH
                    drawEdgeTileRow(canvas, margin, row2Top, fullW, tileH, gap, row2, tileOpacity, u)
                    val row1Top = row2Top - gap - tileH
                    drawEdgeTileRow(canvas, margin, row1Top, fullW, tileH, gap, row1, tileOpacity, u)
                    cursorBottom = row1Top - gap
                } else {
                    val top = cursorBottom - tileH
                    drawEdgeTileRow(canvas, margin, top, fullW, tileH, gap, tiles.take(4), tileOpacity, u)
                    cursorBottom = top - gap
                }
            }
        }

        // Signature Garmin ClimbPro Color-Graded Elevation Graph above the data grid!
        if (config.showElevationGraph) {
            val climbH = (if (isPortrait) 108f else 118f) * u
            drawClimbProGraph(canvas, margin, cursorBottom - climbH, fullW, climbH, track, frame, config, tileOpacity, u)
        }
    }

    // -------------------------------------------------------------------------
    // PRESET 8: DJI MIMO ACTION (Ultra-Slim Frosted Capsule + Live Speed Curve)
    // -------------------------------------------------------------------------
    private fun drawDjiMimo(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 38f * u
        val bottomY = h - (if (isPortrait) h * 0.08f else margin)
        val accent = config.accent.colorInt

        // Top-Left: Subtle DJI Time & Compass Tag
        if (config.showCompassClock) {
            setDropShadow(valuePaint, u)
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 22f * u
            valuePaint.color = Color.argb(230, 240, 246, 255)
            canvas.drawText("${formatClock(frame.epochMs)}   |   ${cardinalFromDeg(frame.headingDeg)} ${frame.headingDeg.roundToInt()}°", margin, margin + 24f * u, valuePaint)
            clearDropShadow(valuePaint)
        }

        // Top-Right: Classic Clean GPS Map Card
        if (config.showMiniMap && track.hasGps) {
            val mapSize = (if (isPortrait) 200f else 210f) * u
            drawMiniMapCard(canvas, w - margin - mapSize, margin, mapSize, mapSize, track, frame, config, cardOpacity, u, showCard = true)
        }

        // Floating Biometrics Mini Pill above main capsule
        val capsuleH = (if (isPortrait) 156f else 128f) * u
        val capsuleTop = bottomY - capsuleH
        if (config.showBiometrics && (frame.heartRateBpm != null || frame.powerWatts != null || frame.cadenceRpm != null)) {
            val bioW = (if (isPortrait) w - margin * 2f else 390f * u)
            val bioH = 44f * u
            drawBiometricsRow(canvas, w - margin - bioW, capsuleTop - bioH - 10f * u, bioW, bioH, frame, cardOpacity * 0.85f, u, showCard = true)
        }

        // Main Ultra-Slim DJI Frosted Bottom Capsule
        drawGlassCard(canvas, margin, capsuleTop, w - margin, bottomY, 28f * u, cardOpacity * 0.9f, u)

        var x = margin + 26f * u
        val innerRight = w - margin - 26f * u

        // Left: Crisp Speed Readout + Vertical Neon Indicator Bar + Linear Speed Meter
        if (config.showSpeedometer) {
            val spdBlockW = (if (isPortrait) 195f else 225f) * u
            accentFillPaint.color = accent
            rectF.set(x, capsuleTop + 22f * u, x + 6f * u, bottomY - 22f * u)
            canvas.drawRoundRect(rectF, 3f * u, 3f * u, accentFillPaint)

            val tx = x + 18f * u
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = (if (isPortrait) 64f else 70f) * u
            valuePaint.color = Color.WHITE
            canvas.drawText(formatPrimarySpeed(frame, config.unit), tx, capsuleTop + (if (isPortrait) 76f else 78f) * u, valuePaint)

            labelPaint.textAlign = Paint.Align.LEFT
            labelPaint.textSize = 18f * u
            labelPaint.color = accent
            canvas.drawText(config.unit.shortSpeed, tx, capsuleTop + (if (isPortrait) 104f else 104f) * u, labelPaint)

            // Thin linear speed meter bar
            val barY = bottomY - 22f * u
            val barW = spdBlockW - 26f * u
            val spdFrac = (frame.speedKmh.toFloat() / config.maxGaugeSpeedKmh.coerceAtLeast(15f)).coerceIn(0f, 1f)
            accentFillPaint.color = Color.argb(65, 255, 255, 255)
            rectF.set(tx, barY, tx + barW, barY + 5f * u)
            canvas.drawRoundRect(rectF, 3f * u, 3f * u, accentFillPaint)
            accentFillPaint.color = accent
            rectF.set(tx, barY, tx + barW * spdFrac, barY + 5f * u)
            canvas.drawRoundRect(rectF, 3f * u, 3f * u, accentFillPaint)

            x += spdBlockW + 10f * u
        }

        // Right/Center: Live Speed Curve Graph + Clean Trip Metrics
        val remainingW = (innerRight - x).coerceAtLeast(140f * u)
        if (!isPortrait) {
            val graphW = if (config.showElevationGraph) (remainingW * 0.46f).coerceAtLeast(170f * u) else 0f
            if (graphW > 0f) {
                drawDjiSpeedGraph(canvas, x, capsuleTop + 16f * u, graphW, capsuleH - 32f * u, track, frame, config, u)
                x += graphW + 22f * u
            }
            if (config.showTripStats) {
                val statsW = (innerRight - x).coerceAtLeast(120f * u)
                val colW = statsW / 3f
                drawStatCell(canvas, x, capsuleTop + 36f * u, "DISTANCE", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}", 14f * u, 28f * u, Color.WHITE, u)
                drawStatCell(canvas, x + colW, capsuleTop + 36f * u, "ALTITUDE", "${formatElev(frame.elevationM, config.unit)} ${config.unit.shortElev}", 14f * u, 28f * u, Color.WHITE, u)
                drawStatCell(canvas, x + colW * 2f, capsuleTop + 36f * u, "GRADE", formatGrade(frame.gradePercent), 14f * u, 28f * u, gradeColor(frame.gradePercent), u)
            }
        } else {
            // Portrait: compact metrics on top right, live speed sparkline underneath
            if (config.showTripStats) {
                val halfW = remainingW / 2f
                drawStatCell(canvas, x, capsuleTop + 26f * u, "DIST", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}", 13f * u, 23f * u, Color.WHITE, u)
                drawStatCell(canvas, x + halfW, capsuleTop + 26f * u, "GRADE", formatGrade(frame.gradePercent), 13f * u, 23f * u, gradeColor(frame.gradePercent), u)
            }
            if (config.showElevationGraph) {
                drawDjiSpeedGraph(canvas, x, capsuleTop + 76f * u, remainingW, 64f * u, track, frame, config, u)
            }
        }
    }

    // =========================================================================
    // GARMIN & DJI SPECIALIZED WIDGET RENDERERS
    // =========================================================================

    private data class QuadTile(
        val label: String,
        val value: String,
        val sub: String,
        val barColor: Int,
        val valueColor: Int
    )

    private fun drawEdgeTileRow(
        canvas: Canvas,
        left: Float,
        top: Float,
        totalW: Float,
        height: Float,
        gap: Float,
        tiles: List<QuadTile>,
        opacity: Float,
        u: Float
    ) {
        if (tiles.isEmpty()) return
        val tileW = (totalW - gap * (tiles.size - 1)) / tiles.size
        for (i in tiles.indices) {
            val tl = left + i * (tileW + gap)
            val t = tiles[i]
            drawGlassCard(canvas, tl, top, tl + tileW, top + height, 12f * u, opacity, u)
            // Signature Garmin Edge top category accent stripe
            accentFillPaint.color = t.barColor
            rectF.set(tl + 8f * u, top, tl + tileW - 8f * u, top + 5.5f * u)
            canvas.drawRoundRect(rectF, 3f * u, 3f * u, accentFillPaint)

            labelPaint.textAlign = Paint.Align.LEFT
            labelPaint.textSize = 14f * u
            labelPaint.color = Color.argb(190, 215, 224, 238)
            canvas.drawText(t.label, tl + 14f * u, top + 25f * u, labelPaint)

            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = (height * 0.38f).coerceAtMost(42f * u)
            valuePaint.color = t.valueColor
            canvas.drawText(t.value, tl + 14f * u, top + height * 0.67f, valuePaint)

            labelPaint.textSize = 14f * u
            labelPaint.color = Color.argb(175, 195, 208, 225)
            canvas.drawText(t.sub, tl + 14f * u, top + height - 11f * u, labelPaint)
        }
    }

    private fun drawGarminCompassTape(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float
    ) {
        drawGlassCard(canvas, left, top, left + width, top + height, 14f * u, cardOpacity, u)
        val cx = left + width * 0.5f
        val heading = frame.headingDeg

        // Center triangle pointer
        accentFillPaint.color = config.accent.colorInt
        pathA.reset()
        pathA.moveTo(cx, top + 16f * u)
        pathA.lineTo(cx - 7f * u, top + 5f * u)
        pathA.lineTo(cx + 7f * u, top + 5f * u)
        pathA.close()
        canvas.drawPath(pathA, accentFillPaint)

        // Draw sliding degree ticks across a 120-degree field of view
        val fovDeg = 120.0
        val padX = 16f * u
        val usableW = (width - padX * 2f).coerceAtLeast(40f)
        val startDeg = ((heading - fovDeg * 0.5) / 15.0).toInt() * 15 - 15
        val endDeg = ((heading + fovDeg * 0.5) / 15.0).toInt() * 15 + 15

        val tickBaseY = top + height - 22f * u
        var d = startDeg
        while (d <= endDeg) {
            val diff = d - heading
            val norm = (diff / (fovDeg * 0.5)).toFloat() // -1..1
            if (norm in -1.0f..1.0f) {
                val px = cx + norm * (usableW * 0.5f)
                val normDeg = ((d % 360) + 360) % 360
                val isCardinal = normDeg % 45 == 0
                val alpha = ((1f - kotlin.math.abs(norm) * 0.72f) * 255f).toInt().coerceIn(40, 255)

                strokePaint.color = Color.argb(alpha, 255, 255, 255)
                strokePaint.strokeWidth = (if (isCardinal) 2.8f else 1.6f) * u
                val tickH = (if (isCardinal) 12f else 7f) * u
                canvas.drawLine(px, tickBaseY, px, tickBaseY - tickH, strokePaint)

                if (isCardinal) {
                    val dirLabel = when (normDeg) {
                        0 -> "N"
                        45 -> "NE"
                        90 -> "E"
                        135 -> "SE"
                        180 -> "S"
                        225 -> "SW"
                        270 -> "W"
                        315 -> "NW"
                        else -> ""
                    }
                    labelPaint.textAlign = Paint.Align.CENTER
                    labelPaint.textSize = (if (normDeg % 90 == 0) 20f else 16f) * u
                    labelPaint.color = if (normDeg == 0) config.accent.colorInt else Color.argb(alpha, 240, 246, 255)
                    canvas.drawText(dirLabel, px, top + height - 4f * u, labelPaint)
                }
            }
            d += 15
        }

        // Exact numeric heading pill on right edge
        labelPaint.textAlign = Paint.Align.RIGHT
        labelPaint.textSize = 14f * u
        labelPaint.color = Color.argb(200, 220, 232, 248)
        canvas.drawText("${heading.roundToInt()}° ${cardinalFromDeg(heading)}", left + width - 12f * u, top + 19f * u, labelPaint)
    }

    private fun drawGarminVirbAnalogDial(
        canvas: Canvas,
        left: Float,
        top: Float,
        size: Float,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float
    ) {
        val cx = left + size * 0.5f
        val cy = top + size * 0.5f
        val outerR = size * 0.47f

        // Classic Garmin dark gauge face + crisp bezel ring
        if (cardOpacity > 0.01f) {
            cardFillPaint.color = Color.argb(((cardOpacity + 0.12f).coerceAtMost(0.92f) * 255).toInt(), 10, 14, 22)
            canvas.drawCircle(cx, cy, outerR, cardFillPaint)
        } else {
            subtleFillPaint.color = Color.argb(95, 8, 12, 18)
            canvas.drawCircle(cx, cy, outerR, subtleFillPaint)
        }
        cardBorderPaint.color = Color.argb(145, 225, 235, 250)
        cardBorderPaint.strokeWidth = 3.2f * u
        canvas.drawCircle(cx, cy, outerR, cardBorderPaint)

        val startAngle = 135f
        val totalSweep = 270f
        val maxVal = config.maxGaugeSpeedKmh.coerceAtLeast(20f)
        val majorSteps = 6
        val totalTicks = majorSteps * 5

        // Ticks & Numbered Scale Labels (0, 10, 20, ..., 60)
        for (i in 0..totalTicks) {
            val frac = i.toFloat() / totalTicks
            val angleDeg = startAngle + totalSweep * frac
            val rad = Math.toRadians(angleDeg.toDouble())
            val isMajor = i % 5 == 0
            val rOuter = outerR - 8f * u
            val rInner = rOuter - (if (isMajor) 16f else 8f) * u

            strokePaint.color = if (isMajor) Color.WHITE else Color.argb(145, 210, 220, 235)
            strokePaint.strokeWidth = (if (isMajor) 3.2f else 1.8f) * u
            canvas.drawLine(
                cx + (rInner * cos(rad)).toFloat(),
                cy + (rInner * sin(rad)).toFloat(),
                cx + (rOuter * cos(rad)).toFloat(),
                cy + (rOuter * sin(rad)).toFloat(),
                strokePaint
            )

            if (isMajor) {
                val labelVal = ((maxVal * frac).roundToInt()).toString()
                val rText = rInner - 18f * u
                labelPaint.textAlign = Paint.Align.CENTER
                labelPaint.textSize = size * 0.068f
                labelPaint.color = Color.argb(225, 235, 242, 252)
                canvas.drawText(
                    labelVal,
                    cx + (rText * cos(rad)).toFloat(),
                    cy + (rText * sin(rad)).toFloat() + size * 0.024f,
                    labelPaint
                )
            }
        }

        // Active colored outer arc highlight
        val speedFrac = (frame.speedKmh.toFloat() / maxVal).coerceIn(0f, 1f)
        val arcR = outerR - 4f * u
        rectF.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        arcActivePaint.color = config.accent.colorInt
        arcActivePaint.strokeWidth = 5f * u
        canvas.drawArc(rectF, startAngle, totalSweep * speedFrac, false, arcActivePaint)

        // Classic Tapered Long Analog Needle
        val needleRad = Math.toRadians((startAngle + totalSweep * speedFrac).toDouble())
        val perpRad = needleRad + Math.PI * 0.5
        val tipLen = outerR - 22f * u
        val tailLen = size * 0.09f
        val baseHalfW = 5.5f * u

        pathA.reset()
        pathA.moveTo(cx + (tipLen * cos(needleRad)).toFloat(), cy + (tipLen * sin(needleRad)).toFloat())
        pathA.lineTo(cx - (tailLen * cos(needleRad)).toFloat() + (baseHalfW * cos(perpRad)).toFloat(), cy - (tailLen * sin(needleRad)).toFloat() + (baseHalfW * sin(perpRad)).toFloat())
        pathA.lineTo(cx - (tailLen * cos(needleRad)).toFloat() - (baseHalfW * cos(perpRad)).toFloat(), cy - (tailLen * sin(needleRad)).toFloat() - (baseHalfW * sin(perpRad)).toFloat())
        pathA.close()
        accentFillPaint.color = config.accent.colorInt
        canvas.drawPath(pathA, accentFillPaint)

        // Metallic Center Cap
        accentFillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 10f * u, accentFillPaint)
        accentFillPaint.color = Color.parseColor("#1B2230")
        canvas.drawCircle(cx, cy, 5f * u, accentFillPaint)

        // Bottom LCD Digital Readout inside the dial
        setDropShadow(bigNumPaint, u)
        bigNumPaint.textAlign = Paint.Align.CENTER
        bigNumPaint.color = Color.WHITE
        bigNumPaint.textSize = size * 0.165f
        canvas.drawText(formatPrimarySpeed(frame, config.unit), cx, cy + size * 0.28f, bigNumPaint)
        clearDropShadow(bigNumPaint)

        labelPaint.textAlign = Paint.Align.CENTER
        labelPaint.textSize = size * 0.068f
        labelPaint.color = config.accent.colorInt
        canvas.drawText(config.unit.shortSpeed, cx, cy + size * 0.37f, labelPaint)
    }

    private fun drawGarminHrZoneBar(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        frame: TelemetryFrame,
        cardOpacity: Float,
        u: Float
    ) {
        drawGlassCard(canvas, left, top, left + width, top + height, 14f * u, cardOpacity, u)
        val pad = 14f * u
        val hr = frame.heartRateBpm

        // Top row: HR + Zone + optional Power & Cadence
        val headerY = top + 28f * u
        if (hr != null) {
            val z = hrZoneIndex(hr)
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 24f * u
            valuePaint.color = Color.parseColor("#FF453A")
            canvas.drawText("♥", left + pad, headerY, valuePaint)
            valuePaint.color = Color.WHITE
            canvas.drawText(" $hr BPM", left + pad + 18f * u, headerY, valuePaint)

            labelPaint.textAlign = Paint.Align.LEFT
            labelPaint.textSize = 15f * u
            labelPaint.color = hrZoneColor(z)
            canvas.drawText("Z$z", left + pad + 126f * u, headerY - 2f * u, labelPaint)
        }

        val extras = buildList {
            if (isRunningMode) {
                frame.runningCadenceSpm?.let { add("⟳ $it SPM") }
                frame.powerWatts?.let { add("⚡ ${it}W") }
            } else {
                frame.powerWatts?.let { add("⚡ ${it}W") }
                frame.cadenceRpm?.let { add("⟳ $it RPM") }
            }
        }.joinToString("   ")
        if (extras.isNotEmpty()) {
            valuePaint.textAlign = Paint.Align.RIGHT
            valuePaint.textSize = 20f * u
            valuePaint.color = Color.argb(235, 240, 246, 255)
            canvas.drawText(extras, left + width - pad, headerY, valuePaint)
        }

        // Bottom 5-zone color bar (Z1..Z5)
        val barTop = top + height - 22f * u
        val barH = 10f * u
        val segGap = 4f * u
        val totalBarW = (width - pad * 2f).coerceAtLeast(50f)
        val segW = (totalBarW - segGap * 4f) / 5f
        val activeZone = hr?.let { hrZoneIndex(it) } ?: 0

        for (z in 1..5) {
            val sl = left + pad + (z - 1) * (segW + segGap)
            val baseCol = hrZoneColor(z)
            val alpha = if (activeZone == 0 || z <= activeZone) 235 else 65
            accentFillPaint.color = Color.argb(alpha, Color.red(baseCol), Color.green(baseCol), Color.blue(baseCol))
            rectF.set(sl, barTop, sl + segW, barTop + barH)
            canvas.drawRoundRect(rectF, 4f * u, 4f * u, accentFillPaint)
        }
    }

    private fun drawClimbProGraph(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float
    ) {
        when (config.graphMetricMode) {
            GraphMetricMode.POWER -> {
                drawPowerCurveGraph(canvas, left, top, width, height, track, frame, config, cardOpacity, u, showCard = true)
                return
            }
            GraphMetricMode.CADENCE -> {
                drawCadenceCurveGraph(canvas, left, top, width, height, track, frame, config, cardOpacity, u, showCard = true)
                return
            }
            GraphMetricMode.SPEED -> {
                drawSpeedCurveCard(canvas, left, top, width, height, track, frame, config, cardOpacity, u, showCard = true)
                return
            }
            GraphMetricMode.AUTO, GraphMetricMode.ELEVATION -> Unit
        }

        drawGlassCard(canvas, left, top, left + width, top + height, 14f * u, cardOpacity, u)
        val profile = track.elevationProfile
        if (profile.size < 2) return
        val grades = track.gradeProfile

        val padX = 14f * u
        val padTop = 26f * u
        val padBottom = 10f * u
        val gLeft = left + padX
        val gTop = top + padTop
        val gW = (width - padX * 2f).coerceAtLeast(20f)
        val gH = (height - padTop - padBottom).coerceAtLeast(16f)
        val gBottom = gTop + gH

        // Header: CLIMBPRO badge + Elevation Gain & Current Grade
        labelPaint.textAlign = Paint.Align.LEFT
        labelPaint.textSize = 14f * u
        labelPaint.color = Color.parseColor("#FF9F0A")
        canvas.drawText("CLIMBPRO ELEVATION", gLeft, top + 18f * u, labelPaint)

        valuePaint.textAlign = Paint.Align.RIGHT
        valuePaint.textSize = 16f * u
        valuePaint.color = Color.WHITE
        canvas.drawText(
            "+${formatElev(frame.elevationGainM, config.unit)}${config.unit.shortElev.lowercase()}  •  ${formatGrade(frame.gradePercent)}",
            left + width - padX,
            top + 18f * u,
            valuePaint
        )

        // Draw color-graded ClimbPro vertical slices!
        val prog = frame.progress.coerceIn(0f, 1f)
        val count = profile.size
        for (i in 0 until count - 1) {
            val f0 = i.toFloat() / (count - 1)
            val f1 = (i + 1).toFloat() / (count - 1)
            val x0 = gLeft + f0 * gW
            val x1 = gLeft + f1 * gW + 0.6f
            val y0 = gBottom - profile[i] * gH
            val y1 = gBottom - profile[i + 1] * gH

            val gPct = if (i < grades.size) grades[i] else 0f
            val col = climbProColor(gPct)
            val isPast = f1 <= prog
            val alpha = if (isPast) 85 else 195

            pathB.reset()
            pathB.moveTo(x0, gBottom)
            pathB.lineTo(x0, y0)
            pathB.lineTo(x1, y1)
            pathB.lineTo(x1, gBottom)
            pathB.close()

            subtleFillPaint.color = Color.argb(alpha, Color.red(col), Color.green(col), Color.blue(col))
            canvas.drawPath(pathB, subtleFillPaint)
        }

        // Crisp white contour ridge line
        pathA.reset()
        for (i in profile.indices) {
            val px = gLeft + (i.toFloat() / (count - 1)) * gW
            val py = gBottom - profile[i] * gH
            if (i == 0) pathA.moveTo(px, py) else pathA.lineTo(px, py)
        }
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = 2.6f * u
        canvas.drawPath(pathA, strokePaint)

        // Current Position Marker Pin
        val markerX = gLeft + prog * gW
        val idxF = prog * (count - 1)
        val idx0 = idxF.toInt().coerceIn(0, count - 1)
        val idx1 = min(count - 1, idx0 + 1)
        val elevNorm = profile[idx0] + (profile[idx1] - profile[idx0]) * (idxF - idx0)
        val markerY = gBottom - elevNorm * gH

        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = 2.2f * u
        canvas.drawLine(markerX, gTop, markerX, gBottom, strokePaint)
        accentFillPaint.color = Color.parseColor("#00E5FF")
        canvas.drawCircle(markerX, markerY, 7f * u, accentFillPaint)
        accentFillPaint.color = Color.WHITE
        canvas.drawCircle(markerX, markerY, 3.5f * u, accentFillPaint)
    }

    private fun drawDjiSpeedGraph(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        u: Float
    ) {
        val profile = if (track.speedProfile.size >= 2) track.speedProfile else track.elevationProfile
        if (profile.size < 2) return

        val padTop = 18f * u
        val gTop = top + padTop
        val gH = (height - padTop - 4f * u).coerceAtLeast(14f)
        val gBottom = gTop + gH

        labelPaint.textAlign = Paint.Align.LEFT
        labelPaint.textSize = 13f * u
        labelPaint.color = Color.argb(180, 210, 224, 240)
        canvas.drawText("SPEED CURVE", left, top + 12f * u, labelPaint)

        labelPaint.textAlign = Paint.Align.RIGHT
        labelPaint.textSize = 13f * u
        labelPaint.color = Color.argb(180, 210, 224, 240)
        canvas.drawText("MAX ${String.format(Locale.US, "%.0f", track.maxSpeedMps * 3.6)}", left + width, top + 12f * u, labelPaint)

        pathA.reset()
        pathB.reset()
        for (i in profile.indices) {
            val frac = i.toFloat() / (profile.size - 1)
            val px = left + frac * width
            val py = gBottom - profile[i] * gH
            if (i == 0) {
                pathA.moveTo(px, py)
                pathB.moveTo(px, gBottom)
                pathB.lineTo(px, py)
            } else {
                pathA.lineTo(px, py)
                pathB.lineTo(px, py)
            }
        }
        pathB.lineTo(left + width, gBottom)
        pathB.close()

        val ac = config.accent.colorInt
        subtleFillPaint.shader = LinearGradient(
            0f, gTop, 0f, gBottom,
            Color.argb(105, Color.red(ac), Color.green(ac), Color.blue(ac)),
            Color.argb(8, Color.red(ac), Color.green(ac), Color.blue(ac)),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(pathB, subtleFillPaint)
        subtleFillPaint.shader = null

        strokePaint.color = ac
        strokePaint.strokeWidth = 2.6f * u
        canvas.drawPath(pathA, strokePaint)

        val prog = frame.progress.coerceIn(0f, 1f)
        val mx = left + prog * width
        val idxF = prog * (profile.size - 1)
        val idx0 = idxF.toInt().coerceIn(0, profile.lastIndex)
        val idx1 = min(profile.lastIndex, idx0 + 1)
        val valNorm = profile[idx0] + (profile[idx1] - profile[idx0]) * (idxF - idx0)
        val my = gBottom - valNorm * gH

        accentFillPaint.color = Color.argb(95, Color.red(ac), Color.green(ac), Color.blue(ac))
        canvas.drawCircle(mx, my, 10f * u, accentFillPaint)
        accentFillPaint.color = Color.WHITE
        canvas.drawCircle(mx, my, 4.2f * u, accentFillPaint)
    }

    private fun hrZoneIndex(bpm: Int): Int = when {
        bpm < 115 -> 1
        bpm < 135 -> 2
        bpm < 155 -> 3
        bpm < 172 -> 4
        else -> 5
    }

    private fun hrZoneColor(zone: Int): Int = when (zone) {
        1 -> Color.parseColor("#8E8E93") // Gray recovery
        2 -> Color.parseColor("#0A84FF") // Blue endurance
        3 -> Color.parseColor("#30D158") // Green tempo
        4 -> Color.parseColor("#FF9F0A") // Orange threshold
        else -> Color.parseColor("#FF453A") // Red max
    }

    private fun hrZoneName(zone: Int): String = when (zone) {
        1 -> "Z1 RECOVERY"
        2 -> "Z2 EASY"
        3 -> "Z3 TEMPO"
        4 -> "Z4 THRESHOLD"
        else -> "Z5 MAX"
    }

    // =========================================================================
    // RUNNING PRESET 1: GARMIN FORERUNNER / COROS WATCH HUD
    // =========================================================================
    private fun drawGarminForerunner(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 36f * u
        val bottomY = h - (if (isPortrait) h * 0.085f else margin)

        // Top-Left: Running Watch Zone Status Pill + Clock + Heading
        if (config.showCompassClock) {
            val zone = frame.heartRateBpm?.let { hrZoneIndex(it) } ?: 2
            val zoneCol = hrZoneColor(zone)
            val tagText = if (frame.heartRateBpm != null) hrZoneName(zone) else "RUN GPS"
            val metaText = "$tagText  •  ${formatClock(frame.epochMs)}  •  ${cardinalFromDeg(frame.headingDeg)}"
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 18f * u
            val textW = valuePaint.measureText(metaText)
            val pillW = (textW + 52f * u).coerceAtMost(w - margin * 2f)
            val pillH = 44f * u
            drawGlassCard(canvas, margin, margin, margin + pillW, margin + pillH, 22f * u, cardOpacity, u)
            accentFillPaint.color = zoneCol
            canvas.drawCircle(margin + 22f * u, margin + pillH * 0.5f, 7f * u, accentFillPaint)
            valuePaint.color = Color.WHITE
            drawCrispText(canvas, metaText, margin + 38f * u, margin + pillH * 0.67f, valuePaint)
        }

        // Top-Right: Clean Route Minimap
        if (config.showMiniMap && track.hasGps) {
            val mapSize = (if (isPortrait) 195f else 210f) * u
            drawMiniMapCard(canvas, w - margin - mapSize, margin, mapSize, mapSize, track, frame, config, cardOpacity, u, showCard = false)
        }

        // Bottom-Left: Signature Garmin Forerunner / COROS Circular Running Watch Gauge
        val dialSize = (if (isPortrait) 290f else 325f) * u
        if (config.showSpeedometer) {
            drawForerunnerWatchDial(canvas, margin, bottomY - dialSize, dialSize, frame, config, cardOpacity, u)
        }

        // Bottom-Right Stack: Distance/Time/Avg Pace/Gain + Biometrics (HR/SPM) + Elevation Profile
        val rightLeft = if (config.showSpeedometer) margin + dialSize + 18f * u else margin
        val rightEdge = w - margin
        val rightW = (rightEdge - rightLeft).coerceAtLeast(210f * u)
        var cursorBottom = bottomY

        if (config.showTripStats) {
            val statsH = (if (isPortrait) 124f else 108f) * u
            val top = cursorBottom - statsH
            drawGlassCard(canvas, rightLeft, top, rightEdge, cursorBottom, 18f * u, cardOpacity, u)
            val pad = 16f * u
            val innerW = (rightW - pad * 2f).coerceAtLeast(100f * u)
            val avgPaceStr = formatPace(frame.avgPaceSecPerKm)

            if (isPortrait) {
                val colW = innerW / 2f
                drawStatCell(canvas, rightLeft + pad, top + 24f * u, "DISTANCE", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}", 13f * u, 26f * u, Color.WHITE, u)
                drawStatCell(canvas, rightLeft + pad + colW, top + 24f * u, "TIME", formatElapsed(frame.movingTimeSec), 13f * u, 26f * u, Color.WHITE, u)
                drawStatCell(canvas, rightLeft + pad, top + 78f * u, "AVG PACE", "$avgPaceStr /km", 13f * u, 24f * u, config.accent.colorInt, u)
                drawStatCell(canvas, rightLeft + pad + colW, top + 78f * u, "ELEV GAIN", "+${formatElev(frame.elevationGainM, config.unit)} ${config.unit.shortElev}", 13f * u, 24f * u, Color.WHITE, u)
            } else {
                val colW = innerW / 4f
                drawStatCell(canvas, rightLeft + pad, top + 30f * u, "DISTANCE", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}", 14f * u, 30f * u, Color.WHITE, u)
                drawStatCell(canvas, rightLeft + pad + colW, top + 30f * u, "TIME", formatElapsed(frame.movingTimeSec), 14f * u, 30f * u, Color.WHITE, u)
                drawStatCell(canvas, rightLeft + pad + colW * 2f, top + 30f * u, "AVG PACE", avgPaceStr, 14f * u, 30f * u, config.accent.colorInt, u)
                drawStatCell(canvas, rightLeft + pad + colW * 3f, top + 30f * u, "ELEV GAIN", "+${formatElev(frame.elevationGainM, config.unit)} ${config.unit.shortElev}", 14f * u, 30f * u, Color.WHITE, u)
            }
            cursorBottom = top - 12f * u
        }

        if (config.showBiometrics && (frame.heartRateBpm != null || frame.runningCadenceSpm != null || frame.powerWatts != null)) {
            val bioH = 54f * u
            val bioTop = cursorBottom - bioH
            drawBiometricsRow(canvas, rightLeft, bioTop, rightW, bioH, frame, cardOpacity, u, showCard = true)
            cursorBottom = bioTop - 12f * u
        }

        if (config.showElevationGraph) {
            val graphH = (if (isPortrait) 82f else 90f) * u
            drawElevationGraphCard(canvas, rightLeft, cursorBottom - graphH, rightW, graphH, track, frame, config, cardOpacity, u, showCard = true)
        }
    }

    private fun drawForerunnerWatchDial(
        canvas: Canvas,
        left: Float,
        top: Float,
        size: Float,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float
    ) {
        val cx = left + size * 0.5f
        val cy = top + size * 0.5f
        val outerR = size * 0.47f

        // Watch face circular backdrop
        if (cardOpacity > 0.01f) {
            val boosted = if (highContrastActive) (cardOpacity + 0.14f).coerceAtMost(0.92f) else cardOpacity
            cardFillPaint.color = Color.argb((boosted * 255).toInt(), 8, 12, 20)
            canvas.drawCircle(cx, cy, outerR, cardFillPaint)
            cardBorderPaint.color = Color.argb(95, 220, 232, 248)
            cardBorderPaint.strokeWidth = 2.6f * u
            canvas.drawCircle(cx, cy, outerR, cardBorderPaint)
        } else if (highContrastActive) {
            subtleFillPaint.color = Color.argb(120, 6, 10, 18)
            canvas.drawCircle(cx, cy, outerR, subtleFillPaint)
        }

        // 5-Zone Colored HR Gauge Ring around outer bezel (140 deg -> 400 deg = 260 deg sweep)
        val arcR = outerR - 14f * u
        val startDeg = 140f
        val totalSweep = 260f
        val gapDeg = 4f
        val segSweep = (totalSweep - gapDeg * 4f) / 5f
        val bpm = frame.heartRateBpm
        val activeZone = bpm?.let { hrZoneIndex(it) } ?: 0
        rectF.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)

        for (z in 1..5) {
            val segStart = startDeg + (z - 1) * (segSweep + gapDeg)
            val col = hrZoneColor(z)
            val isActive = z == activeZone
            val strokeW = (if (isActive) 13.5f else 8.5f) * u

            if (highContrastActive) {
                arcCasingPaint.strokeWidth = strokeW + 5f * u
                canvas.drawArc(rectF, segStart, segSweep, false, arcCasingPaint)
            }

            arcActivePaint.color = if (activeZone == 0 || z <= activeZone) {
                col
            } else {
                Color.argb(80, Color.red(col), Color.green(col), Color.blue(col))
            }
            arcActivePaint.strokeWidth = strokeW
            canvas.drawArc(rectF, segStart, segSweep, false, arcActivePaint)
        }

        // Glowing position indicator dot along HR Zone arc
        val hrFrac = if (bpm != null) {
            ((bpm - 95f) / 95f).coerceIn(0f, 1f)
        } else {
            // Fallback to pace intensity if no HR monitor (7:30 -> 3:30 /km)
            val pSec = frame.paceSecPerKm ?: 360.0
            ((450.0 - pSec) / 240.0).toFloat().coerceIn(0f, 1f)
        }
        val dotRad = Math.toRadians((startDeg + totalSweep * hrFrac).toDouble())
        val dotX = cx + (arcR * cos(dotRad)).toFloat()
        val dotY = cy + (arcR * sin(dotRad)).toFloat()
        val dotCol = if (bpm != null) hrZoneColor(activeZone) else config.accent.colorInt
        accentFillPaint.color = Color.argb(120, Color.red(dotCol), Color.green(dotCol), Color.blue(dotCol))
        canvas.drawCircle(dotX, dotY, 13f * u, accentFillPaint)
        accentFillPaint.color = Color.WHITE
        canvas.drawCircle(dotX, dotY, 6.5f * u, accentFillPaint)

        // Top micro-label inside watch face
        labelPaint.textAlign = Paint.Align.CENTER
        labelPaint.textSize = size * 0.068f
        labelPaint.color = config.accent.colorInt
        drawCrispText(canvas, "PACE", cx, cy - size * 0.16f, labelPaint)

        // Giant Center Pace Readout (e.g. 5:08)
        setDropShadow(bigNumPaint, u)
        bigNumPaint.textAlign = Paint.Align.CENTER
        bigNumPaint.color = Color.WHITE
        bigNumPaint.textSize = size * 0.255f
        drawCrispText(canvas, formatPace(frame.paceSecPerKm), cx, cy + size * 0.075f, bigNumPaint)
        clearDropShadow(bigNumPaint)

        // Unit & Avg Pace sub-line
        labelPaint.textAlign = Paint.Align.CENTER
        labelPaint.textSize = size * 0.064f
        labelPaint.color = Color.argb(225, 225, 235, 248)
        drawCrispText(canvas, "MIN/KM  ·  AVG ${formatPace(frame.avgPaceSecPerKm)}", cx, cy + size * 0.19f, labelPaint)

        // Bottom Watch Opening: Heart Rate + Zone Pill (or SPM if no HR)
        val botY = cy + size * 0.36f
        if (bpm != null) {
            val zCol = hrZoneColor(activeZone)
            valuePaint.textAlign = Paint.Align.CENTER
            valuePaint.textSize = size * 0.092f
            valuePaint.color = zCol
            drawCrispText(canvas, "♥ $bpm  Z$activeZone", cx, botY, valuePaint)
        } else {
            frame.runningCadenceSpm?.let { spm ->
                valuePaint.textAlign = Paint.Align.CENTER
                valuePaint.textSize = size * 0.088f
                valuePaint.color = Color.parseColor("#32D74B")
                drawCrispText(canvas, "$spm SPM", cx, botY, valuePaint)
            }
        }
    }

    // =========================================================================
    // RUNNING PRESET 2: NRC / STRAVA AESTHETIC RUN (Editorial Reels / TikTok)
    // =========================================================================
    private fun drawNrcAestheticRun(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 42f * u
        val bottomY = h - (if (isPortrait) h * 0.115f else margin * 1.15f)
        val accent = config.accent.colorInt

        // Top-Left: Ultra-clean editorial RUN tag + Clock + HR Zone
        if (config.showCompassClock) {
            val pillH = 34f * u
            val badgeW = 74f * u
            accentFillPaint.color = accent
            rectF.set(margin, margin, margin + badgeW, margin + pillH)
            canvas.drawRoundRect(rectF, 8f * u, 8f * u, accentFillPaint)

            labelPaint.textAlign = Paint.Align.CENTER
            labelPaint.textSize = 16f * u
            labelPaint.color = if (config.accent == AccentPalette.PURE_WHITE) Color.BLACK else Color.WHITE
            canvas.drawText("RUN", margin + badgeW * 0.5f, margin + 23f * u, labelPaint)

            val hrTag = frame.heartRateBpm?.let { "  •  ${hrZoneName(hrZoneIndex(it))}" } ?: ""
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 20f * u
            valuePaint.color = Color.WHITE
            drawCrispText(canvas, "${formatClock(frame.epochMs)}$hrTag", margin + badgeW + 14f * u, margin + 24f * u, valuePaint)
        }

        // Top-Right: Floating Clean GPS Route Vector (frameless unless user turns on box)
        if (config.showMiniMap && track.hasGps) {
            val mapSize = (if (isPortrait) 215f else 225f) * u
            drawMiniMapCard(canvas, w - margin - mapSize, margin, mapSize, mapSize, track, frame, config, cardOpacity, u, showCard = false)
        }

        // Bottom Editorial Footer Metadata (Avg Pace, HR Zone, SPM, Elev Gain)
        var cursorY = bottomY
        if (config.showBiometrics || config.showTripStats) {
            val parts = buildList {
                add("AVG ${formatPace(frame.avgPaceSecPerKm)} /KM")
                if (config.showBiometrics) {
                    frame.heartRateBpm?.let { add("♥ $it BPM (Z${hrZoneIndex(it)})") }
                    frame.runningCadenceSpm?.let { add("$it SPM") }
                    frame.powerWatts?.let { add("⚡ ${it}W") }
                }
                if (config.showTripStats) {
                    add("+${formatElev(frame.elevationGainM, config.unit)}${config.unit.shortElev.lowercase()}")
                }
            }.joinToString("   •   ")

            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = (if (isPortrait) 20f else 22f) * u
            valuePaint.color = Color.argb(240, 240, 245, 255)
            drawCrispText(canvas, parts, margin, cursorY, valuePaint)
            cursorY -= 32f * u

            // Crisp Editorial Accent Underline Bar
            val ruleW = (if (isPortrait) (w - margin * 2f) * 0.65f else (w - margin * 2f) * 0.52f)
            accentFillPaint.color = accent
            rectF.set(margin, cursorY, margin + ruleW, cursorY + 4.5f * u)
            canvas.drawRoundRect(rectF, 2.5f * u, 2.5f * u, accentFillPaint)
            cursorY -= 26f * u
        }

        if (isPortrait) {
            // Vertical Editorial Stack (Clean Reels / TikTok Safe-Zone on bottom-left)
            if (config.showTripStats) {
                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 16f * u
                labelPaint.color = Color.argb(215, 225, 234, 248)
                drawCrispText(canvas, "TIME", margin, cursorY - 54f * u, labelPaint)

                setDropShadow(bigNumPaint, u)
                bigNumPaint.textAlign = Paint.Align.LEFT
                bigNumPaint.color = Color.WHITE
                bigNumPaint.textSize = 56f * u
                drawCrispText(canvas, formatElapsed(frame.movingTimeSec), margin, cursorY, bigNumPaint)
                clearDropShadow(bigNumPaint)

                if (config.showElevationGraph) {
                    val sparkW = (w - margin * 2f) * 0.44f
                    drawDjiSpeedGraph(canvas, w - margin - sparkW, cursorY - 76f * u, sparkW, 76f * u, track, frame, config, u)
                }
                cursorY -= 96f * u
            }

            if (config.showSpeedometer) {
                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 17f * u
                labelPaint.color = accent
                drawCrispText(canvas, "PACE", margin, cursorY - 88f * u, labelPaint)

                val paceText = formatPace(frame.paceSecPerKm)
                setDropShadow(bigNumPaint, u)
                bigNumPaint.textAlign = Paint.Align.LEFT
                bigNumPaint.color = Color.WHITE
                bigNumPaint.textSize = 96f * u
                drawCrispText(canvas, paceText, margin, cursorY, bigNumPaint)
                val paceW = bigNumPaint.measureText(paceText)
                clearDropShadow(bigNumPaint)

                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 26f * u
                labelPaint.color = accent
                drawCrispText(canvas, " /KM", margin + paceW + 4f * u, cursorY - 6f * u, labelPaint)
                cursorY -= 126f * u
            }

            if (config.showTripStats) {
                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 17f * u
                labelPaint.color = Color.argb(215, 225, 234, 248)
                drawCrispText(canvas, "DISTANCE", margin, cursorY - 96f * u, labelPaint)

                val distText = formatDistance(frame, config.unit)
                setDropShadow(bigNumPaint, u)
                bigNumPaint.textAlign = Paint.Align.LEFT
                bigNumPaint.color = Color.WHITE
                bigNumPaint.textSize = 108f * u
                drawCrispText(canvas, distText, margin, cursorY, bigNumPaint)
                val distW = bigNumPaint.measureText(distText)
                clearDropShadow(bigNumPaint)

                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 28f * u
                labelPaint.color = accent
                drawCrispText(canvas, " ${config.unit.shortDist}", margin + distW + 4f * u, cursorY - 6f * u, labelPaint)
            }
        } else {
            // Landscape Editorial Horizontal Hero Strip
            var x = margin
            val heroSize = 86f * u
            val labelY = cursorY - heroSize + 6f * u

            if (config.showTripStats) {
                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 17f * u
                labelPaint.color = Color.argb(215, 225, 234, 248)
                drawCrispText(canvas, "DISTANCE", x, labelY, labelPaint)

                val distText = formatDistance(frame, config.unit)
                setDropShadow(bigNumPaint, u)
                bigNumPaint.textAlign = Paint.Align.LEFT
                bigNumPaint.color = Color.WHITE
                bigNumPaint.textSize = heroSize
                drawCrispText(canvas, distText, x, cursorY, bigNumPaint)
                val dw = bigNumPaint.measureText(distText)
                clearDropShadow(bigNumPaint)

                labelPaint.textSize = 24f * u
                labelPaint.color = accent
                drawCrispText(canvas, " ${config.unit.shortDist}", x + dw + 2f * u, cursorY - 4f * u, labelPaint)
                x += dw + 100f * u
            }

            if (config.showSpeedometer) {
                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 17f * u
                labelPaint.color = accent
                drawCrispText(canvas, "PACE", x, labelY, labelPaint)

                val paceText = formatPace(frame.paceSecPerKm)
                setDropShadow(bigNumPaint, u)
                bigNumPaint.textAlign = Paint.Align.LEFT
                bigNumPaint.color = Color.WHITE
                bigNumPaint.textSize = heroSize
                drawCrispText(canvas, paceText, x, cursorY, bigNumPaint)
                val pw = bigNumPaint.measureText(paceText)
                clearDropShadow(bigNumPaint)

                labelPaint.textSize = 24f * u
                labelPaint.color = accent
                drawCrispText(canvas, " /KM", x + pw + 2f * u, cursorY - 4f * u, labelPaint)
                x += pw + 115f * u
            }

            if (config.showTripStats) {
                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 17f * u
                labelPaint.color = Color.argb(215, 225, 234, 248)
                drawCrispText(canvas, "TIME", x, labelY, labelPaint)

                setDropShadow(bigNumPaint, u)
                bigNumPaint.textAlign = Paint.Align.LEFT
                bigNumPaint.color = Color.WHITE
                bigNumPaint.textSize = 76f * u
                drawCrispText(canvas, formatElapsed(frame.movingTimeSec), x, cursorY, bigNumPaint)
                clearDropShadow(bigNumPaint)
            }

            if (config.showElevationGraph) {
                val sparkW = 280f * u
                if (w - margin - sparkW > x + 150f * u) {
                    drawDjiSpeedGraph(canvas, w - margin - sparkW, cursorY - 86f * u, sparkW, 86f * u, track, frame, config, u)
                }
            }
        }
    }

    // =========================================================================
    // RUNNING PRESET 3: MARATHON BROADCAST TICKER (Live Bar + KM Split Chart)
    // =========================================================================
    private fun drawMarathonBroadcast(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 34f * u
        val bottomY = h - (if (isPortrait) h * 0.085f else margin)
        val fullW = w - margin * 2f
        val accent = config.accent.colorInt
        val tickerOpacity = if (cardOpacity <= 0.01f) 0f else (cardOpacity + 0.14f).coerceAtMost(0.92f)

        // Top-Left: TV Race Broadcast Live Clock Bug
        if (config.showCompassClock) {
            val pillH = 48f * u
            val raceClock = formatElapsed(frame.movingTimeSec)
            val pillW = 278f * u
            drawGlassCard(canvas, margin, margin, margin + pillW, margin + pillH, 10f * u, tickerOpacity, u)
            // Red LIVE indicator dot
            accentFillPaint.color = Color.parseColor("#FF2D55")
            canvas.drawCircle(margin + 20f * u, margin + pillH * 0.5f, 6.5f * u, accentFillPaint)
            labelPaint.textAlign = Paint.Align.LEFT
            labelPaint.textSize = 15f * u
            labelPaint.color = Color.argb(220, 235, 240, 250)
            drawCrispText(canvas, "RACE", margin + 35f * u, margin + pillH * 0.65f, labelPaint)

            valuePaint.textAlign = Paint.Align.RIGHT
            valuePaint.textSize = 24f * u
            valuePaint.color = Color.WHITE
            drawCrispText(canvas, raceClock, margin + pillW - 16f * u, margin + pillH * 0.69f, valuePaint)
        }

        // Top-Right: Clean Route Minimap
        if (config.showMiniMap && track.hasGps) {
            val mapSize = (if (isPortrait) 190f else 205f) * u
            drawMiniMapCard(canvas, w - margin - mapSize, margin, mapSize, mapSize, track, frame, config, tickerOpacity, u, showCard = false)
        }

        // Bottom: Full-Width Marathon TV Broadcast Lower-Third Ticker
        val tickerH = (if (isPortrait) 156f else 112f) * u
        val tickerTop = bottomY - tickerH
        drawGlassCard(canvas, margin, tickerTop, w - margin, bottomY, 14f * u, tickerOpacity, u)

        // Signature Broadcast Left Accent Bar
        accentFillPaint.color = accent
        rectF.set(margin, tickerTop, margin + 9f * u, bottomY)
        canvas.drawRoundRect(rectF, 4f * u, 4f * u, accentFillPaint)

        val padX = 24f * u
        if (isPortrait) {
            // Top Row inside Ticker: Live Pace (Left) + HR Zone Pill & SPM (Right)
            if (config.showSpeedometer) {
                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 13f * u
                labelPaint.color = accent
                drawCrispText(canvas, "LIVE PACE", margin + padX, tickerTop + 23f * u, labelPaint)

                val paceStr = formatPace(frame.paceSecPerKm)
                valuePaint.textAlign = Paint.Align.LEFT
                valuePaint.textSize = 48f * u
                valuePaint.color = Color.WHITE
                drawCrispText(canvas, paceStr, margin + padX, tickerTop + 68f * u, valuePaint)
                val pw = valuePaint.measureText(paceStr)
                labelPaint.textSize = 16f * u
                labelPaint.color = Color.argb(200, 215, 225, 240)
                drawCrispText(canvas, " /KM", margin + padX + pw + 3f * u, tickerTop + 66f * u, labelPaint)
            }

            if (config.showBiometrics && (frame.heartRateBpm != null || frame.runningCadenceSpm != null)) {
                val rightX = w - margin - 18f * u
                frame.heartRateBpm?.let { bpm ->
                    val z = hrZoneIndex(bpm)
                    val zCol = hrZoneColor(z)
                    val badgeW = 134f * u
                    val badgeH = 34f * u
                    accentFillPaint.color = Color.argb(225, Color.red(zCol), Color.green(zCol), Color.blue(zCol))
                    rectF.set(rightX - badgeW, tickerTop + 14f * u, rightX, tickerTop + 14f * u + badgeH)
                    canvas.drawRoundRect(rectF, 8f * u, 8f * u, accentFillPaint)
                    valuePaint.textAlign = Paint.Align.CENTER
                    valuePaint.textSize = 18f * u
                    valuePaint.color = Color.WHITE
                    canvas.drawText("♥ $bpm · Z$z", rightX - badgeW * 0.5f, tickerTop + 37f * u, valuePaint)
                }
                frame.runningCadenceSpm?.let { spm ->
                    valuePaint.textAlign = Paint.Align.RIGHT
                    valuePaint.textSize = 18f * u
                    valuePaint.color = Color.parseColor("#32D74B")
                    drawCrispText(canvas, "$spm SPM", rightX, tickerTop + 70f * u, valuePaint)
                }
            }

            // Subtle horizontal divider inside ticker
            strokePaint.color = Color.argb(55, 255, 255, 255)
            strokePaint.strokeWidth = 1.5f * u
            canvas.drawLine(margin + padX, tickerTop + 82f * u, w - margin - 18f * u, tickerTop + 82f * u, strokePaint)

            // Bottom Row inside Ticker: 4 Equal Race Stats
            if (config.showTripStats) {
                val innerW = (fullW - padX - 18f * u).coerceAtLeast(120f * u)
                val colW = innerW / 4f
                val rowY = tickerTop + 104f * u
                drawStatCell(canvas, margin + padX, rowY, "DIST", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}", 12f * u, 23f * u, Color.WHITE, u)
                drawStatCell(canvas, margin + padX + colW, rowY, "AVG PACE", formatPace(frame.avgPaceSecPerKm), 12f * u, 23f * u, accent, u)
                drawStatCell(canvas, margin + padX + colW * 2f, rowY, "TIME", formatElapsed(frame.movingTimeSec), 12f * u, 23f * u, Color.WHITE, u)
                drawStatCell(canvas, margin + padX + colW * 3f, rowY, "GAIN", "+${formatElev(frame.elevationGainM, config.unit)}${config.unit.shortElev.lowercase()}", 12f * u, 23f * u, Color.WHITE, u)
            }
        } else {
            // Landscape Single-Row TV Broadcast Lower-Third
            var x = margin + padX
            if (config.showSpeedometer) {
                labelPaint.textAlign = Paint.Align.LEFT
                labelPaint.textSize = 14f * u
                labelPaint.color = accent
                drawCrispText(canvas, "LIVE PACE", x, tickerTop + 27f * u, labelPaint)

                val paceStr = formatPace(frame.paceSecPerKm)
                valuePaint.textAlign = Paint.Align.LEFT
                valuePaint.textSize = 56f * u
                valuePaint.color = Color.WHITE
                drawCrispText(canvas, paceStr, x, tickerTop + 84f * u, valuePaint)
                val pw = valuePaint.measureText(paceStr)
                labelPaint.textSize = 17f * u
                labelPaint.color = Color.argb(200, 215, 225, 240)
                drawCrispText(canvas, " /KM", x + pw + 3f * u, tickerTop + 82f * u, labelPaint)
                x += pw + 82f * u
            }

            // Right Biometrics Zone Block width reservation
            val rightBlockW = if (config.showBiometrics && (frame.heartRateBpm != null || frame.runningCadenceSpm != null)) 200f * u else 0f
            val statsRight = w - margin - 18f * u - rightBlockW

            if (config.showTripStats && statsRight > x + 160f * u) {
                val statsW = statsRight - x
                val colW = statsW / 4f
                val rowY = tickerTop + 34f * u
                drawStatCell(canvas, x, rowY, "DISTANCE", "${formatDistance(frame, config.unit)} ${config.unit.shortDist}", 14f * u, 30f * u, Color.WHITE, u)
                drawStatCell(canvas, x + colW, rowY, "AVG PACE", formatPace(frame.avgPaceSecPerKm), 14f * u, 30f * u, accent, u)
                drawStatCell(canvas, x + colW * 2f, rowY, "TIME", formatElapsed(frame.movingTimeSec), 14f * u, 30f * u, Color.WHITE, u)
                drawStatCell(canvas, x + colW * 3f, rowY, "ELEV GAIN", "+${formatElev(frame.elevationGainM, config.unit)} ${config.unit.shortElev}", 14f * u, 30f * u, Color.WHITE, u)
            }

            if (rightBlockW > 0f) {
                val rx = w - margin - 18f * u
                frame.heartRateBpm?.let { bpm ->
                    val z = hrZoneIndex(bpm)
                    val zCol = hrZoneColor(z)
                    val badgeW = 160f * u
                    val badgeH = 38f * u
                    accentFillPaint.color = Color.argb(230, Color.red(zCol), Color.green(zCol), Color.blue(zCol))
                    rectF.set(rx - badgeW, tickerTop + 18f * u, rx, tickerTop + 18f * u + badgeH)
                    canvas.drawRoundRect(rectF, 9f * u, 9f * u, accentFillPaint)
                    valuePaint.textAlign = Paint.Align.CENTER
                    valuePaint.textSize = 20f * u
                    valuePaint.color = Color.WHITE
                    canvas.drawText("♥ $bpm · Z$z", rx - badgeW * 0.5f, tickerTop + 44f * u, valuePaint)
                }
                frame.runningCadenceSpm?.let { spm ->
                    valuePaint.textAlign = Paint.Align.RIGHT
                    valuePaint.textSize = 21f * u
                    valuePaint.color = Color.parseColor("#32D74B")
                    drawCrispText(canvas, "⟳ $spm SPM", rx, tickerTop + 86f * u, valuePaint)
                }
            }
        }

        // Above Broadcast Ticker: Signature KM SPLIT BAR CHART (or chosen Power/Cadence/Speed graph)
        if (config.showElevationGraph) {
            val splitH = (if (isPortrait) 108f else 112f) * u
            val splitTop = tickerTop - 12f * u - splitH
            if (config.graphMetricMode == GraphMetricMode.AUTO && track.kmSplits.isNotEmpty()) {
                drawKmSplitsCard(canvas, margin, splitTop, fullW, splitH, track, frame, config, tickerOpacity, u)
            } else {
                drawElevationGraphCard(canvas, margin, splitTop, fullW, splitH, track, frame, config, tickerOpacity, u, showCard = true)
            }
        }
    }

    private fun drawKmSplitsCard(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float
    ) {
        drawGlassCard(canvas, left, top, left + width, top + height, 14f * u, cardOpacity, u)
        val splits = track.kmSplits
        if (splits.isEmpty()) return

        val padX = 16f * u
        val activeIdx = splits.indexOfFirst { frame.timeSec >= it.startTimeSec && frame.timeSec <= it.endTimeSec }
            .let { if (it >= 0) it else splits.indexOfLast { s -> frame.timeSec >= s.startTimeSec }.coerceAtLeast(0) }

        // Display up to 8 splits centered around the active KM so bars stay readable even in a 42K marathon
        val maxBars = 8
        val startIdx = if (splits.size <= maxBars) 0 else (activeIdx - maxBars / 2).coerceIn(0, splits.size - maxBars)
        val visible = splits.subList(startIdx, min(splits.size, startIdx + maxBars))

        // Header row
        val curKmNum = splits[activeIdx].kmIndex
        labelPaint.textAlign = Paint.Align.LEFT
        labelPaint.textSize = 13.5f * u
        labelPaint.color = config.accent.colorInt
        drawCrispText(canvas, "KM SPLITS  (KM $curKmNum / ${splits.size})", left + padX, top + 19f * u, labelPaint)

        val curSplitPace = formatPace(splits[activeIdx].paceSecPerKm)
        valuePaint.textAlign = Paint.Align.RIGHT
        valuePaint.textSize = 15f * u
        valuePaint.color = Color.WHITE
        drawCrispText(canvas, "SPLIT KM$curKmNum: $curSplitPace /km", left + width - padX, top + 19f * u, valuePaint)

        // Faster pace (lower sec/km) -> taller bar
        val minPace = visible.minOf { it.paceSecPerKm }
        val maxPace = visible.maxOf { it.paceSecPerKm }
        val paceSpan = (maxPace - minPace).coerceAtLeast(25.0)

        val chartTop = top + 36f * u
        val chartBottom = top + height - 22f * u
        val chartH = (chartBottom - chartTop).coerceAtLeast(20f * u)
        val innerW = (width - padX * 2f).coerceAtLeast(60f * u)
        val gap = 8f * u
        val barW = ((innerW - gap * (visible.size - 1)) / visible.size).coerceAtLeast(16f * u)
        val ac = config.accent.colorInt

        for (i in visible.indices) {
            val sp = visible[i]
            val globalIdx = startIdx + i
            val bx = left + padX + i * (barW + gap)
            val speedScore = (1.0 - ((sp.paceSecPerKm - minPace) / paceSpan)).toFloat().coerceIn(0f, 1f)
            val bh = chartH * (0.34f + speedScore * 0.66f)
            val by = chartBottom - bh

            val isActive = globalIdx == activeIdx
            val isCompleted = frame.timeSec >= sp.endTimeSec

            accentFillPaint.color = when {
                isActive -> ac
                isCompleted -> Color.argb(185, Color.red(ac), Color.green(ac), Color.blue(ac))
                else -> Color.argb(72, 200, 212, 230)
            }
            rectF.set(bx, by, bx + barW, chartBottom)
            canvas.drawRoundRect(rectF, 5f * u, 5f * u, accentFillPaint)

            if (isActive) {
                cardBorderPaint.color = Color.WHITE
                cardBorderPaint.strokeWidth = 2.2f * u
                canvas.drawRoundRect(rectF, 5f * u, 5f * u, cardBorderPaint)
            }

            // Pace label on top of bar
            labelPaint.textAlign = Paint.Align.CENTER
            labelPaint.textSize = (if (visible.size > 6) 11.5f else 13f) * u
            labelPaint.color = if (isActive) Color.WHITE else Color.argb(215, 225, 235, 248)
            drawCrispText(canvas, formatPace(sp.paceSecPerKm), bx + barW * 0.5f, by - 4f * u, labelPaint)

            // KM index label below bar
            labelPaint.textAlign = Paint.Align.CENTER
            labelPaint.textSize = 12f * u
            labelPaint.color = if (isActive) ac else Color.argb(185, 205, 215, 230)
            drawCrispText(canvas, "K${sp.kmIndex}", bx + barW * 0.5f, top + height - 6f * u, labelPaint)
        }
    }

    // =========================================================================
    // RUNNING PRESET 4: TRAIL RUN / ULTRA PRO (Mountain ClimbPro + Pace/Grade)
    // =========================================================================
    private fun drawTrailRunPro(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 34f * u
        val bottomY = h - (if (isPortrait) h * 0.085f else margin)
        val gap = 10f * u
        val tileOpacity = if (cardOpacity <= 0.01f) 0f else (cardOpacity + 0.14f).coerceAtMost(0.92f)

        // Top-Left: Mountain Altitude & Compass Trail Pill
        if (config.showCompassClock) {
            val pillText = "▲ ${formatElev(frame.elevationM, config.unit)}${config.unit.shortElev.lowercase()}  •  ${cardinalFromDeg(frame.headingDeg)} ${frame.headingDeg.roundToInt()}°  •  ${formatClock(frame.epochMs)}"
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 19f * u
            val pillW = (valuePaint.measureText(pillText) + 48f * u).coerceAtMost(w - margin * 2f)
            val pillH = 46f * u
            drawGlassCard(canvas, margin, margin, margin + pillW, margin + pillH, 10f * u, tileOpacity, u)
            accentFillPaint.color = Color.parseColor("#30D158")
            canvas.drawCircle(margin + 20f * u, margin + pillH * 0.5f, 6f * u, accentFillPaint)
            valuePaint.color = Color.WHITE
            drawCrispText(canvas, pillText, margin + 34f * u, margin + pillH * 0.67f, valuePaint)
        }

        // Top-Right: Clean Floating Trail GPS Route Map
        if (config.showMiniMap && track.hasGps) {
            val mapSize = (if (isPortrait) 195f else 210f) * u
            drawMiniMapCard(canvas, w - margin - mapSize, margin, mapSize, mapSize, track, frame, config, tileOpacity, u, showCard = false)
        }

        // Bottom: 4 Trail-Specific Telemetry Tiles (Pace, Grade/Alt, Dist/Elev Gain, HR Zone/SPM)
        val fullW = w - margin * 2f
        val tileH = (if (isPortrait) 96f else 108f) * u
        var cursorBottom = bottomY

        val tiles = mutableListOf<QuadTile>()
        if (config.showSpeedometer) {
            tiles.add(
                QuadTile(
                    label = "PACE (/KM)",
                    value = formatPace(frame.paceSecPerKm),
                    sub = "AVG ${formatPace(frame.avgPaceSecPerKm)}",
                    barColor = config.accent.colorInt,
                    valueColor = Color.WHITE
                )
            )
        }
        if (config.showTripStats) {
            tiles.add(
                QuadTile(
                    label = "GRADE / ALT",
                    value = formatGrade(frame.gradePercent),
                    sub = "${formatElev(frame.elevationM, config.unit)} ${config.unit.shortElev}",
                    barColor = climbProColor(frame.gradePercent.toFloat()),
                    valueColor = climbProColor(frame.gradePercent.toFloat())
                )
            )
            tiles.add(
                QuadTile(
                    label = "DIST / GAIN",
                    value = "${formatDistance(frame, config.unit)} ${config.unit.shortDist}",
                    sub = "+${formatElev(frame.elevationGainM, config.unit)}${config.unit.shortElev.lowercase()} · ${formatElapsed(frame.movingTimeSec)}",
                    barColor = Color.parseColor("#30D158"),
                    valueColor = Color.WHITE
                )
            )
        }
        if (config.showBiometrics && (frame.heartRateBpm != null || frame.runningCadenceSpm != null)) {
            val hr = frame.heartRateBpm
            val spm = frame.runningCadenceSpm
            if (hr != null) {
                val z = hrZoneIndex(hr)
                val sub = if (spm != null) "Z$z · $spm SPM" else "BPM · Z$z"
                tiles.add(
                    QuadTile(
                        label = "HR / CADENCE",
                        value = "♥ $hr",
                        sub = sub,
                        barColor = hrZoneColor(z),
                        valueColor = Color.WHITE
                    )
                )
            } else if (spm != null) {
                tiles.add(
                    QuadTile(
                        label = "CADENCE",
                        value = "$spm",
                        sub = "STEPS / MIN",
                        barColor = Color.parseColor("#32D74B"),
                        valueColor = Color.WHITE
                    )
                )
            }
        }

        if (tiles.isNotEmpty()) {
            if (isPortrait && tiles.size > 2) {
                val row1 = tiles.take(2)
                val row2 = tiles.drop(2).take(2)
                val row2Top = cursorBottom - tileH
                drawEdgeTileRow(canvas, margin, row2Top, fullW, tileH, gap, row2, tileOpacity, u)
                val row1Top = row2Top - gap - tileH
                drawEdgeTileRow(canvas, margin, row1Top, fullW, tileH, gap, row1, tileOpacity, u)
                cursorBottom = row1Top - gap
            } else {
                val top = cursorBottom - tileH
                drawEdgeTileRow(canvas, margin, top, fullW, tileH, gap, tiles.take(4), tileOpacity, u)
                cursorBottom = top - gap
            }
        }

        // Above Grid: Color-Graded Mountain Elevation / ClimbPro Graph
        if (config.showElevationGraph) {
            val climbH = (if (isPortrait) 108f else 118f) * u
            drawClimbProGraph(canvas, margin, cursorBottom - climbH, fullW, climbH, track, frame, config, tileOpacity, u)
        }
    }

    // =========================================================================
    // CYCLING PRO PRESET: PRO PELOTON / POWER METER HUD (Power Zone Graph + Cadence Dial/Graph)
    // =========================================================================
    private fun drawProPelotonPower(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        isPortrait: Boolean,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float
    ) {
        val margin = 34f * u
        val bottomY = h - (if (isPortrait) h * 0.085f else margin)
        val fullW = w - margin * 2f
        val gap = 12f * u
        val panelOpacity = if (cardOpacity <= 0.01f) 0f else (cardOpacity + 0.14f).coerceAtMost(0.92f)
        val ftp = config.ftpWatts.coerceIn(100, 500)
        val curWatts = frame.powerWatts ?: 0
        val pZone = powerZoneIndex(curWatts, ftp)
        val pZoneCol = if (frame.powerWatts != null) powerZoneColor(pZone) else config.accent.colorInt

        // Top-Left: Broadcast Power Zone + FTP Pill
        if (config.showCompassClock) {
            val pillText = if (frame.powerWatts != null) {
                "${powerZoneName(pZone)}  •  FTP ${ftp}W  •  ${formatClock(frame.epochMs)}"
            } else {
                "PRO PELOTON  •  ${cardinalFromDeg(frame.headingDeg)}  •  ${formatClock(frame.epochMs)}"
            }
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.textSize = 18f * u
            val pillW = (valuePaint.measureText(pillText) + 52f * u).coerceAtMost(w - margin * 2f)
            val pillH = 44f * u
            drawGlassCard(canvas, margin, margin, margin + pillW, margin + pillH, 10f * u, panelOpacity, u)
            accentFillPaint.color = pZoneCol
            canvas.drawCircle(margin + 22f * u, margin + pillH * 0.5f, 7f * u, accentFillPaint)
            valuePaint.color = Color.WHITE
            drawCrispText(canvas, pillText, margin + 36f * u, margin + pillH * 0.67f, valuePaint)
        }

        // Top-Right: Clean Route Minimap
        if (config.showMiniMap && track.hasGps) {
            val mapSize = (if (isPortrait) 190f else 205f) * u
            drawMiniMapCard(canvas, w - margin - mapSize, margin, mapSize, mapSize, track, frame, config, panelOpacity, u, showCard = false)
        }

        var cursorBottom = bottomY

        // 1. Bottom Structured 4-Column Trip & Speed Bar
        if (config.showTripStats) {
            val stripH = (if (isPortrait) 92f else 88f) * u
            val stripTop = cursorBottom - stripH
            drawGlassCard(canvas, margin, stripTop, w - margin, cursorBottom, 14f * u, panelOpacity, u)

            val pad = 18f * u
            val innerW = (fullW - pad * 2f).coerceAtLeast(120f * u)
            val colW = innerW / 4f
            val rowY = stripTop + (if (isPortrait) 26f else 28f) * u
            val valSz = (if (isPortrait) 24f else 28f) * u
            val lblSz = (if (isPortrait) 12.5f else 13.5f) * u

            drawStatCell(
                canvas,
                margin + pad,
                rowY,
                config.unit.shortSpeed,
                formatPrimarySpeed(frame, config.unit),
                lblSz,
                valSz,
                config.accent.colorInt,
                u
            )
            drawStatCell(
                canvas,
                margin + pad + colW,
                rowY,
                "DISTANCE",
                "${formatDistance(frame, config.unit)} ${config.unit.shortDist}",
                lblSz,
                valSz,
                Color.WHITE,
                u
            )
            drawStatCell(
                canvas,
                margin + pad + colW * 2f,
                rowY,
                "GRADE",
                formatGrade(frame.gradePercent),
                lblSz,
                valSz,
                gradeColor(frame.gradePercent),
                u
            )
            val col4Label = if (frame.heartRateBpm != null && config.showBiometrics) "HEART RATE" else "TIME"
            val col4Val = if (frame.heartRateBpm != null && config.showBiometrics) {
                "♥ ${frame.heartRateBpm}"
            } else {
                formatElapsed(frame.movingTimeSec)
            }
            val col4Color = if (frame.heartRateBpm != null && config.showBiometrics) {
                hrZoneColor(hrZoneIndex(frame.heartRateBpm))
            } else {
                Color.WHITE
            }
            drawStatCell(
                canvas,
                margin + pad + colW * 3f,
                rowY,
                col4Label,
                col4Val,
                lblSz,
                valSz,
                col4Color,
                u
            )
            cursorBottom = stripTop - gap
        }

        // 2. Hero Power Meter Card + Circular Cadence Sweet-Spot Dial
        if (config.showSpeedometer || config.showBiometrics) {
            val heroH = (if (isPortrait) 184f else 174f) * u
            val heroTop = cursorBottom - heroH
            val dialSize = heroH
            val powerW = (fullW - dialSize - gap).coerceAtLeast(180f * u)

            // Left: Pro Power Meter Broadcast Card (Giant Watts + Zone Badge + 6-Zone Bar + Avg/Max)
            drawGlassCard(canvas, margin, heroTop, margin + powerW, cursorBottom, 16f * u, panelOpacity, u)
            accentFillPaint.color = pZoneCol
            rectF.set(margin, heroTop + 10f * u, margin + 8f * u, cursorBottom - 10f * u)
            canvas.drawRoundRect(rectF, 4f * u, 4f * u, accentFillPaint)

            val px = margin + 22f * u
            labelPaint.textAlign = Paint.Align.LEFT
            labelPaint.textSize = 14f * u
            labelPaint.color = Color.argb(210, 220, 230, 245)
            drawCrispText(canvas, "POWER METER", px, heroTop + 26f * u, labelPaint)

            // Solid Zone Badge top-right of Power card
            if (frame.powerWatts != null) {
                val badgeText = "Z$pZone"
                val bw = 54f * u
                val bh = 28f * u
                val br = margin + powerW - 14f * u
                accentFillPaint.color = pZoneCol
                rectF.set(br - bw, heroTop + 12f * u, br, heroTop + 12f * u + bh)
                canvas.drawRoundRect(rectF, 7f * u, 7f * u, accentFillPaint)
                labelPaint.textAlign = Paint.Align.CENTER
                labelPaint.textSize = 15f * u
                labelPaint.color = if (pZone == 4) Color.BLACK else Color.WHITE
                canvas.drawText(badgeText, br - bw * 0.5f, heroTop + 31f * u, labelPaint)
            }

            // Giant Watt Readout
            val pwrStr = frame.powerWatts?.toString() ?: "--"
            setDropShadow(bigNumPaint, u)
            bigNumPaint.textAlign = Paint.Align.LEFT
            bigNumPaint.color = Color.WHITE
            bigNumPaint.textSize = (if (isPortrait) 68f else 74f) * u
            drawCrispText(canvas, pwrStr, px, heroTop + (if (isPortrait) 96f else 98f) * u, bigNumPaint)
            val pw = bigNumPaint.measureText(pwrStr)
            clearDropShadow(bigNumPaint)

            labelPaint.textAlign = Paint.Align.LEFT
            labelPaint.textSize = 24f * u
            labelPaint.color = pZoneCol
            drawCrispText(canvas, " W", px + pw + 2f * u, heroTop + (if (isPortrait) 92f else 94f) * u, labelPaint)

            // Avg / Max Power sub-row
            val avgP = frame.avgPowerWatts?.let { "${it}W" } ?: "--"
            val maxP = frame.maxPowerWatts?.let { "${it}W" } ?: "--"
            labelPaint.textAlign = Paint.Align.LEFT
            labelPaint.textSize = 14.5f * u
            labelPaint.color = Color.argb(215, 220, 232, 248)
            drawCrispText(canvas, "AVG $avgP   •   MAX $maxP", px, heroTop + (if (isPortrait) 128f else 124f) * u, labelPaint)

            // 6-Zone Power Segmented Bar (Z1..Z6)
            val barLeft = px
            val barRight = margin + powerW - 16f * u
            val barTop = cursorBottom - 26f * u
            val barH = 12f * u
            val segGap = 4f * u
            val segW = ((barRight - barLeft) - segGap * 5f) / 6f
            val activeZ = if (frame.powerWatts != null) pZone else 0
            for (z in 1..6) {
                val sl = barLeft + (z - 1) * (segW + segGap)
                val col = powerZoneColor(z)
                val alpha = if (activeZ > 0 && z <= activeZ) 240 else 65
                accentFillPaint.color = Color.argb(alpha, Color.red(col), Color.green(col), Color.blue(col))
                rectF.set(sl, barTop, sl + segW, barTop + barH)
                canvas.drawRoundRect(rectF, 4f * u, 4f * u, accentFillPaint)
            }

            // Right: Circular Cadence Sweet-Spot Dial (RPM)
            drawCadenceDial(canvas, w - margin - dialSize, heroTop, dialSize, frame, config, panelOpacity, u)

            cursorBottom = heroTop - gap
        }

        // 3. Dual Live Graphs: Power Zone Curve + Cadence Sweet-Spot Curve!
        if (config.showElevationGraph) {
            if (isPortrait) {
                val cadH = 76f * u
                val cadTop = cursorBottom - cadH
                drawCadenceCurveGraph(canvas, margin, cadTop, fullW, cadH, track, frame, config, panelOpacity, u, showCard = true)

                val pwrH = 88f * u
                val pwrTop = cadTop - gap - pwrH
                drawPowerCurveGraph(canvas, margin, pwrTop, fullW, pwrH, track, frame, config, panelOpacity, u, showCard = true)
            } else {
                val graphH = 104f * u
                val graphTop = cursorBottom - graphH
                val pwrW = (fullW - gap) * 0.54f
                val cadW = fullW - gap - pwrW
                drawPowerCurveGraph(canvas, margin, graphTop, pwrW, graphH, track, frame, config, panelOpacity, u, showCard = true)
                drawCadenceCurveGraph(canvas, margin + pwrW + gap, graphTop, cadW, graphH, track, frame, config, panelOpacity, u, showCard = true)
            }
        }
    }

    // =========================================================================
    // POWER METER & CADENCE GRAPH / DIAL RENDERERS
    // =========================================================================

    private fun drawCadenceDial(
        canvas: Canvas,
        left: Float,
        top: Float,
        size: Float,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float
    ) {
        val cx = left + size * 0.5f
        val cy = top + size * 0.5f
        val outerR = size * 0.47f

        if (cardOpacity > 0.01f) {
            cardFillPaint.color = Color.argb((cardOpacity * 255).toInt(), 8, 12, 20)
            canvas.drawCircle(cx, cy, outerR, cardFillPaint)
            cardBorderPaint.color = Color.argb(85, 220, 235, 250)
            cardBorderPaint.strokeWidth = 2.2f * u
            canvas.drawCircle(cx, cy, outerR, cardBorderPaint)
        } else if (highContrastActive) {
            subtleFillPaint.color = Color.argb(120, 6, 10, 18)
            canvas.drawCircle(cx, cy, outerR, subtleFillPaint)
        }

        val arcR = outerR - 12f * u
        val startAngle = 145f
        val totalSweep = 250f
        rectF.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)

        val cadVal = if (isRunningMode) frame.runningCadenceSpm else frame.cadenceRpm
        val maxCad = if (isRunningMode) 210f else 130f
        val minCad = if (isRunningMode) 120f else 0f
        val sweetMin = if (isRunningMode) 170f else 85f
        val sweetMax = if (isRunningMode) 185f else 95f

        // Background track + daylight casing
        if (highContrastActive) {
            arcCasingPaint.strokeWidth = 15f * u
            canvas.drawArc(rectF, startAngle, totalSweep, false, arcCasingPaint)
        }
        arcTrackPaint.color = Color.argb(95, 255, 255, 255)
        arcTrackPaint.strokeWidth = 9.5f * u
        canvas.drawArc(rectF, startAngle, totalSweep, false, arcTrackPaint)

        // Highlight Sweet-Spot Cadence Band (85-95 RPM / 170-185 SPM) on arc
        val swStartFrac = ((sweetMin - minCad) / (maxCad - minCad)).coerceIn(0f, 1f)
        val swEndFrac = ((sweetMax - minCad) / (maxCad - minCad)).coerceIn(0f, 1f)
        arcActivePaint.color = Color.argb(140, 50, 215, 75)
        arcActivePaint.strokeWidth = 11f * u
        canvas.drawArc(
            rectF,
            startAngle + totalSweep * swStartFrac,
            totalSweep * (swEndFrac - swStartFrac),
            false,
            arcActivePaint
        )

        // Active Cadence Sweep
        val frac = if (cadVal != null) {
            ((cadVal - minCad) / (maxCad - minCad)).coerceIn(0f, 1f)
        } else 0f
        val inSweetSpot = cadVal != null && cadVal.toFloat() in sweetMin..sweetMax
        val activeCol = when {
            cadVal == null -> Color.argb(140, 200, 210, 225)
            inSweetSpot -> Color.parseColor("#32D74B")
            cadVal > sweetMax -> Color.parseColor("#FF9F0A")
            else -> Color.parseColor("#00E5FF")
        }

        if (frac > 0.01f) {
            arcActivePaint.color = activeCol
            arcActivePaint.strokeWidth = 9.5f * u
            canvas.drawArc(rectF, startAngle, totalSweep * frac, false, arcActivePaint)

            val tipRad = Math.toRadians((startAngle + totalSweep * frac).toDouble())
            val tx = cx + (arcR * cos(tipRad)).toFloat()
            val ty = cy + (arcR * sin(tipRad)).toFloat()
            accentFillPaint.color = Color.argb(115, Color.red(activeCol), Color.green(activeCol), Color.blue(activeCol))
            canvas.drawCircle(tx, ty, 11f * u, accentFillPaint)
            accentFillPaint.color = Color.WHITE
            canvas.drawCircle(tx, ty, 5f * u, accentFillPaint)
        }

        // Top micro label
        labelPaint.textAlign = Paint.Align.CENTER
        labelPaint.textSize = size * 0.072f
        labelPaint.color = Color.argb(215, 220, 232, 248)
        drawCrispText(canvas, "CADENCE", cx, cy - size * 0.16f, labelPaint)

        // Center Cadence Numeral
        setDropShadow(bigNumPaint, u)
        bigNumPaint.textAlign = Paint.Align.CENTER
        bigNumPaint.color = Color.WHITE
        bigNumPaint.textSize = size * 0.28f
        drawCrispText(canvas, cadVal?.toString() ?: "--", cx, cy + size * 0.09f, bigNumPaint)
        clearDropShadow(bigNumPaint)

        // Unit & Avg Cadence
        val unitTxt = if (isRunningMode) "SPM" else "RPM"
        labelPaint.textAlign = Paint.Align.CENTER
        labelPaint.textSize = size * 0.082f
        labelPaint.color = activeCol
        drawCrispText(canvas, unitTxt, cx, cy + size * 0.22f, labelPaint)

        val avgCad = frame.avgCadenceRpm?.let { raw ->
            if (isRunningMode && raw in 55..118) raw * 2 else raw
        }
        if (avgCad != null) {
            labelPaint.textSize = size * 0.068f
            labelPaint.color = Color.argb(190, 210, 222, 238)
            drawCrispText(canvas, "AVG $avgCad", cx, cy + size * 0.34f, labelPaint)
        }
    }

    private fun drawPowerCurveGraph(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float,
        showCard: Boolean
    ) {
        if (showCard && cardOpacity > 0.01f) {
            drawGlassCard(canvas, left, top, left + width, top + height, 14f * u, cardOpacity, u)
        }

        val padX = 14f * u
        val padTop = 24f * u
        val padBottom = 8f * u
        val gLeft = left + padX
        val gTop = top + padTop
        val gW = (width - padX * 2f).coerceAtLeast(20f)
        val gH = (height - padTop - padBottom).coerceAtLeast(14f)
        val gBottom = gTop + gH

        val ftp = config.ftpWatts.coerceIn(100, 500)
        val curW = frame.powerWatts
        val curZone = curW?.let { powerZoneIndex(it, ftp) } ?: 1
        val headerCol = if (curW != null) powerZoneColor(curZone) else Color.parseColor("#FFD60A")

        labelPaint.textAlign = Paint.Align.LEFT
        labelPaint.textSize = 13.5f * u
        labelPaint.color = headerCol
        drawCrispText(canvas, "POWER CURVE (Z1–Z6)", gLeft, top + 17f * u, labelPaint)

        val profile = track.powerProfile
        val rawProfile = track.powerRawProfile
        if (profile.size < 2) {
            labelPaint.textAlign = Paint.Align.CENTER
            labelPaint.textSize = 14f * u
            labelPaint.color = Color.argb(150, 200, 212, 228)
            drawCrispText(canvas, "Tidak ada data Power Meter di file ini", left + width * 0.5f, gTop + gH * 0.6f, labelPaint)
            return
        }

        val rightTxt = buildString {
            append(curW?.let { "${it}W (Z$curZone)" } ?: "--W")
            frame.avgPowerWatts?.let { append("  •  AVG ${it}W") }
        }
        valuePaint.textAlign = Paint.Align.RIGHT
        valuePaint.textSize = 15f * u
        valuePaint.color = Color.WHITE
        drawCrispText(canvas, rightTxt, left + width - padX, top + 17f * u, valuePaint)

        // Color-graded Power Zone vertical slices (ala Zwift / Tour de France)
        val prog = frame.progress.coerceIn(0f, 1f)
        val count = profile.size
        for (i in 0 until count - 1) {
            val f0 = i.toFloat() / (count - 1)
            val f1 = (i + 1).toFloat() / (count - 1)
            val x0 = gLeft + f0 * gW
            val x1 = gLeft + f1 * gW + 0.6f
            val y0 = gBottom - profile[i] * gH
            val y1 = gBottom - profile[i + 1] * gH

            val wVal = if (i < rawProfile.size) rawProfile[i].roundToInt() else 0
            val col = powerZoneColor(powerZoneIndex(wVal, ftp))
            val isPast = f0 <= prog
            val alpha = if (isPast) 195 else 68

            pathB.reset()
            pathB.moveTo(x0, gBottom)
            pathB.lineTo(x0, y0)
            pathB.lineTo(x1, y1)
            pathB.lineTo(x1, gBottom)
            pathB.close()

            subtleFillPaint.color = Color.argb(alpha, Color.red(col), Color.green(col), Color.blue(col))
            canvas.drawPath(pathB, subtleFillPaint)
        }

        // Crisp top power ridge line
        pathA.reset()
        for (i in profile.indices) {
            val px = gLeft + (i.toFloat() / (count - 1)) * gW
            val py = gBottom - profile[i] * gH
            if (i == 0) pathA.moveTo(px, py) else pathA.lineTo(px, py)
        }
        strokePaint.color = Color.argb(235, 255, 255, 255)
        strokePaint.strokeWidth = 2.2f * u
        canvas.drawPath(pathA, strokePaint)

        // Live Marker Cursor
        val markerX = gLeft + prog * gW
        val idxF = prog * (count - 1)
        val idx0 = idxF.toInt().coerceIn(0, count - 1)
        val idx1 = min(count - 1, idx0 + 1)
        val normY = profile[idx0] + (profile[idx1] - profile[idx0]) * (idxF - idx0)
        val markerY = gBottom - normY * gH

        strokePaint.color = Color.argb(190, 255, 255, 255)
        strokePaint.strokeWidth = 2f * u
        canvas.drawLine(markerX, gTop, markerX, gBottom, strokePaint)
        accentFillPaint.color = headerCol
        canvas.drawCircle(markerX, markerY, 6.8f * u, accentFillPaint)
        accentFillPaint.color = Color.WHITE
        canvas.drawCircle(markerX, markerY, 3.2f * u, accentFillPaint)
    }

    private fun drawCadenceCurveGraph(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float,
        showCard: Boolean
    ) {
        if (showCard && cardOpacity > 0.01f) {
            drawGlassCard(canvas, left, top, left + width, top + height, 14f * u, cardOpacity, u)
        }

        val padX = 14f * u
        val padTop = 24f * u
        val padBottom = 8f * u
        val gLeft = left + padX
        val gTop = top + padTop
        val gW = (width - padX * 2f).coerceAtLeast(20f)
        val gH = (height - padTop - padBottom).coerceAtLeast(14f)
        val gBottom = gTop + gH
        val cadGreen = Color.parseColor("#32D74B")
        val unitTxt = if (isRunningMode) "SPM" else "RPM"

        labelPaint.textAlign = Paint.Align.LEFT
        labelPaint.textSize = 13.5f * u
        labelPaint.color = cadGreen
        drawCrispText(canvas, "CADENCE CURVE ($unitTxt)", gLeft, top + 17f * u, labelPaint)

        val profile = track.cadenceProfile
        if (profile.size < 2) {
            labelPaint.textAlign = Paint.Align.CENTER
            labelPaint.textSize = 14f * u
            labelPaint.color = Color.argb(150, 200, 212, 228)
            drawCrispText(canvas, "Tidak ada data Cadence di file ini", left + width * 0.5f, gTop + gH * 0.6f, labelPaint)
            return
        }

        val curCad = if (isRunningMode) frame.runningCadenceSpm else frame.cadenceRpm
        val avgCad = frame.avgCadenceRpm?.let { raw ->
            if (isRunningMode && raw in 55..118) raw * 2 else raw
        }
        val rightTxt = buildString {
            append(curCad?.let { "$it $unitTxt" } ?: "-- $unitTxt")
            avgCad?.let { append("  •  AVG $it") }
        }
        valuePaint.textAlign = Paint.Align.RIGHT
        valuePaint.textSize = 15f * u
        valuePaint.color = Color.WHITE
        drawCrispText(canvas, rightTxt, left + width - padX, top + 17f * u, valuePaint)

        // Draw horizontal Sweet-Spot Ideal Zone Band (85-95 RPM cycling / 170-185 SPM running)
        val ceilingRaw = track.maxCadenceRpm.coerceAtLeast(110).toFloat()
        val rawSweetLow = if (isRunningMode && track.maxCadenceRpm < 130) 85f else if (isRunningMode) 170f else 85f
        val rawSweetHigh = if (isRunningMode && track.maxCadenceRpm < 130) 92.5f else if (isRunningMode) 185f else 95f
        val bandTopY = gBottom - (rawSweetHigh / ceilingRaw).coerceIn(0f, 1f) * gH
        val bandBotY = gBottom - (rawSweetLow / ceilingRaw).coerceIn(0f, 1f) * gH
        if (bandBotY > bandTopY + 2f) {
            subtleFillPaint.color = Color.argb(40, 50, 215, 75)
            canvas.drawRect(gLeft, bandTopY, gLeft + gW, bandBotY, subtleFillPaint)
            strokePaint.color = Color.argb(85, 50, 215, 75)
            strokePaint.strokeWidth = 1.2f * u
            canvas.drawLine(gLeft, bandTopY, gLeft + gW, bandTopY, strokePaint)
            canvas.drawLine(gLeft, bandBotY, gLeft + gW, bandBotY, strokePaint)
        }

        // Build Cadence Curve + Area Fill
        pathA.reset()
        pathB.reset()
        for (i in profile.indices) {
            val frac = i.toFloat() / (profile.size - 1)
            val px = gLeft + frac * gW
            val py = gBottom - profile[i] * gH
            if (i == 0) {
                pathA.moveTo(px, py)
                pathB.moveTo(px, gBottom)
                pathB.lineTo(px, py)
            } else {
                pathA.lineTo(px, py)
                pathB.lineTo(px, py)
            }
        }
        pathB.lineTo(gLeft + gW, gBottom)
        pathB.close()

        subtleFillPaint.shader = LinearGradient(
            0f, gTop, 0f, gBottom,
            Color.argb(115, 50, 215, 75),
            Color.argb(12, 50, 215, 75),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(pathB, subtleFillPaint)
        subtleFillPaint.shader = null

        strokePaint.color = cadGreen
        strokePaint.strokeWidth = 2.6f * u
        canvas.drawPath(pathA, strokePaint)

        // Live Marker Cursor
        val prog = frame.progress.coerceIn(0f, 1f)
        val mx = gLeft + prog * gW
        val idxF = prog * (profile.size - 1)
        val idx0 = idxF.toInt().coerceIn(0, profile.lastIndex)
        val idx1 = min(profile.lastIndex, idx0 + 1)
        val normY = profile[idx0] + (profile[idx1] - profile[idx0]) * (idxF - idx0)
        val my = gBottom - normY * gH

        strokePaint.color = Color.argb(150, 50, 215, 75)
        strokePaint.strokeWidth = 2f * u
        canvas.drawLine(mx, gTop, mx, gBottom, strokePaint)
        accentFillPaint.color = cadGreen
        canvas.drawCircle(mx, my, 6.5f * u, accentFillPaint)
        accentFillPaint.color = Color.WHITE
        canvas.drawCircle(mx, my, 3.2f * u, accentFillPaint)
    }

    private fun drawSpeedCurveCard(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        track: TelemetryTrack,
        frame: TelemetryFrame,
        config: HudConfig,
        cardOpacity: Float,
        u: Float,
        showCard: Boolean
    ) {
        if (showCard && cardOpacity > 0.01f) {
            drawGlassCard(canvas, left, top, left + width, top + height, 14f * u, cardOpacity, u)
        }
        val pad = 12f * u
        drawDjiSpeedGraph(
            canvas,
            left + pad,
            top + 8f * u,
            (width - pad * 2f).coerceAtLeast(20f),
            (height - 14f * u).coerceAtLeast(16f),
            track,
            frame,
            config,
            u
        )
    }

    private fun powerZoneIndex(watts: Int, ftp: Int): Int {
        val pct = watts.toFloat() / ftp.coerceAtLeast(100)
        return when {
            pct < 0.55f -> 1
            pct < 0.75f -> 2
            pct < 0.90f -> 3
            pct < 1.05f -> 4
            pct < 1.20f -> 5
            else -> 6
        }
    }

    private fun powerZoneColor(zone: Int): Int = when (zone) {
        1 -> Color.parseColor("#8E8E93") // Z1 Recovery Gray
        2 -> Color.parseColor("#0A84FF") // Z2 Endurance Blue
        3 -> Color.parseColor("#30D158") // Z3 Tempo Green
        4 -> Color.parseColor("#FFD60A") // Z4 Threshold Yellow
        5 -> Color.parseColor("#FF9F0A") // Z5 VO2Max Orange
        else -> Color.parseColor("#FF453A") // Z6 Anaerobic Red
    }

    private fun powerZoneName(zone: Int): String = when (zone) {
        1 -> "Z1 RECOVERY"
        2 -> "Z2 ENDURANCE"
        3 -> "Z3 TEMPO"
        4 -> "Z4 THRESHOLD"
        5 -> "Z5 VO2MAX"
        else -> "Z6 ANAEROBIC"
    }

    private fun climbProColor(gradePct: Float): Int = when {
        gradePct >= 12f -> Color.parseColor("#BF1932")  // Extreme steep crimson
        gradePct >= 9f -> Color.parseColor("#FF453A")   // Steep red
        gradePct >= 6f -> Color.parseColor("#FF9F0A")   // Hard climb orange
        gradePct >= 3f -> Color.parseColor("#FFD60A")   // Moderate yellow
        else -> Color.parseColor("#30D158")             // Gentle/flat green
    }

    // =========================================================================
    // FORMATTING HELPERS
    // =========================================================================

    private fun formatPrimarySpeed(frame: TelemetryFrame, unit: SpeedUnit): String {
        return when (unit) {
            SpeedUnit.METRIC_KMH -> String.format(Locale.US, "%.1f", frame.speedKmh)
            SpeedUnit.IMPERIAL_MPH -> String.format(Locale.US, "%.1f", frame.speedMph)
            SpeedUnit.PACE_MIN_KM -> formatPace(frame.paceSecPerKm)
        }
    }

    private fun formatAvgSpeed(frame: TelemetryFrame, unit: SpeedUnit): String {
        return when (unit) {
            SpeedUnit.METRIC_KMH -> String.format(Locale.US, "%.1f", frame.avgSpeedKmh)
            SpeedUnit.IMPERIAL_MPH -> String.format(Locale.US, "%.1f", frame.avgSpeedMph)
            SpeedUnit.PACE_MIN_KM -> formatPace(if (frame.avgSpeedMps > 0.3) 1000.0 / frame.avgSpeedMps else null)
        }
    }

    private fun formatPace(secPerKm: Double?): String {
        if (secPerKm == null || secPerKm > 3600.0) return "--:--"
        val total = secPerKm.roundToInt()
        val m = total / 60
        val s = total % 60
        return String.format(Locale.US, "%d:%02d", m, s)
    }

    private fun formatDistance(frame: TelemetryFrame, unit: SpeedUnit): String {
        val d = if (unit == SpeedUnit.IMPERIAL_MPH) frame.distanceMiles else frame.distanceKm
        return String.format(Locale.US, "%.2f", d)
    }

    private fun formatElev(elevM: Double, unit: SpeedUnit): String {
        val v = if (unit == SpeedUnit.IMPERIAL_MPH) elevM * 3.28084 else elevM
        return String.format(Locale.US, "%d", v.roundToInt())
    }

    private fun formatGrade(gradePct: Double): String {
        val rounded = (gradePct * 10.0).roundToInt() / 10.0
        val sign = if (rounded > 0.05) "+" else ""
        return String.format(Locale.US, "%s%.1f%%", sign, rounded)
    }

    private fun gradeColor(gradePct: Double): Int = when {
        gradePct >= 8.0 -> Color.parseColor("#FF453A")   // Steep climb red
        gradePct >= 4.0 -> Color.parseColor("#FF9F0A")   // Climb orange
        gradePct <= -4.0 -> Color.parseColor("#30D158")  // Fast descent green
        else -> Color.WHITE
    }

    private fun formatElapsed(sec: Double): String {
        val total = max(0, sec.toInt())
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    private fun formatClock(epochMs: Long): String {
        return if (epochMs > 1_000_000_000_000L) clockFormat.format(Date(epochMs)) else "--:--"
    }

    private fun cardinalFromDeg(deg: Double): String {
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((deg % 360.0) + 360.0) % 360.0 / 45.0).roundToInt() % 8
        return dirs[idx]
    }
}
