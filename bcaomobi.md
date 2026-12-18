# Báo cáo dự án KaiWalker

## 1. Tổng quan

KaiWalker là ứng dụng Android native viết bằng Kotlin, hỗ trợ ghi nhận hoạt động chạy bộ và đạp xe bằng GPS. Ứng dụng cung cấp bản đồ theo dõi, thời gian vận động, quãng đường, tốc độ/pace, lịch sử và thống kê hoạt động, mục tiêu tuần, nhắc tập, tài khoản và chia sẻ bản ghi.

Giao diện được xây dựng bằng Jetpack Compose và Material 3. Dữ liệu hoạt động được lưu vào Room trước để có thể xem lại trên thiết bị; Firebase Authentication xác thực người dùng, Firestore lưu metadata đồng bộ, còn ảnh và route được truyền qua PHP upload API đã cấu hình cho ứng dụng. Đây là ứng dụng native, nhưng sử dụng SDK/dịch vụ ngoài cho bản đồ, định vị, xác thực và lưu trữ.

## 2. Đánh giá chung

| Hạng mục | Đánh giá |
|---|---|
| Phạm vi bài tập | Bao quát nhiều nội dung Android thực tế: Compose, Navigation, ViewModel, Flow, Room, DataStore, Service, quyền runtime, GPS, Notification, WorkManager, Firebase và upload API. |
| Thiết kế tracking | Tách phần giao diện khỏi vòng đời lấy vị trí; foreground service xử lý tracking, repository lưu dữ liệu và cung cấp state cho UI. |
| Khôi phục dữ liệu | Workout đang ghi, các segment và điểm GPS được lưu trong Room; trạng thái giao diện có thể dựng lại từ dữ liệu đã lưu sau khi process bị tạo lại. |
| Lưu trữ | Có lưu local và đồng bộ workout/post theo tài khoản. Mục tiêu và cài đặt lưu local. |
| Độ hoàn thiện | Có các luồng chính từ đăng nhập, ghi hoạt động, xem summary/chi tiết, đặt mục tiêu đến cài đặt. Còn một số giới hạn về feed công khai và quyền riêng tư cần nêu rõ ở mục 10. |

Đây là đồ án có điểm nâng cao rõ nhất ở tracking nền và phục hồi bản ghi. Những điểm này thể hiện hiểu biết về vòng đời Android và độ bền dữ liệu, vượt khỏi một màn hình bản đồ chỉ chạy khi Activity còn hiển thị.

## 3. Kiến trúc và luồng dữ liệu

Ứng dụng dùng một `MainActivity` chứa Navigation Compose. Mỗi màn hình quan sát state từ ViewModel thông qua `StateFlow`; ViewModel gọi repository để thao tác dữ liệu hoặc yêu cầu một tác vụ hệ thống. Hilt cung cấp các dependency dùng chung.

```mermaid
flowchart TD
    UI[Compose screens] --> VM[ViewModels / StateFlow]
    VM --> REPO[Repositories]
    REPO --> ROOM[(Room: workout, route, post, goal)]
    REPO --> DS[(DataStore: app settings)]
    SERVICE[TrackingService: foreground] --> TRACK[TrackingRepository]
    TRACK --> ROOM
    TRACK --> VM
    WORK[WorkManager] --> SYNC[WorkoutSyncWorker]
    SYNC --> ROOM
    SYNC --> FS[Firebase Auth / Firestore]
    SYNC --> API[PHP upload API: ảnh và route]
    REMINDER[GoalReminderWorker] --> ROOM
    REMINDER --> NOTIF[Android notification]
```

| Thành phần | Trách nhiệm |
|---|---|
| `MainActivity` | Khởi tạo Compose, theme, navigation; phục hồi tracking và khởi động lại service nếu Room còn workout đang hoạt động. |
| Navigation Compose | Điều hướng splash, đăng nhập/đăng ký, home, record, profile, summary và workout detail trong cùng Activity. Record hiện là destination Compose, không phải Activity riêng. |
| ViewModel | Giữ state theo vòng đời màn hình, nhận thao tác UI và gọi repository/service/scheduler. |
| Repository | Đóng gói truy cập Room/DataStore/dịch vụ; chuyển đổi dữ liệu giữa entity và model nghiệp vụ. |
| `TrackingService` | Chạy dưới dạng foreground location service, nhận lệnh start/pause/resume/stop, lấy vị trí và cập nhật notification. |
| `TrackingRepository` | Điều phối phiên ghi, lọc vị trí, tính dữ liệu, ghi Room và phát `TrackingState`/route qua `StateFlow`. |
| `WorkoutSyncWorker` | Đồng bộ workout, route và post khi WorkManager có mạng; xử lý retry khi gặp lỗi có thể thử lại. |
| `GoalReminderWorker` | Tính nội dung nhắc theo tiến độ, phát notification nếu được phép và xếp lịch cho lần tiếp theo. |

## 4. Chức năng hiện có

### Trang chủ và lịch sử

- Home hiển thị thống kê tuần hiện tại, gồm số buổi, tổng quãng đường và thời gian vận động.
- Có biểu đồ hoạt động theo ngày và danh sách tối đa 10 bài đăng local gần nhất.
- Workout detail hiển thị loại hoạt động, thời gian, số liệu, route trên bản đồ và các segment.
- Dữ liệu hiển thị theo tài khoản hiện tại; khi chưa đăng nhập, app đọc dữ liệu local không gắn owner.

### Ghi nhận chạy bộ và đạp xe

- Chọn `RUNNING` hoặc `CYCLING` trước khi bắt đầu.
- Bản đồ Google Maps hiển thị điểm hiện tại và polyline của route.
- Panel hiển thị trạng thái GPS, thời gian hoạt động, quãng đường, pace/tốc độ; có chế độ mở rộng.
- Điều khiển start, pause, resume và stop qua notification hoặc giao diện.
- Có kiểm tra quyền vị trí/thông báo và trạng thái provider GPS; giao diện có đường dẫn mở cài đặt khi quyền hoặc vị trí bị tắt.
- Có tự động tạm dừng tùy chọn. Khi bật, repository tạm dừng nếu sau khi đã nhận mẫu chuyển động không ghi nhận di chuyển trong khoảng 30 giây.

### Summary và chia sẻ

- Summary tải lại workout/route đã lưu, hiển thị thời gian, địa điểm suy ra từ điểm GPS đầu tiên và các thông số cơ bản.
- Route preview mặc định được tạo thành ảnh PNG bằng cách vẽ polyline trên nền tối; người dùng có thể chọn ảnh khác.
- Có title, caption/message, quyền hiển thị và lựa chọn lưu hoặc hủy.
- Hủy sẽ xóa workout, segment, track point và post liên quan khỏi Room, đồng thời xóa file thuộc thư mục riêng của ứng dụng.
- Người dùng chưa đăng nhập có thể giữ bản ghi local. Người dùng đăng nhập có thể đồng bộ workout/post lên tài khoản.

### Tài khoản, mục tiêu và cài đặt

- Firebase Authentication hỗ trợ đăng ký, đăng nhập, đăng xuất, khôi phục mật khẩu và cập nhật tên hiển thị.
- Có tải ảnh đại diện lên upload API, sau đó cập nhật URL ảnh trên hồ sơ Firebase Auth.
- Mục tiêu tuần hỗ trợ quãng đường, thời lượng vận động hoặc số buổi; có tạo, sửa, xóa và tính tiến độ từ workout đã hoàn thành.
- Nhắc mục tiêu cho phép chọn giờ và các ngày trong tuần; notification được lập lịch bằng WorkManager.
- DataStore lưu đơn vị km/dặm, theme sáng/tối/theo hệ thống, loại workout mặc định và tùy chọn auto-pause.

## 5. Model nghiệp vụ

Các model nghiệp vụ nằm trong `data/model`. Đây là các đối tượng dùng giữa repository, ViewModel và UI; chúng không đồng nghĩa với bảng Room. `Entity` là hình dạng dữ liệu bền vững trong database. Repository thực hiện chuyển đổi giữa hai lớp.

### Tài khoản và xác thực

| Model | Trường / giá trị | Ý nghĩa |
|---|---|---|
| `User` | `id` | UID do Firebase Auth cấp; dùng làm owner ID cho dữ liệu. |
| | `email` | Email đăng nhập. |
| | `displayName` | Tên hiển thị trong profile và bài đăng. |
| | `avatarUrl` | URL ảnh đại diện; có thể rỗng. |
| | `createdAtEpochMillis`, `updatedAtEpochMillis` | Thời điểm tạo tài khoản và lần đăng nhập gần nhất được Firebase cung cấp. |
| `AuthState` | `Restoring` | Đang kiểm tra phiên Firebase được giữ lại. |
| | `LoggedOut` | Không có người dùng đăng nhập. |
| | `LoggedIn(user)` | Có phiên đăng nhập và thông tin user hiện tại. |

`AuthState` được giữ thành `StateFlow` trong `AuthRepository`, nên các phần cần biết người dùng hiện tại có thể quan sát cùng một trạng thái xác thực.

### Workout và route

| Model | Trường / giá trị | Ý nghĩa |
|---|---|---|
| `WorkoutType` | `RUNNING`, `CYCLING` | Loại hình hoạt động. |
| `WorkoutStatus` | `RECORDING`, `PAUSED`, `COMPLETED` | Trạng thái được lưu bền vững của workout. |
| `WorkoutVisibility` | `PRIVATE`, `FOLLOWERS`, `PUBLIC` | Mức hiển thị được lưu cho workout/post. Việc lưu enum chưa tự tạo quyền truy cập tương ứng ở backend. |
| `Workout` | `id` | ID duy nhất, tạo khi bắt đầu ghi. |
| | `ownerUserId` | UID chủ sở hữu; null cho bản ghi chưa gắn tài khoản. |
| | `type`, `status`, `title` | Loại, trạng thái và tiêu đề tùy chọn. |
| | `startedAtEpochMillis`, `finishedAtEpochMillis` | Mốc bắt đầu/kết thúc; thời điểm kết thúc null khi chưa hoàn tất. |
| | `activeDurationMillis` | Tổng thời gian đang vận động, không gồm pause. |
| | `pausedDurationMillis` | Tổng thời gian tạm dừng. |
| | `activeStartedAtEpochMillis` | Mốc bắt đầu của khoảng record hiện tại, hỗ trợ tính thời lượng nếu ứng dụng bị gián đoạn. |
| | `pauseStartedAtEpochMillis` | Mốc bắt đầu pause hiện tại, hỗ trợ cộng đúng thời gian pause khi resume/stop. |
| | `distanceMeters` | Tổng quãng đường được chấp nhận, lưu bằng mét. |
| | `visibility`, `syncStatus` | Quyền hiển thị và tình trạng đồng bộ. |
| | `updatedAtEpochMillis` | Thời điểm cập nhật gần nhất. |
| | Giá trị suy ra | `elapsedDurationMillis` cộng active và pause; `averageSpeedMetersPerSecond` lấy quãng đường chia thời gian active; `averagePaceMillisPerKilometer` lấy thời gian active trên số km. Pace không có giá trị khi chưa có quãng đường. |
| `WorkoutSegment` | `id`, `workoutId`, `sequence` | ID đoạn, workout sở hữu và thứ tự trong workout. |
| | `startedAtEpochMillis`, `finishedAtEpochMillis` | Mốc bắt đầu/kết thúc segment; segment hiện tại chưa có mốc kết thúc. |
| | `durationMillis`, `distanceMeters` | Thời lượng và quãng đường của riêng segment. Resume tạo segment mới để route không nối qua thời gian nghỉ. |
| `TrackPoint` | `workoutId`, `segmentId`, `sequence` | Workout/segment sở hữu điểm và vị trí thứ tự toàn tuyến. |
| | `latitude`, `longitude` | Tọa độ WGS84. |
| | `altitudeMeters` | Độ cao nếu thiết bị cung cấp. |
| | `accuracyMeters` | Sai số vị trí do provider ước lượng. |
| | `speedMetersPerSecond` | Tốc độ provider báo nếu có. |
| | `capturedAtEpochMillis` | Thời điểm lấy mẫu. |

Các đại lượng trong model được giữ ở đơn vị gốc: mét, millisecond và mét/giây. Chuyển sang km/dặm, pace dạng phút/km hoặc mph chỉ được làm khi hiển thị. Điều này tránh thay đổi dữ liệu gốc khi người dùng đổi đơn vị.

### Trạng thái tracking

| Model | Trường / giá trị | Ý nghĩa |
|---|---|---|
| `TrackingStatus` | `IDLE`, `PREPARING`, `RECORDING`, `PAUSED`, `STOPPING`, `ERROR` | Trạng thái runtime của bộ tracking. Trong luồng hiện tại, các trạng thái chính được dùng là IDLE, RECORDING, PAUSED và ERROR/STOPPING khi xử lý tương ứng. |
| `GpsStatus` | `UNKNOWN`, `SEARCHING`, `GOOD`, `WEAK`, `DISABLED`, `PERMISSION_MISSING` | Trạng thái tín hiệu/provider/quyền để UI phản hồi với người dùng. |
| `TrackingState` | `status`, `workoutId`, `activeSegmentId`, `workoutType` | Bản ghi và đoạn đang thao tác; có thể null khi IDLE. |
| | `activeDurationMillis`, `distanceMeters` | Thời lượng vận động và tổng quãng đường hiện tại. |
| | `currentPoint`, `currentSpeedMetersPerSecond`, `gpsStatus`, `errorMessage` | Điểm cuối, tốc độ tức thời, chất lượng GPS và lỗi gần nhất. |
| | `averageSpeedMetersPerSecond`, `averagePaceMillisPerKilometer` | Giá trị tổng hợp được tính từ thời lượng và quãng đường trong state. |

`TrackingState` chỉ là snapshot trong RAM được phát qua `StateFlow`. Nó không phải nguồn lưu bền vững; sau process restart state được dựng lại từ workout, segment và track point trong Room.

### Bài đăng và đồng bộ

| Model | Trường / giá trị | Ý nghĩa |
|---|---|---|
| `Post` | `id` | ID duy nhất của bài đăng. |
| | `authorUserId`, `workoutId` | Tác giả và workout được chia sẻ. |
| | `caption` | Nội dung người dùng nhập, có thể null. |
| | `imageUrl` | URL/path ảnh đính kèm hoặc ảnh route được tạo; có thể null. |
| | `visibility` | Phạm vi hiển thị được lưu cho bài đăng. |
| | `syncStatus` | Tình trạng lưu local/chờ đồng bộ/đã đồng bộ/lỗi. |
| | `createdAtEpochMillis`, `updatedAtEpochMillis` | Thời điểm tạo và cập nhật. |
| `SyncStatus` | `LOCAL_ONLY` | Chỉ có trên thiết bị, thường dùng cho dữ liệu chưa đăng nhập. |
| | `PENDING` | Đang chờ gửi lên server. |
| | `SYNCED` | Đã đồng bộ thành công. |
| | `FAILED` | Lần đồng bộ gần nhất thất bại. |

### Mục tiêu và nhắc tập

| Model | Trường / giá trị | Ý nghĩa |
|---|---|---|
| `GoalMetric` | `DISTANCE`, `ACTIVE_DURATION`, `WORKOUT_COUNT` | Mục tiêu đo theo khoảng cách, thời gian vận động hoặc số buổi. |
| `GoalPeriod` | `DAILY`, `WEEKLY`, `MONTHLY` | Chu kỳ nghiệp vụ mà model hỗ trợ. Giao diện hiện tại tạo mục tiêu tuần. |
| `GoalReminder` | `minutesOfDay` | Số phút tính từ 00:00 để xác định giờ nhắc. |
| | `timeZoneId` | Tên múi giờ IANA dùng khi tính lần nhắc tiếp theo. |
| | `daysOfWeekMask` | Bitmask chọn các ngày từ thứ Hai đến Chủ nhật. |
| `Goal` | `id`, `ownerUserId`, `title` | ID, chủ sở hữu tùy chọn và tên mục tiêu. |
| | `metric`, `workoutType`, `period` | Đại lượng, loại workout áp dụng; `workoutType` null nghĩa là tính mọi loại. |
| | `targetValue` | Ngưỡng mục tiêu theo đơn vị gốc: mét, millisecond hoặc số buổi. |
| | `startDateEpochDay`, `endDateEpochDay` | Ngày bắt đầu/kết thúc theo epoch day; ngày kết thúc có thể null. |
| | `reminder` | Cấu hình nhắc; null nếu không nhắc. |
| | `isActive` | Mục tiêu có còn tham gia tính tiến độ hay không. |
| | `createdAtEpochMillis`, `updatedAtEpochMillis` | Mốc tạo và chỉnh sửa gần nhất. |
| `GoalProgress` | `goalId`, `currentValue`, `targetValue` | Tiến độ tính từ workout hoàn thành trong chu kỳ. |
| | `percentage`, `isCompleted` | Giá trị suy ra; phần trăm giới hạn tối đa 100, mục tiêu không dương không được coi là hoàn thành. |

### Thống kê và cài đặt

| Model | Trường / giá trị | Ý nghĩa |
|---|---|---|
| `WorkoutStatistics` | `fromEpochMillis`, `toEpochMillis` | Khoảng thời gian được tổng hợp. |
| | `workoutType` | Bộ lọc theo hoạt động; null nghĩa là tất cả. |
| | `workoutCount`, `totalDistanceMeters`, `totalActiveDurationMillis` | Số buổi, tổng quãng đường và tổng thời gian vận động. |
| | `averageSpeedMetersPerSecond`, `averagePaceMillisPerKilometer` | Các giá trị trung bình suy ra. |
| `DailyWorkoutStatistics` | `dayOfWeek`, `distanceMeters`, `activeDurationMillis`, `workoutCount` | Tổng hợp của một ngày, dùng cho biểu đồ theo tuần. |
| `DistanceUnit` | `KILOMETERS`, `MILES` | Đơn vị hiển thị. |
| `ThemeMode` | `SYSTEM`, `LIGHT`, `DARK` | Nguồn chọn theme. |
| `AppSettings` | `distanceUnit`, `themeMode` | Đơn vị và giao diện người dùng chọn. |
| | `defaultWorkoutType` | Loại hoạt động chọn sẵn khi mở record. |
| | `autoPauseEnabled` | Cho phép bộ tracking tự pause khi phát hiện đứng yên. |

### State model của màn hình và sync

Các kiểu này không phải bảng Room; chúng gom dữ liệu để Compose render hoặc mô tả kết quả thao tác:

| Model | Trường / giá trị | Ý nghĩa |
|---|---|---|
| `HomeUiState` | `isLoading` | Home đang nạp dữ liệu hay không. |
| | `statistics`, `dailyStatistics` | Tổng hợp tuần và dữ liệu cho biểu đồ từng ngày. |
| | `posts` | Danh sách `HomePost` đang hiển thị. |
| `HomePost` | `post`, `workout` | Kết hợp nội dung chia sẻ với workout liên quan để dựng một mục feed. |
| `ProfileUiState` | `isLoading`, `statistics`, `workouts` | Trạng thái nạp, tổng thống kê và lịch sử workout. |
| | `goals`, `goalProgress` | Mục tiêu đang hoạt động và tiến độ theo goal ID. |
| | `settings`, `authState` | Cài đặt app và phiên tài khoản đang quan sát. |
| | `isSavingProfile`, `accountError`, `avatarImagePath` | Trạng thái cập nhật profile, lỗi tài khoản và ảnh avatar đã cache local. |
| `WorkoutDetailUiState` | `isLoading`, `workout`, `route`, `segments`, `post` | Dữ liệu cần để dựng chi tiết workout, bản đồ, các đoạn và post liên quan. |
| `AuthUiState` | `isLoading`, `isConfigured` | Trạng thái thao tác auth và Firebase đã cấu hình hay chưa. |
| | `user`, `error`, `info` | User vừa xác thực, thông báo lỗi và thông báo kết quả như gửi email đặt lại mật khẩu. |
| `SummaryActionState` | `isSaving`, `isCancelling`, `result` | Tiến trình lưu/hủy summary và kết quả cuối. |
| `SummarySaveResult` | `Synced`, `LocalOnly`, `Failed(reason)` | Phân biệt đồng bộ thành công, chỉ lưu local hoặc lỗi upload. |
| `RemoteWorkoutRecord` | `workout`, `route` | DTO nội bộ ghép metadata workout tải từ Firestore với các điểm route tải từ upload API. |

## 6. Room entities và database

`AppDatabase` dùng Room với database `kaiwalker.db`, schema version 3. Migrations hiện có: `1 -> 2` tạo bảng/index cho post; `2 -> 3` tạo bảng/index cho goal. DAO cung cấp truy vấn và cập nhật cho từng nhóm dữ liệu.

| Entity | Bảng | Các cột chính và ý nghĩa |
|---|---|---|
| `WorkoutEntity` | `workouts` | `id` là khóa chính; `ownerUserId` xác định chủ; `type`, `status`, `visibility`, `syncStatus` lưu enum dạng chuỗi; các cột title, thời điểm bắt đầu/kết thúc, active/pause duration, mốc active/pause hiện hành, khoảng cách và thời điểm cập nhật lưu dữ liệu workout. Có index theo `status` và `startedAtEpochMillis` để tìm phiên đang chạy/lịch sử. |
| `WorkoutSegmentEntity` | `workout_segments` | `id` là khóa chính; `workoutId` liên kết logic đến workout; `sequence` xác định thứ tự; thời điểm bắt đầu/kết thúc, duration và distance của segment. Có index theo workout và unique index `(workoutId, sequence)`. |
| `TrackPointEntity` | `track_points` | Khóa chính ghép `(workoutId, sequence)` bảo đảm thứ tự điểm duy nhất trong workout; chứa `segmentId`, tọa độ, altitude, accuracy, speed và timestamp. Có index theo workout và segment. |
| `PostEntity` | `posts` | `id` là khóa chính; lưu owner, workout liên quan, caption, image path, visibility, trạng thái sync và timestamp. Có index theo workout và thời gian tạo. |
| `GoalEntity` | `goals` | `id` là khóa chính; lưu owner/title, metric/type/period, target, ngày bắt đầu/kết thúc, reminder dạng các cột nullable, trạng thái active và timestamp. Có index theo owner và trạng thái active. |

Quan hệ giữa workout, segment, track point và post hiện được quản lý bằng ID ở DAO/repository; entity không khai báo SQL foreign key. Điều này giúp truy vấn linh hoạt nhưng yêu cầu thao tác xóa nhiều bảng được đặt trong transaction, như luồng hủy workout.

## 7. GPS, tính số liệu và khả năng phục hồi

### Thu thập và lọc GPS

`TrackingService` dùng Fused Location Provider với yêu cầu ưu tiên độ chính xác cao, chu kỳ danh nghĩa 2 giây, tối thiểu 1 giây và khoảng cách cập nhật tối thiểu 3 mét. Vị trí được kiểm tra trước khi cộng vào route:

1. Bỏ mẫu không có accuracy hoặc có sai số lớn hơn 50 m.
2. Tính khoảng cách từ mẫu hợp lệ gần nhất bằng Android `Location.distanceTo`.
3. Không cộng chuyển động nhỏ hơn `max(2 m, accuracy * 0.5)` để giảm nhiễu khi đứng yên.
4. Giới hạn tốc độ tối đa hợp lý theo hoạt động: 15 m/s cho chạy và 40 m/s cho đạp xe.
5. Nếu có tốc độ do thiết bị báo, đối chiếu với tốc độ tính từ khoảng cách/thời gian; loại mẫu có chênh lệch bất thường.
6. Chỉ điểm được chấp nhận mới tăng quãng đường và được lưu vào `track_points`.

Các ngưỡng này là heuristic lọc nhiễu, không thay thế chất lượng phần cứng GPS. Trong khu vực nhà cao tầng, trời quang kém hoặc thiết bị tiết kiệm pin, track vẫn có thể thiếu/chệch.

### Pause/resume và segment

- Khi pause, workout lưu trạng thái PAUSED, chốt `activeDurationMillis`, ghi mốc pause và đóng segment hiện tại.
- Khi resume, repository cộng thời gian pause, tạo segment mới và đặt lại điểm tham chiếu GPS gần nhất.
- Tách segment ngăn bản đồ nối thẳng hai điểm cách xa nhau qua thời gian người dùng nghỉ.
- Khi stop, workout được đánh dấu COMPLETED, ghi thời điểm kết thúc và đóng segment còn mở.

### Khôi phục sau process restart

Đây là điểm nâng cao quan trọng của dự án:

- Workout đang RECORDING/PAUSED, thời điểm active/pause, tổng khoảng cách, segment và từng track point được ghi vào Room trong quá trình sử dụng.
- Khi khởi động, `TrackingRepository.restore()` tìm workout chưa hoàn tất, đọc lại route/segment, khôi phục loại hoạt động, thời lượng, điểm cuối và số sequence tiếp theo.
- `MainActivity` kiểm tra trạng thái đã restore; nếu còn phiên hoạt động thì khởi động `TrackingService` trở lại.
- Service trả `START_STICKY`; nếu hệ thống tạo lại service với intent null, nhánh mặc định phục hồi dữ liệu và tiếp tục foreground khi phiên còn active.
- `onTaskRemoved()` giữ service ở foreground khi người dùng loại task khỏi màn hình recent apps.
- Nguồn phục hồi là database, không phụ thuộc vào việc ViewModel hoặc UI còn trong RAM.

Android vẫn có quyền dừng tiến trình. `START_STICKY` và foreground service cải thiện đáng kể khả năng tiếp tục sau khi process bị thu hồi hoặc task bị vuốt, nhưng không thể ngăn người dùng Force stop, một số chính sách tiết kiệm pin của hãng, lỗi hệ điều hành hoặc thiết bị tắt nguồn. Sau Force stop, Android thường không cho app tự chạy lại cho đến khi người dùng mở app.

## 8. Đăng nhập và đồng bộ dữ liệu

- Firebase Authentication cung cấp xác thực email/mật khẩu và phục hồi phiên.
- Firestore lưu metadata workout/post trong các collection con theo UID: `users/{uid}/workouts` và `users/{uid}/posts`.
- Route JSON và ảnh không được lưu trong Firestore document; chúng được gửi qua PHP upload API có xác thực Firebase ID token. Firestore giữ path để tải lại.
- Ảnh được chuẩn hóa trước khi tải: đọc EXIF rotation, thu nhỏ kích thước tối đa và mã hóa JPEG.
- WorkManager chỉ chạy sync khi có mạng (`NetworkType.CONNECTED`), dùng unique work và exponential backoff. Worker upload dữ liệu chưa đồng bộ rồi tải workout/post từ tài khoản về Room.
- Mục tiêu không tham gia luồng đồng bộ hiện tại; chúng nằm trong Room trên thiết bị.

Firestore rules hiện giới hạn đọc/ghi theo UID sở hữu. Storage rules cũng có trong repository, nhưng app hiện không dùng Firebase Storage cho file; `PhpUploadClient` là lớp thực hiện upload/download file.

## 9. Các use case tiêu biểu

### Use case 1: Ghi một buổi chạy ngoài trời

**Tác nhân:** Người dùng. **Điều kiện trước:** Dịch vụ vị trí bật; người dùng cấp quyền vị trí và notification khi hệ điều hành yêu cầu.

1. Người dùng mở tab Record, chọn Chạy bộ và bấm Bắt đầu.
2. UI gửi action đến `TrackingService`; service đưa notification lên foreground trước khi chạy tác vụ vị trí.
3. Repository tạo workout và segment đầu tiên trong Room, state đổi sang RECORDING.
4. Fused Location Provider gửi vị trí; repository loại mẫu sai số lớn/nhiễu, lưu điểm hợp lệ và cập nhật khoảng cách.
5. `StateFlow` phát số liệu mới; Compose cập nhật bản đồ, polyline, thời gian, pace/tốc độ và trạng thái GPS.
6. Người dùng bấm Kết thúc; service chốt dữ liệu, UI mở Summary để người dùng lưu hoặc hủy.

**Nhánh thay thế:** Nếu GPS bị tắt hoặc quyền bị từ chối, UI cho biết nguyên nhân và có đường dẫn đến cài đặt. Không có vị trí hợp lệ thì thời gian vẫn có thể chạy nhưng route/quãng đường không tăng tương ứng.

### Use case 2: Tạm dừng nghỉ rồi tiếp tục

1. Người dùng đang ghi hoạt động và bấm Tạm dừng trên màn hình hoặc notification.
2. Service ngừng cập nhật vị trí và timer; repository ghi trạng thái PAUSED, chốt thời gian active và đóng segment hiện tại.
3. Khi người dùng bấm Tiếp tục, repository tạo segment mới, cộng thời gian nghỉ và khởi động lại nhận GPS.
4. Các điểm trước và sau khi nghỉ vẫn thuộc cùng workout nhưng khác segment; bản đồ không nối qua khoảng dừng.
5. Thống kê pace trung bình chỉ dùng active duration, không tính thời gian pause.

### Use case 3: Mở lại app sau khi Android thu hồi process

1. Người dùng đang chạy; service và repository liên tục ghi workout/route vào Room.
2. Android thu hồi process do thiếu bộ nhớ. UI và các object trong RAM mất đi.
3. Nếu hệ thống khởi động lại service, `START_STICKY` khiến nhánh khôi phục đọc lại workout đang RECORDING/PAUSED.
4. Nếu người dùng mở lại app, `MainActivity` cũng gọi restore và khởi động foreground service khi database cho thấy còn phiên active.
5. Route, sequence, khoảng cách, loại hoạt động và thời lượng được phục hồi từ Room; sau khi có GPS mới, route tiếp tục được ghi.

**Giới hạn:** Force stop hoặc chính sách hệ thống đặc thù có thể ngăn service chạy lại. App không tuyên bố chống kill tuyệt đối.

### Use case 4: Hoàn tất và chia sẻ khi đã đăng nhập

1. Người dùng dừng workout và vào Summary.
2. App dựng route preview, đọc địa điểm gần điểm GPS đầu, hiển thị số liệu và cho nhập title/caption, chọn ảnh và visibility.
3. Khi lưu, workout title/visibility và post được ghi vào Room trước.
4. Nếu đã đăng nhập, ứng dụng gắn owner UID, gửi route/ảnh lên PHP API và metadata lên Firestore; trạng thái sync được cập nhật.
5. Home/chi tiết hiển thị dữ liệu local; worker có thể đồng bộ tài khoản và tải dữ liệu đã có trên cloud về Room.

**Nhánh thay thế:** Nếu chưa đăng nhập, workout/post vẫn nằm local. Nếu mạng/API lỗi, app giữ dữ liệu trên thiết bị và Summary báo lỗi để người dùng thử lại hoặc rời màn hình.

### Use case 5: Đặt mục tiêu tuần và nhận nhắc

1. Người dùng vào Profile, tạo mục tiêu khoảng cách/thời lượng/số buổi và nhập target.
2. App lưu `GoalEntity` trong Room; tiến độ được tính từ workout đã hoàn tất trong chu kỳ.
3. Người dùng chọn các ngày/giờ nhắc; `GoalReminderScheduler` tính lần nhắc tiếp theo theo múi giờ, rồi lên lịch unique work.
4. WorkManager chạy `GoalReminderWorker`, đọc tiến độ và cài đặt đơn vị, tạo notification nếu quyền notification còn hiệu lực.
5. Worker nối lịch cho lần nhắc tiếp theo.

**Giới hạn:** WorkManager là lịch không chính xác tuyệt đối; Android có thể trì hoãn vì tiết kiệm pin. Mục tiêu chưa đồng bộ giữa các thiết bị.

## 10. Đánh giá và giới hạn cần trình bày chính xác

### Điểm mạnh

- Tách vòng đời tracking khỏi màn hình Compose bằng foreground service.
- Dữ liệu được ghi local theo từng bước và có transaction cho các thao tác nhiều bảng.
- Có khôi phục phiên dựa trên Room thay vì chỉ lưu state giao diện.
- Có phân đoạn route khi pause/resume, lọc GPS theo accuracy, khoảng cách và tốc độ.
- Có notification action, WorkManager với constraint mạng/backoff, cache local và status đồng bộ.
- Model giữ đơn vị gốc, có domain model riêng với Room entity, giúp đổi đơn vị ở UI mà không làm biến dạng dữ liệu.

### Giới hạn/chú ý

- `WorkoutVisibility` được lưu nhưng Firestore rules chỉ cho chính UID đọc dữ liệu dưới `users/{uid}`. Chưa có quyền truy cập bài public/follower xuyên tài khoản, nên chưa có social feed công khai thực sự; Home hiện lấy bài từ local Room.
- Model `User` có avatar/name, nhưng code cập nhật hồ sơ Firebase Auth; chưa thấy luồng tạo và đồng bộ một tài liệu profile đầy đủ vào `users/{uid}` trên Firestore.
- Goal và GoalReminder hiện chỉ lưu local, không được tải/đẩy lên cloud.
- Cài đặt theme/km-miles/default activity/auto-pause lưu local theo thiết bị.
- Nhắc tập dùng WorkManager, phù hợp tác vụ nền bền vững nhưng không đảm bảo chạy đúng từng phút như exact alarm.
- Service không thể chống Force stop hoặc mọi giới hạn nền của hãng Android; cần kiểm thử thật khi khóa màn hình, vuốt task và bật tiết kiệm pin.
- Schema Room quản lý quan hệ bằng ID nhưng không khai báo foreign key. Cần giữ các thao tác xóa liên quan trong transaction và bổ sung migration khi thay đổi schema.
- Firestore rules hiện theo owner. Trước khi bật tính năng social cần thiết kế rules/query theo visibility/follower và kiểm thử quyền đọc/ghi.
- Google Maps API key được nạp từ Android resources; cần giới hạn key theo package, signing certificate và đúng APIs trong Google Cloud. Không đưa key hoặc Firebase credential vào báo cáo/repository công khai.
- Upload API là dịch vụ ngoài. Cần xác nhận xác thực token, giới hạn kích thước, quyền sở hữu file, thời hạn lưu và chính sách xóa dữ liệu ở phía server.
- Nhiều chuỗi tiếng Việt trong một số source file/README hiện bị lỗi mã hóa hiển thị dạng ký tự mojibake. Nên chuẩn hóa toàn bộ file sang UTF-8 và kiểm tra trực tiếp trên thiết bị trước khi nộp.
- Test hiện có tập trung vào format đơn vị, GoalProgress, lịch nhắc và nhận diện đường dẫn file API. Chưa có test tích hợp cho GPS thật, service restart, Room recovery, Firebase rules hoặc upload đầu cuối.

## 11. Kiểm thử và kết quả build

Đã chạy trong workspace:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --no-daemon
```

Kết quả: `BUILD SUCCESSFUL`. Unit test hiện có và debug APK đều hoàn thành. Build phát cảnh báo Gradle có API/tính năng deprecated; không làm build thất bại nhưng nên rà lại trước khi nâng Gradle lên major version tiếp theo.

Build thành công không thay thế kiểm thử trên thiết bị. Các hành vi GPS, permission, notification, process death, chính sách pin, bản đồ có API key, Firebase và PHP API cần được thử trên thiết bị Android thực với cấu hình môi trường hợp lệ.

## 12. Kết luận

KaiWalker là một đồ án Android native có phạm vi tốt và đã triển khai được luồng hoàn chỉnh cho hai loại hoạt động: bắt đầu ghi, theo dõi GPS nền, pause/resume, phục hồi dữ liệu, kết thúc, xem summary/chi tiết và lưu thống kê. Phần đáng nhấn mạnh khi thuyết trình là foreground service kết hợp Room: UI có thể bị hủy nhưng phiên tracking và route được lưu độc lập, rồi dựng lại khi app/service được tạo lại.

Khi trình bày phần online, nên mô tả đây là đồng bộ dữ liệu cá nhân qua Firebase Auth/Firestore và PHP upload API. Cần phân biệt rõ với mạng xã hội đầy đủ: visibility hiện là metadata, rules chưa mở truy cập chéo tài khoản; mục tiêu và cài đặt vẫn là dữ liệu local. Nêu rõ giới hạn này giúp báo cáo khớp với source và tạo cơ sở hợp lý cho hướng phát triển tiếp theo.

## 13. Tệp source tham chiếu

- [Models](app/src/main/java/com/nth/thechatptit/data/model)
- [Room entities, DAO và database](app/src/main/java/com/nth/thechatptit/data/local)
- [Tracking service và repository](app/src/main/java/com/nth/thechatptit/data/tracking)
- [Repositories](app/src/main/java/com/nth/thechatptit/data/repo)
- [Firebase/API sync và workers](app/src/main/java/com/nth/thechatptit/data/sync)
- [Profile, mục tiêu và cài đặt](app/src/main/java/com/nth/thechatptit/ui/profile)
- [Firestore rules](firestore.rules)
- [Storage rules](storage.rules)
