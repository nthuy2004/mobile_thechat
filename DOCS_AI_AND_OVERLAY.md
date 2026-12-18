# Tài liệu kỹ thuật: Photo Route Overlay, DeepSeek AI & Mock Test Data

Tài liệu này mô tả chi tiết chức năng, kiến trúc, cơ chế kỹ thuật và cách kiểm thử (kèm Mock Data) cho 2 nhóm tính năng mới được bổ sung vào dự án **KaiWalker**.

---

## 1. Tính năng 1: Chèn đường đi & thông số vào hình ảnh (Strava Photo Overlay)

### 1.1. Mô tả tính năng
Cho phép người dùng chọn bất kỳ hình ảnh nào từ thiết bị (ảnh phong cảnh, ảnh xe đạp, ảnh selfie sau khi tập) và tự động ghép chồng:
- **Bản đồ đường đi (Route)** theo đúng hình dáng cung đường đã di chuyển.
- **Khối thông số buổi tập**: Quãng đường (`Distance`), Độ cao tăng thêm (`Elevation Gain`), Thời gian vận động (`Moving Time`), Tốc độ / Nhịp độ trung bình (`Avg Speed` / `Avg Pace`), Calo ước tính (`Calories`), và Bộ môn (`Running` / `Cycling`).

Tính năng hoạt động ở **2 vị trí**:
1. **Màn hình Hoàn thành buổi tập (`Summary`):** Ngay sau khi kết thúc ghi hoạt động, khi người dùng chọn ảnh từ thư viện, ảnh sẽ tự động được ghép lộ trình & thông số (có công tắc bật/tắt, đổi bố cục, đổi màu nét) và dùng trực tiếp làm ảnh bài đăng để đồng bộ lên server.
2. **Màn hình Chi tiết buổi tập (`WorkoutDetail`):** Thẻ **Ghép lộ trình lên ảnh** cho phép mở lại bất kỳ buổi tập cũ nào, chọn ảnh nền, xem trước các bố cục và bấm **Lưu ảnh** để xuất thẳng file PNG vào thư viện ảnh máy (`Pictures/KaiWalker`).

### 1.2. Cơ chế kỹ thuật chi tiết
Toàn bộ logic xử lý ảnh được cài đặt thuần trên Android SDK (`Bitmap`, `Canvas`, `Path`, `Paint`, `ExifInterface`) tại `RouteImageGenerator.kt`, hoạt động hoàn toàn offline:

1. **Giải mã & chuẩn hóa ảnh nền an toàn (`decodeNormalizedBitmap`):**
   - Đọc kích thước ảnh trước bằng `inJustDecodeBounds = true` để tính `inSampleSize` (lũy thừa của 2), tránh tràn bộ nhớ (`OutOfMemoryError`) khi người dùng chọn ảnh độ phân giải cao từ camera.
   - Đọc metadata `ExifInterface.TAG_ORIENTATION` và xoay `Matrix` về đúng hướng đứng/ngang.
   - Scale cạnh dài tối đa về `1600px` và gọi `recycle()` cho mọi `Bitmap` trung gian ngay sau khi sử dụng.
2. **Phép chiếu tọa độ & hiệu chỉnh tỷ lệ địa lý (`drawRouteInRect`):**
   - Do khoảng cách 1 độ kinh tuyến ngắn hơn 1 độ vĩ tuyến theo vĩ độ, hệ thống nhân kinh độ với hệ số hiệu chỉnh `cos(toRadians(midLat))` trước khi quy đổi tọa độ GPS sang pixel. Điều này giúp hình dáng cung đường không bị kéo dẹt.
   - Tự động tính bounding box (`minX/maxX/minY/maxY`), chọn tỷ lệ `scale = minOf(availW / rangeX, availH / rangeY)` để giữ nguyên tỷ lệ khung hình và căn giữa đường đi vào vùng vẽ.
3. **Tách nét vẽ theo từng đoạn (`WorkoutSegment`):**
   - Duyệt danh sách `TrackPoint` và tạo `Path` mới mỗi khi `point.segmentId` thay đổi. Nhờ vậy, nếu người dùng tạm dừng (Pause) rồi di chuyển sang vị trí khác mới tiếp tục (Resume), ảnh sẽ không bị vẽ một đường thẳng nối ngang vô lý.
4. **Tính toán chỉ số mở rộng từ dữ liệu GPS thô:**
   - **Elevation Gain (`computeElevationGain`):** Tổng hợp độ cao tăng thêm từ trường `TrackPoint.altitudeMeters`, áp dụng ngưỡng lọc nhiễu `±2.0m` (chỉ cộng độ cao khi thay đổi dương ≥ 2m) để tránh sai số dao động độ cao GPS.
   - **Calories (`estimateCalories`):** Ước tính năng lượng tiêu thụ kết hợp giữa công thức MET (`9.8` cho chạy bộ, `7.5` cho đạp xe) và định mức theo quãng đường.
5. **Tạo độ tương phản & 3 bố cục linh hoạt:**
   - Phủ lớp gradient tối mờ (`LinearGradient`) ở vùng hiển thị chữ/route và áp dụng `Paint.setShadowLayer(...)` giúp chữ trắng và nét vẽ luôn sắc nét trên cả nền ảnh sáng lẫn tối.
   - Hỗ trợ 3 bố cục (`TOP_SPLIT` kiểu Strava, `BOTTOM_BAR`, `ROUTE_ONLY`) và 2 màu nét (`WHITE`, `ORANGE`).
6. **Lưu ảnh ra Thư viện hệ thống (`exportImageToGallery`):**
   - Sử dụng `MediaStore.Images.Media` với cờ `IS_PENDING` (Android 10+) để ghi file vào `Pictures/KaiWalker` mà không cần xin quyền ghi bộ nhớ ngoài cũ (`WRITE_EXTERNAL_STORAGE`).

### 1.3. Source code liên quan
- `app/src/main/java/com/nth/thechatptit/data/repo/RouteImageGenerator.kt` — Core engine ghép ảnh, chiếu tọa độ, tính Elevation/Calories.
- `app/src/main/java/com/nth/thechatptit/ui/summary/SummaryViewModel.kt` & `Summary.kt` — Tự động ghép overlay khi chọn ảnh lúc lưu buổi tập.
- `app/src/main/java/com/nth/thechatptit/ui/workout/WorkoutDetailViewModel.kt` & `WorkoutDetail.kt` — Studio ghép ảnh & xuất ảnh vào Gallery từ chi tiết buổi tập.

---

## 2. Tính năng 2: Tích hợp DeepSeek AI (9router API)

### 2.1. Kiến trúc chung & Cấu hình
Hệ thống sử dụng API 9router tương thích chuẩn OpenAI (`/v1/chat/completions`), gọi trực tiếp từ client APK thông qua `HttpURLConnection` trên `Dispatchers.IO` (không phụ thuộc thêm thư viện mạng nặng):

```mermaid
flowchart LR
    UI["UI (Home / WorkoutDetail / GoalsSection)"] --> VM["ViewModel"]
    VM --> Repo["AiCoachRepository"]
    Repo -->|Kiểm tra cache| Cache["SharedPreferences (kaiwalker_ai_cache)"]
    Repo -->|Gọi API khi chưa có cache / Force Refresh| Client["DeepSeekAiClient"]
    Client -->|POST /chat/completions + Bearer Key| API["9router DeepSeek API"]
    API -->|Structured JSON| Client
    Client -->|extractJsonObject| Repo
    Repo -->|Lưu cache & trả Model| VM
```

- **Cấu hình API Key:** Khai báo trong `local.properties` (tự động đọc vào `BuildConfig` bởi `app/build.gradle.kts`):
  ```properties
  DEEPSEEK_API_BASE_URL=https://api.9router.com/v1
  DEEPSEEK_API_KEY=sk-your-key
  DEEPSEEK_MODEL=deepseek-chat
  ```
- **Structured JSON Output & Chống lỗi định dạng:** Prompt hệ thống ép mô hình trả về đúng một JSON object với schema cố định. Hàm `DeepSeekAiClient.extractJsonObject()` tự động loại bỏ code fence (` ```json ... ``` `) nếu mô hình trả kèm markdown trước khi parse.
- **Cơ chế Cache cục bộ:** Kết quả phân tích buổi tập (theo `workoutId`) và tổng kết tuần (theo khóa `userId_year_wXX`) được lưu vào `SharedPreferences` (`kaiwalker_ai_cache`). Người dùng mở lại màn hình khi offline vẫn đọc được ngay, chỉ gọi lại API khi bấm nút làm mới.

### 2.2. Chi tiết 3 chức năng AI đã triển khai

#### A. Post-Workout AI Coach (Huấn luyện viên phân tích sau buổi tập)
- **Vị trí:** Thẻ **AI Coach · DeepSeek** trong màn `WorkoutDetail`.
- **Dữ liệu đầu vào gửi lên AI:** Thông tin buổi tập hiện tại (bộ môn, quãng đường, thời gian vận động/tạm dừng, tốc độ/pace, độ cao tăng thêm, calo), danh sách từng `WorkoutSegment`, và thống kê 7 ngày gần nhất từ `WorkoutRepository.getStatistics()`.
- **Đầu ra hiển thị:** Tiêu đề đánh giá (`headline`), nhận xét tổng quan & so sánh phong độ (`summary`), phân tích nhịp độ (`pacingNote`), lời khuyên phục hồi (`recoveryTip`) và đề xuất buổi tập kế tiếp (`nextSuggestion`).

#### B. AI Goal Planner (Tạo mục tiêu & lịch nhắc nhở bằng ngôn ngữ tự nhiên)
- **Vị trí:** Nút **Tạo AI** trong phần **Mục tiêu tuần** (`GoalsSection` ở tab Cá nhân).
- **Cơ chế hoạt động:**
  1. Người dùng nhập tự do bằng tiếng Việt (hoặc bấm 1 trong 3 chip gợi ý), ví dụ: *"Chạy 20km mỗi tuần, nhắc 6h sáng thứ 2, 4, 6"*.
  2. `AiCoachRepository.planGoalFromPrompt()` gửi prompt tới DeepSeek để chuyển đổi thành JSON chuẩn khớp với model `Goal` của hệ thống:
     - Tự xác định `metric` (`DISTANCE` / `ACTIVE_DURATION` / `WORKOUT_COUNT`).
     - Tự quy đổi `targetValue` về đơn vị gốc lưu trong Room (`mét` cho quãng đường, `millisecond` cho thời gian, `số buổi`).
     - Tự chuyển các ngày trong tuần thành **bitmask 7-bit** (`daysOfWeekMask`) và `minutesOfDay` cho `GoalReminder`.
  3. Dialog hiển thị **Bản xem trước kế hoạch AI** để người dùng kiểm tra; bấm **Lưu mục tiêu** sẽ lưu vào `GoalRepository` và tự kích hoạt `GoalReminderScheduler` (WorkManager) lập lịch thông báo.

#### C. Weekly AI Digest (Tổng kết tuần thông minh)
- **Vị trí:** Thẻ **Tổng kết tuần · DeepSeek AI** ngay dưới biểu đồ tuần trên màn `Home`.
- **Cơ chế hoạt động:** Tổng hợp `WorkoutStatistics` của tuần hiện tại, phân bố 7 ngày (`DailyWorkoutStatistics`) và phần trăm hoàn thành của tất cả `Goal` đang hoạt động → sinh bản tổng kết gồm tiêu đề tuần, tóm tắt độ đều đặn, điểm sáng nổi bật và gợi ý hành động cho những ngày còn lại.

### 2.3. Source code liên quan
- `app/build.gradle.kts` — Đọc cấu hình API từ `local.properties` vào `BuildConfig`.
- `app/src/main/java/com/nth/thechatptit/data/ai/DeepSeekAiClient.kt` — HTTP Client chuẩn OpenAI & bộ lọc JSON.
- `app/src/main/java/com/nth/thechatptit/data/ai/AiCoachRepository.kt` — Prompt Engineering, parse model & quản lý cache.
- `app/src/main/java/com/nth/thechatptit/ui/workout/WorkoutDetailViewModel.kt` & `WorkoutDetail.kt` — Post-Workout AI Coach.
- `app/src/main/java/com/nth/thechatptit/ui/profile/Profile.kt`, `GoalsSection.kt`, `ProfileScreen.kt` — AI Goal Planner.
- `app/src/main/java/com/nth/thechatptit/ui/home/HomeViewModel.kt` & `Home.kt` — Weekly AI Digest.

---

## 3. Công cụ Mock Test Data (Dữ liệu tập luyện mẫu)

### 3.1. Tại sao cần Mock Test Data?
Các tính năng **Weekly AI Digest**, **Post-Workout AI Coach** (cần bối cảnh lịch sử 7 ngày + nhiều segment), **Biểu đồ tuần** và **Photo Route Overlay** (cần đường đi đủ dài, nhiều điểm GPS có độ cao) đòi hỏi phải có nhiều buổi tập rải đều trong tuần. Nếu phải chạy bộ/đạp xe thật ngoài trời nhiều ngày mới có dữ liệu để test hoặc chụp ảnh báo cáo sẽ rất mất thời gian.

Vì vậy, dự án tích hợp sẵn công cụ sinh dữ liệu mẫu 1 chạm ngay trong ứng dụng để phục vụ **kiểm thử nhanh và demo bảo vệ đồ án**.

### 3.2. Cơ chế hoạt động của `MockWorkoutGenerator`
- **Vị trí trên giao diện:** Tab **Cá nhân (Profile)** → mục **Cài đặt** → có 2 nút:
  - **Tạo dữ liệu tập luyện mẫu (Mock)**
  - **Xóa dữ liệu mẫu**
- **Dữ liệu được sinh ra:** Khi bấm tạo, `MockWorkoutGenerator.seedWeeklyDemoData()` ghi toàn bộ dữ liệu vào Room Database trong 1 `withTransaction` gồm **4 buổi tập trong tuần hiện tại** quanh khu vực Hà Nội:
  1. *Đạp xe vòng Hồ Tây* — 24.62 km, 68 phút, 2 segments.
  2. *Chạy bộ chiều hồ Văn Quán* — 8.24 km, 44 phút, 2 segments.
  3. *Chạy bộ sáng Công viên Thống Nhất* — 6.45 km, 35 phút, 1 segment.
  4. *Đạp xe tốc độ cầu Nhật Tân* — 18.54 km, 51 phút, 1 segment.
- **Độ chân thực của dữ liệu giả lập:**
  - Mỗi buổi tập có **90 điểm `TrackPoint`** tạo thành cung đường khép kín tự nhiên (dùng hàm lượng giác `sin/cos` quanh tọa độ thực tế tại Hà Nội), giúp đường vẽ trên Google Maps và ảnh Overlay rất đẹp mắt.
  - Mỗi điểm GPS đều có `altitudeMeters` biến thiên giả lập địa hình lên/xuống để kiểm thử chính xác thuật toán tính `Elevation Gain`.
  - Tự động sinh ảnh preview bản đồ qua `RouteImageGenerator.generate()` và tạo kèm `PostEntity` để hiển thị ngay trên Newsfeed màn `Home`.
- **An toàn & Không ảnh hưởng dữ liệu thật:**
  - Tất cả bản ghi mẫu đều dùng ID cố định có tiền tố `mock-` (`mock-workout-...`, `mock-post-...`).
  - Bấm tạo nhiều lần sẽ ghi đè sạch bản cũ (không bị trùng lặp).
  - Bấm **Xóa dữ liệu mẫu** chỉ xóa đúng 4 ID có tiền tố `mock-`, giữ nguyên toàn bộ các buổi tập thật do người dùng tự ghi bằng GPS.

### 3.3. Quy trình test & chụp ảnh báo cáo nhanh (5 bước)
1. Điền `DEEPSEEK_API_KEY` (và URL 9router nếu khác mặc định) vào `local.properties`, sau đó build & cài app.
2. Mở tab **Cá nhân** → kéo xuống **Cài đặt** → bấm **Tạo dữ liệu tập luyện mẫu (Mock)**.
3. Kéo lên mục **Mục tiêu tuần** → bấm **Tạo AI** → chọn 1 gợi ý hoặc tự nhập → bấm **Tạo kế hoạch** → **Lưu mục tiêu**.
4. Chuyển sang tab **Trang chủ (Home)** → kiểm tra biểu đồ tuần & feed đã có dữ liệu → bấm **Tạo tổng kết tuần bằng AI**.
5. Bấm vào buổi tập *Đạp xe vòng Hồ Tây* → vào **Chi tiết buổi tập**:
   - Bấm **Phân tích buổi tập bằng AI** để xem kết quả *AI Coach*.
   - Kéo xuống thẻ **Ghép lộ trình lên ảnh** → bấm **Chọn ảnh để chèn lộ trình** → chọn ảnh từ máy → thử đổi bố cục/màu nét → bấm **Lưu ảnh** để xuất ra Thư viện.
