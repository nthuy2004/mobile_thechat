package com.nth.thechatptit.data.ai

import android.content.Context
import com.nth.thechatptit.data.model.DailyWorkoutStatistics
import com.nth.thechatptit.data.model.DistanceUnit
import com.nth.thechatptit.data.model.Goal
import com.nth.thechatptit.data.model.GoalMetric
import com.nth.thechatptit.data.model.GoalProgress
import com.nth.thechatptit.data.model.GoalReminder
import com.nth.thechatptit.data.model.TrackPoint
import com.nth.thechatptit.data.model.Workout
import com.nth.thechatptit.data.model.WorkoutSegment
import com.nth.thechatptit.data.model.WorkoutStatistics
import com.nth.thechatptit.data.model.WorkoutType
import com.nth.thechatptit.data.repo.RouteImageGenerator
import com.nth.thechatptit.ui.common.formatDistance
import com.nth.thechatptit.ui.common.formatPace
import com.nth.thechatptit.ui.common.formatSpeed
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

data class WorkoutAiAnalysis(
    val headline: String,
    val summary: String,
    val pacingNote: String,
    val recoveryTip: String,
    val nextSuggestion: String,
    val generatedAtMillis: Long
)

data class WeeklyAiDigest(
    val headline: String,
    val summary: String,
    val highlight: String,
    val actionTip: String,
    val generatedAtMillis: Long
)

data class AiGoalDraft(
    val title: String,
    val metric: GoalMetric,
    val targetValue: Double,
    val reminder: GoalReminder?,
    val explanation: String
)

@Singleton
class AiCoachRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val client: DeepSeekAiClient,
    private val routeImageGenerator: RouteImageGenerator
) {
    private val prefs = context.getSharedPreferences("kaiwalker_ai_cache", Context.MODE_PRIVATE)

    val isConfigured: Boolean
        get() = client.isConfigured

    fun getCachedWorkoutAnalysis(workoutId: String): WorkoutAiAnalysis? {
        val raw = prefs.getString("workout_$workoutId", null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            WorkoutAiAnalysis(
                headline = json.optString("headline"),
                summary = json.optString("summary"),
                pacingNote = json.optString("pacingNote"),
                recoveryTip = json.optString("recoveryTip"),
                nextSuggestion = json.optString("nextSuggestion"),
                generatedAtMillis = json.optLong("generatedAtMillis")
            )
        }.getOrNull()
    }

    suspend fun analyzeWorkout(
        workout: Workout,
        route: List<TrackPoint>,
        segments: List<WorkoutSegment>,
        recentStats: WorkoutStatistics?,
        distanceUnit: DistanceUnit,
        forceRefresh: Boolean = false
    ): WorkoutAiAnalysis {
        if (!forceRefresh) {
            getCachedWorkoutAnalysis(workout.id)?.let { return it }
        }

        val elevationGain = routeImageGenerator.computeElevationGain(route).roundToInt()
        val calories = routeImageGenerator.estimateCalories(workout).roundToInt()
        val activityLabel = if (workout.type == WorkoutType.CYCLING) "Đạp xe" else "Chạy bộ"
        val paceOrSpeed = if (workout.type == WorkoutType.CYCLING) {
            formatSpeed(workout.averageSpeedMetersPerSecond, distanceUnit)
        } else {
            formatPace(workout.averagePaceMillisPerKilometer, distanceUnit)
        }
        val segmentInfo = if (segments.isEmpty()) {
            "1 đoạn liên tục"
        } else {
            segments.joinToString("; ") { seg ->
                "Đoạn ${seg.sequence + 1}: ${formatDistance(seg.distanceMeters, distanceUnit)} trong ${seg.durationMillis / 1000}s"
            }
        }
        val weeklyContext = if (recentStats != null && recentStats.workoutCount > 0) {
            "7 ngày gần nhất: ${recentStats.workoutCount} buổi, tổng ${formatDistance(recentStats.totalDistanceMeters, distanceUnit)}, tổng thời gian ${recentStats.totalActiveDurationMillis / 60_000} phút."
        } else {
            "Chưa có nhiều dữ liệu lịch sử 7 ngày gần nhất."
        }

        val systemPrompt = """
            Bạn là huấn luyện viên thể thao AI của ứng dụng KaiWalker.
            Hãy phân tích buổi tập bằng tiếng Việt tự nhiên, ngắn gọn, tích cực và mang tính chuyên môn.
            BẮT BUỘC trả về đúng 1 JSON object hợp lệ (không thêm markdown) với các khóa:
            {
              "headline": "Tiêu đề ngắn 6-10 từ đánh giá buổi tập",
              "summary": "2 câu nhận xét tổng quan và so sánh với phong độ gần đây",
              "pacingNote": "1-2 câu nhận xét về nhịp độ, độ đều và các chặng nghỉ",
              "recoveryTip": "1 câu gợi ý phục hồi (giãn cơ, bù nước, nghỉ ngơi)",
              "nextSuggestion": "1 câu đề xuất cụ thể cho buổi tập tiếp theo"
            }
        """.trimIndent()

        val userPrompt = """
            Dữ liệu buổi tập:
            - Bộ môn: $activityLabel
            - Tiêu đề: ${workout.title ?: activityLabel}
            - Quãng đường: ${formatDistance(workout.distanceMeters, distanceUnit)}
            - Thời gian vận động: ${formatDurationText(workout.activeDurationMillis)}
            - Thời gian tạm dừng: ${formatDurationText(workout.pausedDurationMillis)}
            - Tốc độ/Pace TB: $paceOrSpeed
            - Độ cao tăng thêm: ${elevationGain}m
            - Calo ước tính: ${calories} kcal
            - Chi tiết các đoạn: $segmentInfo
            - Bối cảnh gần đây: $weeklyContext
        """.trimIndent()

        val raw = client.chat(systemPrompt, userPrompt, temperature = 0.5, maxTokens = 650)
        val json = client.extractJsonObject(raw)
        val now = System.currentTimeMillis()
        val analysis = WorkoutAiAnalysis(
            headline = json.optString("headline", "Đánh giá buổi tập"),
            summary = json.optString("summary", raw.take(300)),
            pacingNote = json.optString("pacingNote", ""),
            recoveryTip = json.optString("recoveryTip", ""),
            nextSuggestion = json.optString("nextSuggestion", ""),
            generatedAtMillis = now
        )

        prefs.edit().putString(
            "workout_${workout.id}",
            JSONObject()
                .put("headline", analysis.headline)
                .put("summary", analysis.summary)
                .put("pacingNote", analysis.pacingNote)
                .put("recoveryTip", analysis.recoveryTip)
                .put("nextSuggestion", analysis.nextSuggestion)
                .put("generatedAtMillis", analysis.generatedAtMillis)
                .toString()
        ).apply()

        return analysis
    }

    fun getCachedWeeklyDigest(cacheKey: String): WeeklyAiDigest? {
        val raw = prefs.getString("weekly_$cacheKey", null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            WeeklyAiDigest(
                headline = json.optString("headline"),
                summary = json.optString("summary"),
                highlight = json.optString("highlight"),
                actionTip = json.optString("actionTip"),
                generatedAtMillis = json.optLong("generatedAtMillis")
            )
        }.getOrNull()
    }

    suspend fun generateWeeklyDigest(
        cacheKey: String,
        weeklyStats: WorkoutStatistics?,
        dailyStats: List<DailyWorkoutStatistics>,
        goals: List<Goal>,
        goalProgress: Map<String, GoalProgress>,
        distanceUnit: DistanceUnit,
        forceRefresh: Boolean = false
    ): WeeklyAiDigest {
        if (!forceRefresh) {
            getCachedWeeklyDigest(cacheKey)?.let { return it }
        }

        val totalDist = formatDistance(weeklyStats?.totalDistanceMeters ?: 0.0, distanceUnit)
        val totalTime = formatDurationText(weeklyStats?.totalActiveDurationMillis ?: 0L)
        val count = weeklyStats?.workoutCount ?: 0
        val dailySummary = dailyStats.joinToString(", ") { day ->
            "Thứ ${day.dayOfWeek}: ${formatDistance(day.distanceMeters, distanceUnit)} (${day.workoutCount} buổi)"
        }
        val goalSummary = if (goals.isEmpty()) {
            "Chưa đặt mục tiêu tuần."
        } else {
            goals.joinToString("; ") { goal ->
                val pct = goalProgress[goal.id]?.percentage?.toInt() ?: 0
                "${goal.title} ($pct%)"
            }
        }

        val systemPrompt = """
            Bạn là trợ lý tổng kết tuần của ứng dụng thể thao KaiWalker.
            Hãy viết bản tổng kết tuần bằng tiếng Việt thật súc tích, khích lệ người dùng.
            BẮT BUỘC trả về đúng 1 JSON object hợp lệ (không markdown):
            {
              "headline": "Tiêu đề ngắn 5-9 từ cho tuần này",
              "summary": "2 câu tóm tắt thành tích và độ đều đặn trong tuần",
              "highlight": "1 câu nêu điểm sáng nhất (ngày tốt nhất hoặc mục tiêu nổi bật)",
              "actionTip": "1 câu lời khuyên hành động ngay cho những ngày tới"
            }
        """.trimIndent()

        val userPrompt = """
            Tổng quan tuần hiện tại:
            - Số buổi tập: $count buổi
            - Tổng quãng đường: $totalDist
            - Tổng thời gian vận động: $totalTime
            - Phân bố từng ngày: $dailySummary
            - Mục tiêu đang theo dõi: $goalSummary
        """.trimIndent()

        val raw = client.chat(systemPrompt, userPrompt, temperature = 0.5, maxTokens = 550)
        val json = client.extractJsonObject(raw)
        val now = System.currentTimeMillis()
        val digest = WeeklyAiDigest(
            headline = json.optString("headline", "Tổng kết tuần cùng AI"),
            summary = json.optString("summary", raw.take(260)),
            highlight = json.optString("highlight", ""),
            actionTip = json.optString("actionTip", ""),
            generatedAtMillis = now
        )

        prefs.edit().putString(
            "weekly_$cacheKey",
            JSONObject()
                .put("headline", digest.headline)
                .put("summary", digest.summary)
                .put("highlight", digest.highlight)
                .put("actionTip", digest.actionTip)
                .put("generatedAtMillis", digest.generatedAtMillis)
                .toString()
        ).apply()

        return digest
    }

    suspend fun planGoalFromPrompt(
        prompt: String,
        distanceUnit: DistanceUnit
    ): AiGoalDraft {
        val unitName = if (distanceUnit == DistanceUnit.KILOMETERS) "km" else "dặm (mile)"
        val systemPrompt = """
            Bạn là AI lập kế hoạch mục tiêu thể thao cho ứng dụng KaiWalker.
            Người dùng sẽ mô tả mục tiêu bằng tiếng Việt tự nhiên.
            Hãy chuyển thành 1 mục tiêu tuần (WEEKLY) theo đúng JSON object (không thêm markdown):
            {
              "title": "Tên mục tiêu ngắn gọn dưới 35 ký tự",
              "metric": "DISTANCE" hoặc "ACTIVE_DURATION" hoặc "WORKOUT_COUNT",
              "targetValue": số thực theo đơn vị gốc (nếu DISTANCE thì tính bằng MÉT, ví dụ 15km = 15000; nếu ACTIVE_DURATION thì tính bằng MILLISECOND, ví dụ 120 phút = 7200000; nếu WORKOUT_COUNT thì là số buổi, ví dụ 4),
              "reminderEnabled": true hoặc false,
              "reminderHour": số nguyên 0..23 (mặc định 18 nếu người dùng không nêu giờ),
              "reminderMinute": số nguyên 0..59 (mặc định 0),
              "daysOfWeek": mảng các số nguyên từ 1 (Thứ 2) đến 7 (Chủ nhật), ví dụ [1, 3, 5] cho T2/T4/T6,
              "explanation": "1 câu ngắn giải thích kế hoạch đã tạo"
            }
            Đơn vị hiển thị của người dùng là $unitName. Luôn trả về giá trị hợp lệ và dương.
        """.trimIndent()

        val raw = client.chat(systemPrompt, prompt.trim(), temperature = 0.2, maxTokens = 450)
        val json = client.extractJsonObject(raw)

        val metric = runCatching { GoalMetric.valueOf(json.optString("metric", "DISTANCE")) }
            .getOrDefault(GoalMetric.DISTANCE)
        val rawTarget = json.optDouble("targetValue", 0.0)
        val targetValue = when (metric) {
            GoalMetric.DISTANCE -> if (rawTarget > 0.0) rawTarget else 10_000.0
            GoalMetric.ACTIVE_DURATION -> if (rawTarget > 0.0) rawTarget else 120 * 60_000.0
            GoalMetric.WORKOUT_COUNT -> if (rawTarget >= 1.0) rawTarget.roundToInt().toDouble() else 3.0
        }
        val title = json.optString("title").trim().ifBlank { "Mục tiêu tuần AI" }
        val explanation = json.optString("explanation").trim()
        val reminderEnabled = json.optBoolean("reminderEnabled", false)
        val reminder = if (reminderEnabled) {
            val hour = json.optInt("reminderHour", 18).coerceIn(0, 23)
            val minute = json.optInt("reminderMinute", 0).coerceIn(0, 59)
            val daysArray = json.optJSONArray("daysOfWeek")
            var mask = 0
            if (daysArray != null) {
                for (i in 0 until daysArray.length()) {
                    val isoDay = daysArray.optInt(i, -1)
                    if (isoDay in 1..7) {
                        mask = mask or (1 shl (isoDay - 1))
                    }
                }
            }
            if (mask == 0) mask = 0b0010101
            GoalReminder(
                minutesOfDay = hour * 60 + minute,
                timeZoneId = TimeZone.getDefault().id,
                daysOfWeekMask = mask
            )
        } else null

        return AiGoalDraft(
            title = title,
            metric = metric,
            targetValue = targetValue,
            reminder = reminder,
            explanation = explanation
        )
    }

    private fun formatDurationText(millis: Long): String {
        val totalMinutes = millis / 60_000
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) String.format(Locale.US, "%dh %02dp", hours, minutes) else "${minutes} phút"
    }
}
