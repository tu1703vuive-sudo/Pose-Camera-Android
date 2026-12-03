# Pose Camera v2.0 — Android Native Edition

Ứng dụng Android viết bằng Kotlin + native Views (không dùng WebView/PWA). Android 10 (API 29) trở lên. CameraX, MediaPipe Tasks Vision 0.10.21 và model Lite. Không yêu cầu quyền Internet trong manifest; AI nằm trong APK **sau khi build thành công**. Model được tải trong bước Gradle, không tải khi mở app. Đây là bản mã nguồn chưa được biên dịch trong môi trường cung cấp.

## Cách 1 — GitHub Actions (không cần Android Studio)

1. Giải nén. Tạo repository mới tên `Pose-Camera-Android` (không ghi đè repo web Pose-Camera). Public hoặc Private đều được; repo Public dùng runner tiêu chuẩn miễn phí theo chính sách GitHub, Private phụ thuộc hạn mức tài khoản.
2. Tải nội dung bên trong thư mục dự án lên repo, bao gồm `app/`, các file Gradle và `.github/workflows/build-android.yml`. Nếu upload trên web không thấy thư mục ẩn `.github`, chọn Add file > Create new file, nhập `.github/workflows/build-android.yml`, dán toàn bộ nội dung file workflow rồi Commit. Có thể dùng Git để push toàn bộ.
3. Tab Actions > Build Pose Camera APK > Run workflow > Run workflow. Nếu Actions chưa bật, bật trước. Workflow tải JDK/Gradle/SDK và model Lite rồi chạy unit test, build debug APK, kiểm tra chữ ký và sự hiện diện của model trong APK.
4. Khi workflow xanh, mở run > Artifacts > Pose-Camera-v2.0-Android. Tải ZIP artifact, giải nén lấy `Pose-Camera-v2.0-Android.apk`. Nếu workflow đỏ, mở bước lỗi và xem log; chưa có APK để cài.
5. Chuyển APK vào máy Android, mở file, cho phép cài ứng dụng không rõ nguồn gốc từ trình quản lý file/trình duyệt đang sử dụng (chỉ khi tin tưởng file). Cấp quyền Camera khi mở app. Không cần CH Play.

APK debug được ký bởi debug key. GitHub Actions cố tái sử dụng debug key bằng cache; cache có thể hết hạn hoặc bị xóa. Không dùng cache làm kho khóa lâu dài. Nếu chữ ký khác, Android sẽ từ chối ghi đè: dùng cùng khóa ký hoặc gỡ ứng dụng cũ sau khi sao lưu dữ liệu. Ảnh đã lưu MediaStore thường vẫn còn, nhưng cài đặt/thumbnail app có thể mất. Với cập nhật lâu dài, giữ một keystore riêng tư và thiết lập ký release (chưa cấu hình trong bản này).

## Cách 2 — Windows

Cài Android Studio miễn phí, SDK Manager cài Android SDK Platform 35 và Android SDK Build-Tools 35.0.0. JDK 17+ (JDK tích hợp Android Studio). Nhấp đôi `Build-APK.bat`. Script tải Gradle 8.9 và xác minh SHA-256, chạy tests/build và verify APK. Hoặc mở thư mục trong Android Studio, chọn Gradle 8.9 nếu được yêu cầu, Sync rồi Build APK. Kết nối Internet cần thiết khi build lần đầu.

APK đầu ra `Pose-Camera-v2.0-Android.apk` (script) hoặc `app/build/outputs/apk/debug/app-debug.apk` (Gradle).

## Cách sử dụng

- Mặc định 9:16, chọn 3:4 hoặc 1:1 từ nút tỷ lệ. PreviewView/CameraX viewport dùng chung cho preview và ảnh xuất; độ phân giải thật tùy thiết bị.
- Nút Mẫu: chọn ảnh, opacity 0–100%, scale 25–400% giữ tỷ lệ, kéo ảnh, lật, khóa hoặc xóa. Khi khóa ảnh mẫu, chạm màn hình lấy nét và dùng hai ngón zoom camera.
- Zoom: chạm preset hoặc giữ/kéo ngang để mở thước cung ẩn. Chỉ hiện mức hỗ trợ từ CameraX; không giả định máy nào cũng có ống kính .5×/5×. Zoom cao có thể là zoom số của camera.
- Nút AI: mặc định tắt. Bật để nhận diện mẫu và camera. Vàng là mẫu, xanh là người thật. Điểm dùng hướng các đoạn xương 2D, không phải xác suất AI hoặc mức độ chính xác được hiệu chuẩn. Cần thấy đủ vai, hông, tay và chân. Có bật/tắt khung xương. Tự chụp là one-shot: bật trong menu AI sau khi mẫu nhận diện xong, giữ đúng dáng một giây, tự chụp hoặc đếm ngược. Tắt sau một ảnh, hủy đếm ngược nếu lệch dáng/mất người hoặc đổi camera/mở menu.
- Nút Giờ bật/tắt đếm ngược độc lập; menu flash/camera chọn 3/5/10 giây và EV nếu được hỗ trợ. Nút âm lượng cũng chụp. Flash tùy camera.
- Chụp ảnh bằng ImageCapture, ưu tiên chất lượng; không có lớp ảnh mẫu/lưới/xương trong ảnh xuất. Lưu thẳng MediaStore ở `DCIM/Pose Camera`, không bật ảnh review sau mỗi lần chụp. Thumbnail ở góc trái mở menu xem ảnh gốc, chia sẻ, xóa ảnh vừa chụp. Xóa có xác nhận vì ảnh đã được lưu Gallery.
- AI dùng ảnh preview thu nhỏ, inference trên luồng riêng, giới hạn nhịp ~4–5 lần/giây. Máy cũ có thể chậm hơn. Không xử lý AI khi đang xoay zoom hoặc app ở nền.

## Kiểm thử và giới hạn

- `PoseMath.kt` đã được biên dịch và chạy độc lập bằng Kotlin/JVM: 5 kiểm tra PASS (giống hệt 100, dịch/scale 100, sai tư thế 71, thiếu điểm trả null, lật hai lần khôi phục tọa độ).
- Unit tests tương ứng trong dự án để CI chạy lại. Chưa xác minh Gradle sync, Android compile, camera, Gallery, GPU, độ mượt hoặc MediaPipe runtime trên điện thoại thật vì môi trường thiếu SDK/Gradle và không tải được dependencies/model.
- Không bao gồm APK đã build, Gradle distribution, Android SDK hay model binary. Gradle tự tải model chính thức tại thời điểm build. Có thể tự đặt model vào `model/pose_landmarker_lite.task` trước khi build. Dung lượng APK phụ thuộc thư viện và ABI.
- Native Views thay Jetpack Compose để giảm số dependency và đơn giản hóa thao tác camera. Không triển khai HDR/RAW/Live Photo, không bảo đảm chất lượng như app camera hãng. Không có thư viện tư thế dựng sẵn, không Dropbox. Ảnh mẫu không được lưu qua các lần mở app (chọn lại khi cần).
- Sau khi build, kiểm tra thật: camera trước/sau, tỷ lệ file JPEG, zoom min/max và rung, tự chụp và hủy hẹn giờ, lưu Gallery, mở/xóa thumbnail, mở lại app, airplane mode, thiếu quyền, thiết bị Android 10 và máy có nhiều lens.

## Nguồn kỹ thuật
- CameraX: https://developer.android.com/media/camera/camerax/configuration
- LifecycleCameraController: https://developer.android.com/reference/androidx/camera/view/LifecycleCameraController
- MediaPipe Pose: https://ai.google.dev/edge/mediapipe/solutions/vision/pose_landmarker/android
- Model Lite: https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task
- AGP 8.7: https://developer.android.com/build/releases/agp-8-7-0-release-notes
