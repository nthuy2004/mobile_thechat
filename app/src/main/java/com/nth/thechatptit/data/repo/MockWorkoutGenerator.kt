package com.nth.thechatptit.data.repo

import android.content.Context
import androidx.room.withTransaction
import com.nth.thechatptit.data.local.AppDatabase
import com.nth.thechatptit.data.local.PostEntity
import com.nth.thechatptit.data.local.TrackPointEntity
import com.nth.thechatptit.data.local.WorkoutEntity
import com.nth.thechatptit.data.local.WorkoutSegmentEntity
import com.nth.thechatptit.data.model.SyncStatus
import com.nth.thechatptit.data.model.WorkoutStatus
import com.nth.thechatptit.data.model.WorkoutType
import com.nth.thechatptit.data.model.WorkoutVisibility
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Singleton
class MockWorkoutGenerator @Inject constructor(
    private val database: AppDatabase,
    private val routeImageGenerator: RouteImageGenerator
) {
    private data class MockSpec(
        val id: String,
        val title: String,
        val caption: String,
        val type: WorkoutType,
        val daysBack: Int,
        val hourOfDay: Int,
        val distanceMeters: Double,
        val activeDurationMillis: Long,
        val pausedDurationMillis: Long,
        val centerLat: Double,
        val centerLng: Double,
        val radiusLat: Double,
        val radiusLng: Double,
        val segmentsCount: Int
    )

    suspend fun seedWeeklyDemoData(context: Context, userId: String?): Int = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val weekStart = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val specs = listOf(
            MockSpec(
                id = "mock-workout-westlake-cycle",
                title = "Đạp xe vòng Hồ Tây",
                caption = "Gió mát sáng cuối tuần, giữ nhịp đạp đều quanh Hồ Tây.",
                type = WorkoutType.CYCLING,
                daysBack = 0,
                hourOfDay = 6,
                distanceMeters = 24_620.0,
                activeDurationMillis = 68L * 60_000L + 15_000L,
                pausedDurationMillis = 4L * 60_000L,
                centerLat = 21.0575,
                centerLng = 105.8225,
                radiusLat = 0.017,
                radiusLng = 0.019,
                segmentsCount = 2
            ),
            MockSpec(
                id = "mock-workout-vanquan-run",
                title = "Chạy bộ chiều hồ Văn Quán",
                caption = "Chạy nhịp độ trung bình, tăng tốc ở 2km cuối.",
                type = WorkoutType.RUNNING,
                daysBack = 1,
                hourOfDay = 17,
                distanceMeters = 8_240.0,
                activeDurationMillis = 44L * 60_000L + 30_000L,
                pausedDurationMillis = 2L * 60_000L,
                centerLat = 20.9742,
                centerLng = 105.7885,
                radiusLat = 0.0065,
                radiusLng = 0.0085,
                segmentsCount = 2
            ),
            MockSpec(
                id = "mock-workout-thongnhat-run",
                title = "Chạy bộ sáng Công viên Thống Nhất",
                caption = "Khởi động nhẹ nhàng đầu tuần, cảm giác chân rất tốt.",
                type = WorkoutType.RUNNING,
                daysBack = 2,
                hourOfDay = 6,
                distanceMeters = 6_450.0,
                activeDurationMillis = 35L * 60_000L + 10_000L,
                pausedDurationMillis = 60_000L,
                centerLat = 21.0145,
                centerLng = 105.8455,
                radiusLat = 0.0055,
                radiusLng = 0.0065,
                segmentsCount = 1
            ),
            MockSpec(
                id = "mock-workout-nhattan-cycle",
                title = "Đạp xe tốc độ cầu Nhật Tân",
                caption = "Đổ dốc cầu Nhật Tân cực đã, thử sức gió ngược.",
                type = WorkoutType.CYCLING,
                daysBack = 3,
                hourOfDay = 7,
                distanceMeters = 18_540.0,
                activeDurationMillis = 51L * 60_000L + 40_000L,
                pausedDurationMillis = 3L * 60_000L,
                centerLat = 21.0890,
                centerLng = 105.8210,
                radiusLat = 0.014,
                radiusLng = 0.012,
                segmentsCount = 1
            )
        )

        val workouts = mutableListOf<WorkoutEntity>()
        val segments = mutableListOf<WorkoutSegmentEntity>()
        val allPoints = mutableListOf<TrackPointEntity>()
        val posts = mutableListOf<PostEntity>()

        specs.forEach { spec ->
            val targetTime = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -spec.daysBack)
                set(Calendar.HOUR_OF_DAY, spec.hourOfDay)
                set(Calendar.MINUTE, 15)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis.coerceAtLeast(weekStart + 3_600_000L).coerceAtMost(now - spec.activeDurationMillis - 60_000L)

            val finishTime = targetTime + spec.activeDurationMillis + spec.pausedDurationMillis
            workouts.add(
                WorkoutEntity(
                    id = spec.id,
                    ownerUserId = userId,
                    type = spec.type.name,
                    status = WorkoutStatus.COMPLETED.name,
                    title = spec.title,
                    startedAtEpochMillis = targetTime,
                    finishedAtEpochMillis = finishTime,
                    activeDurationMillis = spec.activeDurationMillis,
                    pausedDurationMillis = spec.pausedDurationMillis,
                    activeStartedAtEpochMillis = null,
                    pauseStartedAtEpochMillis = null,
                    distanceMeters = spec.distanceMeters,
                    visibility = WorkoutVisibility.PUBLIC.name,
                    syncStatus = SyncStatus.LOCAL_ONLY.name,
                    updatedAtEpochMillis = finishTime
                )
            )

            val totalPointCount = 90
            val segDuration = spec.activeDurationMillis / spec.segmentsCount
            val segDistance = spec.distanceMeters / spec.segmentsCount
            val segIds = (0 until spec.segmentsCount).map { idx -> "${spec.id}-seg-$idx" }

            segIds.forEachIndexed { idx, segId ->
                val segStart = targetTime + idx * (segDuration + spec.pausedDurationMillis / spec.segmentsCount)
                segments.add(
                    WorkoutSegmentEntity(
                        id = segId,
                        workoutId = spec.id,
                        sequence = idx,
                        startedAtEpochMillis = segStart,
                        finishedAtEpochMillis = segStart + segDuration,
                        durationMillis = segDuration,
                        distanceMeters = segDistance
                    )
                )
            }

            val routeLatLngs = mutableListOf<Pair<Double, Double>>()
            val speedMps = (spec.distanceMeters / (spec.activeDurationMillis / 1000.0)).toFloat()
            for (i in 0 until totalPointCount) {
                val fraction = i.toDouble() / (totalPointCount - 1).toDouble()
                val angle = fraction * 2.0 * PI * 0.96
                val wobble = 1.0 + 0.14 * sin(angle * 3.0) + 0.08 * cos(angle * 5.0)
                val lat = spec.centerLat + spec.radiusLat * sin(angle) * wobble
                val lng = spec.centerLng + spec.radiusLng * cos(angle) * wobble
                val altitude = 15.0 + 18.0 * (1.0 - cos(angle * 2.0)) + 4.0 * sin(angle * 6.0)
                val segIndex = ((i * spec.segmentsCount) / totalPointCount).coerceIn(0, spec.segmentsCount - 1)
                val capturedAt = targetTime + (fraction * spec.activeDurationMillis).toLong()

                routeLatLngs.add(lat to lng)
                allPoints.add(
                    TrackPointEntity(
                        workoutId = spec.id,
                        segmentId = segIds[segIndex],
                        sequence = i.toLong(),
                        latitude = lat,
                        longitude = lng,
                        altitudeMeters = altitude,
                        accuracyMeters = 6.5f,
                        speedMetersPerSecond = speedMps,
                        capturedAtEpochMillis = capturedAt
                    )
                )
            }

            val previewPath = routeImageGenerator.generate(context, routeLatLngs)
            posts.add(
                PostEntity(
                    id = "mock-post-${spec.id}",
                    ownerUserId = userId,
                    workoutId = spec.id,
                    caption = spec.caption,
                    imageUrl = previewPath,
                    visibility = WorkoutVisibility.PUBLIC.name,
                    syncStatus = SyncStatus.LOCAL_ONLY.name,
                    createdAtEpochMillis = finishTime,
                    updatedAtEpochMillis = finishTime
                )
            )
        }

        database.withTransaction {
            specs.forEach { spec ->
                database.postDao().deleteForWorkout(spec.id)
                database.trackPointDao().deleteForWorkout(spec.id)
                database.workoutSegmentDao().deleteForWorkout(spec.id)
                database.workoutDao().deleteById(spec.id)
            }
            workouts.forEach { database.workoutDao().upsert(it) }
            segments.forEach { database.workoutSegmentDao().upsert(it) }
            database.trackPointDao().insertAll(allPoints)
            posts.forEach { database.postDao().upsert(it) }
        }

        specs.size
    }

    suspend fun clearDemoData() = withContext(Dispatchers.IO) {
        val mockIds = listOf(
            "mock-workout-westlake-cycle",
            "mock-workout-vanquan-run",
            "mock-workout-thongnhat-run",
            "mock-workout-nhattan-cycle"
        )
        database.withTransaction {
            mockIds.forEach { id ->
                database.postDao().deleteForWorkout(id)
                database.trackPointDao().deleteForWorkout(id)
                database.workoutSegmentDao().deleteForWorkout(id)
                database.workoutDao().deleteById(id)
            }
        }
    }
}
