package com.nth.thechatptit.ui.home

import androidx.lifecycle.viewModelScope
import com.nth.thechatptit.data.ai.AiCoachRepository
import com.nth.thechatptit.data.ai.WeeklyAiDigest
import com.nth.thechatptit.data.auth.AuthRepository
import com.nth.thechatptit.data.model.AuthState
import com.nth.thechatptit.data.model.DailyWorkoutStatistics
import com.nth.thechatptit.data.model.DistanceUnit
import com.nth.thechatptit.data.model.Post
import com.nth.thechatptit.data.model.Workout
import com.nth.thechatptit.data.model.WorkoutStatistics
import com.nth.thechatptit.data.repo.GoalRepository
import com.nth.thechatptit.data.repo.PostRepository
import com.nth.thechatptit.data.repo.WorkoutRepository
import com.nth.thechatptit.data.settings.SettingsRepository
import com.nth.thechatptit.data.sync.SyncScheduler
import com.nth.thechatptit.ui.base.BaseViewModel
import com.nth.thechatptit.ui.common.snackbar.Messenger
import com.nth.thechatptit.ui.navigation.Navigator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    val navigator: Navigator,
    val messenger: Messenger,
    private val workoutRepository: WorkoutRepository,
    private val postRepository: PostRepository,
    private val goalRepository: GoalRepository,
    private val aiCoachRepository: AiCoachRepository,
    settingsRepository: SettingsRepository,
    private val authRepository: AuthRepository,
    private val syncScheduler: SyncScheduler
) : BaseViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()
    val distanceUnit: StateFlow<DistanceUnit> = settingsRepository.settings
        .map { it.distanceUnit }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DistanceUnit.KILOMETERS)
    val displayName: StateFlow<String?> = authRepository.state
        .map { state ->
            (state as? AuthState.LoggedIn)?.user?.displayName?.takeIf { it.isNotBlank() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    companion object {
        const val TAG = "HomeViewModel"
    }

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val now = System.currentTimeMillis()
            val start = weekStartCalendar()
            val endOfWeek = (start.clone() as Calendar).apply { add(Calendar.WEEK_OF_YEAR, 1) }
            val userId = (authRepository.state.value as? AuthState.LoggedIn)?.user?.id
            if (userId != null) syncScheduler.enqueueAccountSync(userId)
            val statistics = workoutRepository.getStatistics(
                start.timeInMillis,
                now + 1L,
                userId = userId
            )
            val dailyStatistics = workoutRepository.getDailyStatistics(
                start.timeInMillis,
                endOfWeek.timeInMillis,
                userId
            )
            val posts = postRepository.getRecentPosts(userId).take(10).mapNotNull { post ->
                workoutRepository.getWorkout(post.workoutId)?.let { workout ->
                    HomePost(post, workout)
                }
            }
            val cacheKey = weekCacheKey(start, userId)
            val cachedDigest = aiCoachRepository.getCachedWeeklyDigest(cacheKey)
            _state.update {
                it.copy(
                    isLoading = false,
                    statistics = statistics,
                    dailyStatistics = dailyStatistics,
                    posts = posts,
                    weeklyDigest = cachedDigest ?: it.weeklyDigest
                )
            }
        }
    }

    fun generateWeeklyDigest(forceRefresh: Boolean = true) {
        if (_state.value.isGeneratingDigest) return
        viewModelScope.launch {
            _state.update { it.copy(isGeneratingDigest = true, digestError = null) }
            try {
                val start = weekStartCalendar()
                val userId = (authRepository.state.value as? AuthState.LoggedIn)?.user?.id
                val goals = goalRepository.getActiveGoals(userId)
                val progress = goals.associate { goal -> goal.id to goalRepository.getProgress(goal) }
                val digest = aiCoachRepository.generateWeeklyDigest(
                    cacheKey = weekCacheKey(start, userId),
                    weeklyStats = _state.value.statistics,
                    dailyStats = _state.value.dailyStatistics,
                    goals = goals,
                    goalProgress = progress,
                    distanceUnit = distanceUnit.value,
                    forceRefresh = forceRefresh
                )
                _state.update {
                    it.copy(
                        isGeneratingDigest = false,
                        weeklyDigest = digest,
                        digestError = null
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isGeneratingDigest = false,
                        digestError = e.localizedMessage ?: "Không thể tạo tổng kết tuần bằng AI."
                    )
                }
            }
        }
    }

    private fun weekStartCalendar(): Calendar = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun weekCacheKey(start: Calendar, userId: String?): String {
        val year = start.get(Calendar.YEAR)
        val week = start.get(Calendar.WEEK_OF_YEAR)
        return "${userId ?: "guest"}_${year}_w$week"
    }
}

data class HomeUiState(
    val isLoading: Boolean = true,
    val statistics: WorkoutStatistics? = null,
    val dailyStatistics: List<DailyWorkoutStatistics> = emptyList(),
    val posts: List<HomePost> = emptyList(),
    val weeklyDigest: WeeklyAiDigest? = null,
    val isGeneratingDigest: Boolean = false,
    val digestError: String? = null
)

data class HomePost(
    val post: Post,
    val workout: Workout
)
