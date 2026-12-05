# iOS Liquid Glass Keyboard (Android)

Bàn phím Android siêu gọn nhẹ (~50–80 KB khi build Release), không thư viện ngoài, mô phỏng giao diện iPhone với hiệu ứng kính lỏng (Liquid Glass).

## Tính năng
- **Siêu nhẹ**: Viết bằng Java thuần Android SDK (`InputMethodService` + `Canvas`), bật `minifyEnabled` & `shrinkResources`.
- **Giao diện & Font iPhone**: Tỉ lệ phím chuẩn iOS (`10-9-7` + hàng dưới `123 / 🌐 / Space / return`), tự động đổi nhãn `search / send / go / next / done`, nhấn giữ nguyên âm (`a, e, o, u, i, y, d`) để gõ dấu tiếng Việt, chạm đúp Space để thêm `. `, giữ Space để kéo con trỏ (Trackpad).
- **Font SF Pro**: Mặc định dùng font hệ thống tối ưu `letterSpacing = -0.02`. Nếu muốn y chang 100% font Apple, chép 2 file `SF-Pro-Display-Regular.ttf` và `SF-Pro-Display-Medium.ttf` vào thư mục `app/src/main/assets/fonts/` trước khi build.
- **Hiệu ứng kính lỏng (Liquid Glass)**: Nền mờ trong suốt (hỗ trợ `FLAG_BLUR_BEHIND` trên Android 12+), viền khúc xạ ánh sáng (specular rim gradient), ánh sáng loang theo điểm chạm và tự đổi Light/Dark mode.

## Cách build ra file `.apk`
1. **Cách nhanh (không cần cài Android Studio)**: Upload thư mục này lên một repo GitHub -> vào tab **Actions** -> chạy workflow **Build iOS Liquid Glass Keyboard APK** -> tải file `.apk` ở mục **Artifacts**.
2. **Trên máy tính (Android Studio / Gradle)**: Mở thư mục bằng Android Studio và chọn **Build > Build Bundle(s) / APK(s) > Build APK(s)**, hoặc chạy `gradle assembleDebug`.

## Kích hoạt sau khi cài APK
Vào **Cài đặt > Hệ thống > Ngôn ngữ & nhập liệu > Bàn phím trên màn hình > Quản lý bàn phím** -> bật **iOS Liquid Glass**.
