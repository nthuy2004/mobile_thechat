package com.nth.thechatptit.ui.workout

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nth.thechatptit.data.ai.AiCoachRepository
import com.nth.thechatptit.data.ai.WorkoutAiAnalysis
import com.nth.thechatptit.data.model.DistanceUnit
import com.nth.thechatptit.data.model.Post
import com.nth.thechatptit.data.model.TrackPoint
import com.nth.thechatptit.data.model.Workout
import com.nth.thechatptit.data.model.WorkoutSegment
import com.nth.thechatptit.data.repo.PostRepository
import com.nth.thechatptit.data.repo.RouteImageGenerator
import com.nth.thechatptit.data.repo.RouteOverlayLayout
import com.nth.thechatptit.data.repo.RouteOverlayTheme
import com.nth.thechatptit.data.repo.WorkoutRepository
import com.nth.thechatptit.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class WorkoutDetailViewModel @Inject constructor(
    application: Application,
    private val workoutRepository: WorkoutRepository,
    private val postRepository: PostRepository,
    private val aiCoachRepository: AiCoachRepository,
    private val routeImageGenerator: RouteImageGenerator,
    settingsRepository: SettingsRepository
) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(WorkoutDetailUiState())
    val state: StateFlow<WorkoutDetailUiState> = _state.asStateFlow()
    val distanceUnit: StateFlow<DistanceUnit> = settingsRepository.settings
        .map { it.distanceUnit }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DistanceUnit.KILOMETERS)

    fun load(workoutId: String) {
        if (_state.value.workout?.id == workoutId && !_state.value.isLoading) return
        viewModelScope.launch {
            _state.value = WorkoutDetailUiState(isLoading = true)
            val workout = workoutRepository.getWorkout(workoutId)
            if (workout == null) {
                _state.value = WorkoutDetailUiState(isLoading = false)
                return@launch
            }
            val route = workoutRepository.getRoute(workoutId)
            val segments = workoutRepository.getSegments(workoutId)
            val post = postRepository.getPostForWorkout(workoutId)
            val cachedAi = aiCoachRepository.getCachedWorkoutAnalysis(workoutId)
            _state.value = WorkoutDetailUiState(
                isLoading = false,
                workout = workout,
                route = route,
                segments = segments,
                post = post,
                aiAnalysis = cachedAi
            )
        }
    }

    fun analyzeWithAi(forceRefresh: Boolean = false) {
        val current = _state.value
        val workout = current.workout ?: return
        if (current.isAnalyzingAi) return
        viewModelScope.launch {
            _state.update { it.copy(isAnalyzingAi = true, aiError = null) }
            try {
                val weekAgo = workout.startedAtEpochMillis - 7L * 24L * 60L * 60L * 1000L
                val recentStats = workoutRepository.getStatistics(
                    fromEpochMillis = weekAgo,
                    toEpochMillis = workout.startedAtEpochMillis + 1L,
                    workoutType = workout.type,
                    userId = workout.ownerUserId
                )
                val result = aiCoachRepository.analyzeWorkout(
                    workout = workout,
                    route = current.route,
                    segments = current.segments,
                    recentStats = recentStats,
                    distanceUnit = distanceUnit.value,
                    forceRefresh = forceRefresh
                )
                _state.update { it.copy(isAnalyzingAi = false, aiAnalysis = result, aiError = null) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isAnalyzingAi = false,
                        aiError = e.localizedMessage ?: "Không thể phân tích buổi tập bằng AI."
                    )
                }
            }
        }
    }

    fun pickPhotoForOverlay(uri: Uri) {
        viewModelScope.launch {
            val copied = withContext(Dispatchers.IO) { copyPickedPhoto(uri) } ?: return@launch
            _state.update { it.copy(overlayRawPhotoPath = copied, overlayMessage = null) }
            renderOverlay()
        }
    }

    fun setOverlayLayout(layout: RouteOverlayLayout) {
        _state.update { it.copy(overlayLayout = layout, overlayMessage = null) }
        viewModelScope.launch { renderOverlay() }
    }

    fun setOverlayTheme(theme: RouteOverlayTheme) {
        _state.update { it.copy(overlayTheme = theme, overlayMessage = null) }
        viewModelScope.launch { renderOverlay() }
    }

    fun clearOverlayStudio() {
        _state.update {
            it.copy(
                overlayRawPhotoPath = null,
                overlayRenderedPath = null,
                overlayMessage = null
            )
        }
    }

    fun saveOverlayToGallery() {
        val path = _state.value.overlayRenderedPath ?: return
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { exportImageToGallery(File(path)) }
            _state.update {
                it.copy(
                    overlayMessage = if (saved) "Đã lưu ảnh lộ trình vào Thư viện!" else "Không thể lưu ảnh vào Thư viện."
                )
            }
        }
    }

    private suspend fun renderOverlay() {
        val current = _state.value
        val workout = current.workout ?: return
        val rawPath = current.overlayRawPhotoPath ?: return
        _state.update { it.copy(isGeneratingOverlay = true) }
        try {
            val rendered = withContext(Dispatchers.IO) {
                routeImageGenerator.generatePhotoOverlay(
                    context = getApplication(),
                    backgroundImagePath = rawPath,
                    route = current.route,
                    workout = workout,
                    distanceUnit = distanceUnit.value,
                    locationLabel = workout.title.orEmpty(),
                    layout = current.overlayLayout,
                    theme = current.overlayTheme
                )
            }
            _state.update { it.copy(isGeneratingOverlay = false, overlayRenderedPath = rendered) }
        } catch (_: Exception) {
            _state.update { it.copy(isGeneratingOverlay = false) }
        }
    }

    private fun copyPickedPhoto(uri: Uri): String? = runCatching {
        val app = getApplication<Application>()
        val file = File(app.cacheDir, "overlay_src_${UUID.randomUUID()}.jpg")
        app.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        file.absolutePath
    }.getOrNull()

    private fun exportImageToGallery(source: File): Boolean = runCatching {
        if (!source.isFile) return false
        val resolver = getApplication<Application>().contentResolver
        val fileName = "KaiWalker_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/KaiWalker")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { out ->
            source.inputStream().use { input -> input.copyTo(out) }
        } ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        true
    }.getOrDefault(false)
}

data class WorkoutDetailUiState(
    val isLoading: Boolean = true,
    val workout: Workout? = null,
    val route: List<TrackPoint> = emptyList(),
    val segments: List<WorkoutSegment> = emptyList(),
    val post: Post? = null,
    val aiAnalysis: WorkoutAiAnalysis? = null,
    val isAnalyzingAi: Boolean = false,
    val aiError: String? = null,
    val overlayRawPhotoPath: String? = null,
    val overlayRenderedPath: String? = null,
    val overlayLayout: RouteOverlayLayout = RouteOverlayLayout.TOP_SPLIT,
    val overlayTheme: RouteOverlayTheme = RouteOverlayTheme.WHITE,
    val isGeneratingOverlay: Boolean = false,
    val overlayMessage: String? = null
)
