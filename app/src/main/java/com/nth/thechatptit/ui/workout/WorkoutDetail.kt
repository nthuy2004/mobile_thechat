package com.nth.thechatptit.ui.workout

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.nth.thechatptit.data.ai.WorkoutAiAnalysis
import com.nth.thechatptit.data.model.DistanceUnit
import com.nth.thechatptit.data.model.Workout
import com.nth.thechatptit.data.model.WorkoutSegment
import com.nth.thechatptit.data.model.WorkoutType
import com.nth.thechatptit.data.model.WorkoutVisibility
import com.nth.thechatptit.data.repo.RouteOverlayLayout
import com.nth.thechatptit.data.repo.RouteOverlayTheme
import com.nth.thechatptit.ui.common.formatDistance
import com.nth.thechatptit.ui.common.formatPace
import com.nth.thechatptit.ui.common.formatSpeed
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WorkoutDetail(
    modifier: Modifier = Modifier,
    workoutId: String,
    viewModel: WorkoutDetailViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val overlayPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(viewModel::pickPhotoForOverlay)
    }

    LaunchedEffect(workoutId) {
        viewModel.load(workoutId)
    }

    if (state.isLoading) {
        Box(
            modifier = modifier.fillMaxSize().background(colors.background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = colors.primary)
        }
        return
    }

    val workout = state.workout
    if (workout == null) {
        Column(
            modifier = modifier.fillMaxSize().background(colors.background),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Không tìm thấy hoạt động")
            Spacer(modifier = Modifier.height(12.dp))
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Quay lại")
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Quay lại")
            }
            Text(
                text = workout.title ?: activityName(workout.type),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }

        WorkoutRouteMap(state.route)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            ActivityHeading(workout)
            Spacer(modifier = Modifier.height(18.dp))
            DetailMetrics(workout, distanceUnit)
            Spacer(modifier = Modifier.height(18.dp))
            AiCoachCard(
                analysis = state.aiAnalysis,
                isLoading = state.isAnalyzingAi,
                error = state.aiError,
                onAnalyze = { viewModel.analyzeWithAi(forceRefresh = state.aiAnalysis != null) }
            )
            Spacer(modifier = Modifier.height(18.dp))
            PhotoOverlayStudioCard(
                renderedPath = state.overlayRenderedPath,
                layout = state.overlayLayout,
                theme = state.overlayTheme,
                isGenerating = state.isGeneratingOverlay,
                message = state.overlayMessage,
                onPickPhoto = { overlayPhotoPicker.launch("image/*") },
                onSelectLayout = viewModel::setOverlayLayout,
                onSelectTheme = viewModel::setOverlayTheme,
                onSaveToGallery = viewModel::saveOverlayToGallery,
                onClear = viewModel::clearOverlayStudio
            )
            if (state.segments.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                SegmentList(state.segments, distanceUnit)
            }
            Spacer(modifier = Modifier.height(18.dp))
            DetailInfo(workout, state.post?.caption)
        }
    }
}

@Composable
private fun AiCoachCard(
    analysis: WorkoutAiAnalysis?,
    isLoading: Boolean,
    error: String?,
    onAnalyze: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceVariant,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("AI Coach · DeepSeek", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
                if (analysis != null && !isLoading) {
                    IconButton(onClick = onAnalyze, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = "Phân tích lại", modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            when {
                isLoading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.primary)
                        Spacer(modifier = Modifier.size(10.dp))
                        Text("AI Coach đang phân tích dữ liệu buổi tập...", fontSize = 13.sp, color = colors.onSurfaceVariant)
                    }
                }
                analysis != null -> {
                    Text(analysis.headline, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colors.primary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(analysis.summary, fontSize = 13.sp, color = colors.onSurface)
                    if (analysis.pacingNote.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Nhịp độ: ${analysis.pacingNote}", fontSize = 13.sp, color = colors.onSurfaceVariant)
                    }
                    if (analysis.recoveryTip.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Phục hồi: ${analysis.recoveryTip}", fontSize = 13.sp, color = colors.onSurfaceVariant)
                    }
                    if (analysis.nextSuggestion.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Buổi tới: ${analysis.nextSuggestion}", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
                    }
                }
                else -> {
                    Text(
                        "Nhận đánh giá phong độ, phân tích nhịp độ và gợi ý phục hồi từ DeepSeek AI.",
                        fontSize = 13.sp,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(onClick = onAnalyze, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Phân tích buổi tập bằng AI")
                    }
                }
            }
            if (!error.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(error, fontSize = 12.sp, color = colors.error)
            }
        }
    }
}

@Composable
private fun PhotoOverlayStudioCard(
    renderedPath: String?,
    layout: RouteOverlayLayout,
    theme: RouteOverlayTheme,
    isGenerating: Boolean,
    message: String?,
    onPickPhoto: () -> Unit,
    onSelectLayout: (RouteOverlayLayout) -> Unit,
    onSelectTheme: (RouteOverlayTheme) -> Unit,
    onSaveToGallery: () -> Unit,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceVariant,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AddPhotoAlternate,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Ghép lộ trình lên ảnh", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
                if (renderedPath != null) {
                    IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng", modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (renderedPath == null) {
                Text(
                    "Chọn ảnh từ thư viện để chèn bản đồ đường đi và thông số buổi tập theo phong cách Strava.",
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(onClick = onPickPhoto, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Chọn ảnh để chèn lộ trình")
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(File(renderedPath))
                            .build(),
                        contentDescription = "Ảnh ghép lộ trình",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (isGenerating) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colors.scrim.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = colors.primary)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = layout == RouteOverlayLayout.TOP_SPLIT,
                        onClick = { onSelectLayout(RouteOverlayLayout.TOP_SPLIT) },
                        label = { Text("Bố cục trên", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = layout == RouteOverlayLayout.BOTTOM_BAR,
                        onClick = { onSelectLayout(RouteOverlayLayout.BOTTOM_BAR) },
                        label = { Text("Thanh dưới", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = layout == RouteOverlayLayout.ROUTE_ONLY,
                        onClick = { onSelectLayout(RouteOverlayLayout.ROUTE_ONLY) },
                        label = { Text("Chỉ đường đi", fontSize = 12.sp) }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = theme == RouteOverlayTheme.WHITE,
                        onClick = { onSelectTheme(RouteOverlayTheme.WHITE) },
                        label = { Text("Nét trắng", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = theme == RouteOverlayTheme.ORANGE,
                        onClick = { onSelectTheme(RouteOverlayTheme.ORANGE) },
                        label = { Text("Nét cam", fontSize = 12.sp) }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(onClick = onPickPhoto, modifier = Modifier.weight(1f)) {
                        Text("Đổi ảnh")
                    }
                    Button(onClick = onSaveToGallery, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Lưu ảnh")
                    }
                }
                if (!message.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(message, fontSize = 12.sp, color = colors.primary)
                }
            }
        }
    }
}

@Composable
private fun SegmentList(segments: List<WorkoutSegment>, distanceUnit: DistanceUnit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceVariant,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Đoạn hoạt động", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            segments.forEach { segment ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Đoạn ${segment.sequence + 1}", color = colors.onSurfaceVariant)
                    Text(formatDistance(segment.distanceMeters, distanceUnit), fontWeight = FontWeight.Medium)
                    Text(formatDuration(segment.durationMillis), color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun WorkoutRouteMap(route: List<com.nth.thechatptit.data.model.TrackPoint>) {
    val colors = MaterialTheme.colorScheme
    val points = route.map { LatLng(it.latitude, it.longitude) }
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(points.firstOrNull() ?: LatLng(21.0285, 105.8542), 15f)
    }
    LaunchedEffect(points) {
        points.firstOrNull()?.let { camera.animate(CameraUpdateFactory.newLatLngZoom(it, 16f)) }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(300.dp)
            .clip(RoundedCornerShape(0.dp))
    ) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = camera,
            properties = MapProperties(isMyLocationEnabled = false),
            uiSettings = MapUiSettings(
                zoomControlsEnabled = false,
                myLocationButtonEnabled = false,
                scrollGesturesEnabled = true,
                zoomGesturesEnabled = true,
                rotationGesturesEnabled = true,
                tiltGesturesEnabled = true
            )
        ) {
            if (points.size > 1) {
                Polyline(points = points, color = colors.primary, width = 12f)
                Marker(state = MarkerState(position = points.first()), title = "Bắt đầu")
                Marker(state = MarkerState(position = points.last()), title = "Kết thúc")
            }
        }
    }
}

@Composable
private fun ActivityHeading(workout: Workout) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (workout.type == WorkoutType.CYCLING) Icons.Default.DirectionsBike else Icons.Default.DirectionsRun,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.size(10.dp))
        Column {
            Text(activityName(workout.type), color = colors.primary, fontWeight = FontWeight.SemiBold)
            Text(formatDate(workout.startedAtEpochMillis), color = colors.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DetailMetrics(workout: Workout, distanceUnit: DistanceUnit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceVariant,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween) {
                DetailMetric("Quãng đường", formatDistance(workout.distanceMeters, distanceUnit), Modifier.weight(1f))
                DetailMetric("Thời gian", formatDuration(workout.activeDurationMillis), Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.SpaceBetween) {
                DetailMetric(
                    if (workout.type == WorkoutType.CYCLING) "Tốc độ TB" else "Pace TB",
                    if (workout.type == WorkoutType.CYCLING) {
                        formatSpeed(workout.averageSpeedMetersPerSecond, distanceUnit)
                    } else {
                        formatPace(workout.averagePaceMillisPerKilometer, distanceUnit)
                    },
                    Modifier.weight(1f)
                )
                DetailMetric("Tạm dừng", formatDuration(workout.pausedDurationMillis), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DetailMetric(label: String, value: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(label, fontSize = 12.sp, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DetailInfo(workout: Workout, caption: String?) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = colors.primary)
                Spacer(modifier = Modifier.size(8.dp))
                Text("Tuyến đường đã ghi", fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("Dữ liệu GPS được lưu trên thiết bị.", color = colors.onSurfaceVariant, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (workout.visibility == WorkoutVisibility.PRIVATE) Icons.Default.Lock else Icons.Default.Public,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(visibilityName(workout.visibility), fontSize = 13.sp, color = colors.onSurfaceVariant)
            }
            caption?.takeIf { it.isNotBlank() }?.let {
                Spacer(modifier = Modifier.height(14.dp))
                Text(it)
            }
        }
    }
}

private fun activityName(type: WorkoutType) = if (type == WorkoutType.CYCLING) "Đạp xe" else "Chạy bộ"

private fun visibilityName(visibility: WorkoutVisibility) = when (visibility) {
    WorkoutVisibility.PRIVATE -> "Riêng tư"
    WorkoutVisibility.FOLLOWERS -> "Người theo dõi"
    WorkoutVisibility.PUBLIC -> "Công khai"
}

private fun formatDate(epochMillis: Long): String = SimpleDateFormat("d MMM yyyy · HH:mm", Locale.forLanguageTag("vi"))
    .format(Date(epochMillis))

private fun formatDuration(milliseconds: Long): String {
    val totalSeconds = milliseconds / 1000
    return String.format(Locale.US, "%02d:%02d:%02d", totalSeconds / 3600, totalSeconds % 3600 / 60, totalSeconds % 60)
}

