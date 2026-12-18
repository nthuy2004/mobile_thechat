package com.nth.thechatptit.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import com.nth.thechatptit.data.model.DistanceUnit
import com.nth.thechatptit.data.model.TrackPoint
import com.nth.thechatptit.data.model.Workout
import com.nth.thechatptit.data.model.WorkoutType
import com.nth.thechatptit.ui.common.formatDistance
import com.nth.thechatptit.ui.common.formatPace
import com.nth.thechatptit.ui.common.formatSpeed
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.roundToInt

enum class RouteOverlayLayout {
    TOP_SPLIT,
    BOTTOM_BAR,
    ROUTE_ONLY
}

enum class RouteOverlayTheme {
    WHITE,
    ORANGE
}

@Singleton
class RouteImageGenerator @Inject constructor() {

    private companion object {
        const val IMAGE_BACKGROUND = 0xFF111111.toInt()
        const val ROUTE_GLOW = 0x46FC4C02
        const val ROUTE_LINE = 0xFFFC4C02.toInt()
        const val START_POINT = 0xFFF5F5F5.toInt()
        const val END_POINT = 0xFF35D07F.toInt()
        const val MAX_OVERLAY_DIMENSION = 1600
    }

    fun generate(
        context: Context,
        points: List<Pair<Double, Double>>
    ): String? {
        if (points.size < 2) return null

        val width = 1080
        val height = 720
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(IMAGE_BACKGROUND)

        val latitudes = points.map { it.first }
        val longitudes = points.map { it.second }
        val minLat = latitudes.min()
        val maxLat = latitudes.max()
        val minLng = longitudes.min()
        val maxLng = longitudes.max()
        val latRange = ((maxLat - minLat).coerceAtLeast(0.00001)).toFloat()
        val lngRange = ((maxLng - minLng).coerceAtLeast(0.00001)).toFloat()
        val availableWidth = width - 96f
        val availableHeight = height - 96f
        val latScale = availableHeight / latRange
        val lngScale = availableWidth / lngRange
        val scale = minOf(latScale, lngScale)
        val offsetX = (availableWidth - lngRange * scale) / 2f
        val offsetY = (availableHeight - latRange * scale) / 2f

        val path = Path()
        points.forEachIndexed { index, point ->
            val x = 48f + offsetX + ((point.second - minLng).toFloat() / lngRange) * lngRange * scale
            val y = height - 48f - offsetY - ((point.first - minLat).toFloat() / latRange) * latRange * scale
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ROUTE_GLOW
            style = Paint.Style.STROKE
            strokeWidth = 20f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, glowPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ROUTE_LINE
            style = Paint.Style.STROKE
            strokeWidth = 8f
            strokeCap = Paint.Cap.BUTT
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, linePaint)

        val startPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = START_POINT }
        val endPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = END_POINT }
        val first = points.first()
        val last = points.last()
        val firstX = 48f + offsetX + ((first.second - minLng).toFloat() / lngRange) * lngRange * scale
        val firstY = height - 48f - offsetY - ((first.first - minLat).toFloat() / latRange) * latRange * scale
        val lastX = 48f + offsetX + ((last.second - minLng).toFloat() / lngRange) * lngRange * scale
        val lastY = height - 48f - offsetY - ((last.first - minLat).toFloat() / latRange) * latRange * scale
        canvas.drawCircle(firstX, firstY, 10f, startPaint)
        canvas.drawCircle(lastX, lastY, 10f, endPaint)

        val file = File(context.filesDir, "routes/${UUID.randomUUID()}.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
        bitmap.recycle()

        return file.absolutePath
    }

    fun generatePhotoOverlay(
        context: Context,
        backgroundImagePath: String,
        route: List<TrackPoint>,
        workout: Workout,
        distanceUnit: DistanceUnit,
        locationLabel: String,
        layout: RouteOverlayLayout = RouteOverlayLayout.TOP_SPLIT,
        theme: RouteOverlayTheme = RouteOverlayTheme.WHITE
    ): String? {
        val baseBitmap = decodeNormalizedBitmap(backgroundImagePath) ?: return null
        val mutable = baseBitmap.copy(Bitmap.Config.ARGB_8888, true)
        baseBitmap.recycle()

        val canvas = Canvas(mutable)
        val width = mutable.width.toFloat()
        val height = mutable.height.toFloat()
        val unit = minOf(width, height)

        val lineColor = when (theme) {
            RouteOverlayTheme.WHITE -> Color.WHITE
            RouteOverlayTheme.ORANGE -> ROUTE_LINE
        }
        val glowColor = when (theme) {
            RouteOverlayTheme.WHITE -> 0x55000000
            RouteOverlayTheme.ORANGE -> 0x66FC4C02
        }

        val elevationGain = computeElevationGain(route)
        val calories = estimateCalories(workout)
        val distanceText = formatDistance(workout.distanceMeters, distanceUnit)
        val timeText = formatOverlayDuration(workout.activeDurationMillis)
        val paceOrSpeedLabel = if (workout.type == WorkoutType.CYCLING) "Avg Speed" else "Avg Pace"
        val paceOrSpeedText = if (workout.type == WorkoutType.CYCLING) {
            formatSpeed(workout.averageSpeedMetersPerSecond, distanceUnit)
        } else {
            formatPace(workout.averagePaceMillisPerKilometer, distanceUnit)
        }

        when (layout) {
            RouteOverlayLayout.TOP_SPLIT -> {
                drawGradientScrim(
                    canvas = canvas,
                    rect = RectF(0f, 0f, width, height * 0.62f),
                    startColor = 0x8C000000.toInt(),
                    endColor = Color.TRANSPARENT
                )
                val padX = width * 0.06f
                val topY = height * 0.14f
                val blockHeight = height * 0.38f

                val metrics = listOf(
                    "Distance" to distanceText,
                    "Elevation Gain" to "${elevationGain.roundToInt()} m",
                    "Moving Time" to timeText,
                    paceOrSpeedLabel to paceOrSpeedText,
                    "Calories" to "${calories.roundToInt()} Cal",
                    "Activity" to if (workout.type == WorkoutType.CYCLING) "Cycling" else "Running"
                )
                drawMetricsGrid(
                    canvas = canvas,
                    metrics = metrics,
                    left = padX,
                    top = topY,
                    colWidth = width * 0.24f,
                    rowHeight = blockHeight / 3.1f,
                    unit = unit
                )

                val routeRect = RectF(
                    width * 0.50f,
                    topY,
                    width - padX,
                    topY + blockHeight
                )
                drawRouteInRect(canvas, route, routeRect, lineColor, glowColor, unit, locationLabel)
            }

            RouteOverlayLayout.BOTTOM_BAR -> {
                drawGradientScrim(
                    canvas = canvas,
                    rect = RectF(0f, height * 0.56f, width, height),
                    startColor = Color.TRANSPARENT,
                    endColor = 0xB8000000.toInt()
                )
                val padX = width * 0.06f
                val routeRect = RectF(
                    width * 0.56f,
                    height * 0.62f,
                    width - padX,
                    height * 0.92f
                )
                drawRouteInRect(canvas, route, routeRect, lineColor, glowColor, unit, locationLabel)

                val metrics = listOf(
                    "Distance" to distanceText,
                    "Moving Time" to timeText,
                    paceOrSpeedLabel to paceOrSpeedText,
                    "Elevation" to "${elevationGain.roundToInt()} m"
                )
                drawMetricsGrid(
                    canvas = canvas,
                    metrics = metrics,
                    left = padX,
                    top = height * 0.66f,
                    colWidth = width * 0.24f,
                    rowHeight = height * 0.13f,
                    unit = unit
                )
            }

            RouteOverlayLayout.ROUTE_ONLY -> {
                drawGradientScrim(
                    canvas = canvas,
                    rect = RectF(0f, 0f, width, height * 0.55f),
                    startColor = 0x66000000,
                    endColor = Color.TRANSPARENT
                )
                val routeRect = RectF(
                    width * 0.14f,
                    height * 0.12f,
                    width * 0.86f,
                    height * 0.48f
                )
                drawRouteInRect(canvas, route, routeRect, lineColor, glowColor, unit, locationLabel)
            }
        }

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFFFFFF.toInt()
            textSize = (unit * 0.024f).coerceIn(18f, 32f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(4f, 0f, 2f, 0xAA000000.toInt())
        }
        canvas.drawText("KAIWALKER", width * 0.06f, height * 0.96f, brandPaint)

        val file = File(context.filesDir, "posts/overlay_${UUID.randomUUID()}.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { output ->
            mutable.compress(Bitmap.CompressFormat.PNG, 95, output)
        }
        mutable.recycle()
        return file.absolutePath
    }

    private fun drawGradientScrim(
        canvas: Canvas,
        rect: RectF,
        startColor: Int,
        endColor: Int
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                rect.top,
                0f,
                rect.bottom,
                startColor,
                endColor,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, paint)
    }

    private fun drawMetricsGrid(
        canvas: Canvas,
        metrics: List<Pair<String, String>>,
        left: Float,
        top: Float,
        colWidth: Float,
        rowHeight: Float,
        unit: Float
    ) {
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xD9F0F0F0.toInt()
            textSize = (unit * 0.024f).coerceIn(16f, 30f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            setShadowLayer(4f, 0f, 2f, 0xCC000000.toInt())
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (unit * 0.038f).coerceIn(24f, 48f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, 0xCC000000.toInt())
        }

        metrics.forEachIndexed { index, (label, value) ->
            val col = index % 2
            val row = index / 2
            val x = left + col * colWidth
            val y = top + row * rowHeight
            canvas.drawText(label, x, y + labelPaint.textSize, labelPaint)
            canvas.drawText(value, x, y + labelPaint.textSize + valuePaint.textSize * 1.18f, valuePaint)
        }
    }

    private fun drawRouteInRect(
        canvas: Canvas,
        route: List<TrackPoint>,
        rect: RectF,
        lineColor: Int,
        glowColor: Int,
        unit: Float,
        locationLabel: String
    ) {
        if (route.size < 2) return

        val midLatRad = Math.toRadians((route.minOf { it.latitude } + route.maxOf { it.latitude }) / 2.0)
        val lngCorrection = cos(midLatRad).coerceAtLeast(0.2)

        val projected = route.map { point ->
            point.segmentId to (point.longitude * lngCorrection to point.latitude)
        }
        val minX = projected.minOf { it.second.first }
        val maxX = projected.maxOf { it.second.first }
        val minY = projected.minOf { it.second.second }
        val maxY = projected.maxOf { it.second.second }

        val rangeX = (maxX - minX).coerceAtLeast(0.00001)
        val rangeY = (maxY - minY).coerceAtLeast(0.00001)

        val inset = unit * 0.025f
        val availW = (rect.width() - inset * 2f).coerceAtLeast(10f)
        val availH = (rect.height() - inset * 2f).coerceAtLeast(10f)
        val scale = minOf(availW / rangeX.toFloat(), availH / rangeY.toFloat())
        val offsetX = rect.left + inset + (availW - rangeX.toFloat() * scale) / 2f
        val offsetY = rect.top + inset + (availH - rangeY.toFloat() * scale) / 2f

        fun mapPoint(px: Double, py: Double): Pair<Float, Float> {
            val sx = offsetX + ((px - minX).toFloat() * scale)
            val sy = rect.bottom - inset - (offsetY - rect.top - inset) - ((py - minY).toFloat() * scale)
            return sx to sy
        }

        val paths = mutableListOf<Path>()
        var currentSegmentId: String? = null
        var currentPath: Path? = null

        projected.forEach { (segmentId, coords) ->
            val (sx, sy) = mapPoint(coords.first, coords.second)
            if (segmentId != currentSegmentId || currentPath == null) {
                currentSegmentId = segmentId
                currentPath = Path().apply { moveTo(sx, sy) }
                paths.add(currentPath!!)
            } else {
                currentPath!!.lineTo(sx, sy)
            }
        }

        val strokeWidth = (unit * 0.0085f).coerceIn(5f, 12f)
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = glowColor
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth * 2.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lineColor
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            setShadowLayer(6f, 0f, 2f, 0x99000000.toInt())
        }

        paths.forEach { path ->
            canvas.drawPath(path, glowPaint)
            canvas.drawPath(path, linePaint)
        }

        val firstCoords = projected.first().second
        val lastCoords = projected.last().second
        val (firstX, firstY) = mapPoint(firstCoords.first, firstCoords.second)
        val (lastX, lastY) = mapPoint(lastCoords.first, lastCoords.second)
        val dotRadius = (unit * 0.009f).coerceIn(5f, 11f)
        canvas.drawCircle(firstX, firstY, dotRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = START_POINT })
        canvas.drawCircle(lastX, lastY, dotRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = END_POINT })

        val cleanLocation = locationLabel.substringBefore(",").trim()
        if (cleanLocation.isNotEmpty()) {
            val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xE6FFFFFF.toInt()
                textSize = (unit * 0.022f).coerceIn(14f, 26f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                setShadowLayer(4f, 0f, 2f, 0xCC000000.toInt())
            }
            canvas.drawText(cleanLocation, firstX - dotRadius, (firstY - dotRadius * 1.8f).coerceAtLeast(rect.top), tagPaint)
        }
    }

    private fun decodeNormalizedBitmap(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > MAX_OVERLAY_DIMENSION) {
            sampleSize *= 2
        }
        val decoded = BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply { inSampleSize = sampleSize }
        ) ?: return null

        val oriented = try {
            val orientation = ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val rotation = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (rotation == 0f) decoded else {
                Bitmap.createBitmap(
                    decoded,
                    0,
                    0,
                    decoded.width,
                    decoded.height,
                    Matrix().apply { postRotate(rotation) },
                    true
                ).also { decoded.recycle() }
            }
        } catch (_: Exception) {
            decoded
        }

        val scale = minOf(1f, MAX_OVERLAY_DIMENSION.toFloat() / maxOf(oriented.width, oriented.height))
        if (scale >= 1f) return oriented
        return Bitmap.createScaledBitmap(
            oriented,
            (oriented.width * scale).toInt().coerceAtLeast(1),
            (oriented.height * scale).toInt().coerceAtLeast(1),
            true
        ).also { oriented.recycle() }
    }

    fun computeElevationGain(route: List<TrackPoint>): Double {
        var gain = 0.0
        var lastAlt: Double? = null
        route.forEach { point ->
            val alt = point.altitudeMeters ?: return@forEach
            val prev = lastAlt
            if (prev != null) {
                val delta = alt - prev
                if (delta >= 2.0) {
                    gain += delta
                    lastAlt = alt
                } else if (delta <= -2.0) {
                    lastAlt = alt
                }
            } else {
                lastAlt = alt
            }
        }
        return gain
    }

    fun estimateCalories(workout: Workout): Double {
        val hours = workout.activeDurationMillis / 3_600_000.0
        val weightKg = 65.0
        val met = if (workout.type == WorkoutType.CYCLING) 7.5 else 9.8
        val byTime = met * weightKg * hours
        val distanceKm = workout.distanceMeters / 1_000.0
        val byDistance = if (workout.type == WorkoutType.CYCLING) distanceKm * 30.0 else distanceKm * 65.0
        return maxOf(byTime, byDistance)
    }

    private fun formatOverlayDuration(milliseconds: Long): String {
        val totalSeconds = milliseconds / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
