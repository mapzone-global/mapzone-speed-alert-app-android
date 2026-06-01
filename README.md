# Mapzone Speed Alert SDK — Android Integration Guide

> **Tích hợp Navigation SDK:** [maps.vietmap.vn](https://maps.vietmap.vn/).
> **Tích hợp Speed Alert SDK:** Liên hệ Zalo OA [Mapzone Support](https://zalo.me/3189066936017422854)

---

## Giới thiệu

Mapzone Speed Alert SDK cung cấp khả năng cảnh báo tốc độ theo thời gian thực dựa trên dữ liệu GPS của thiết bị. SDK xử lý toàn bộ logic sau đó trả về kết quả dưới dạng **ảnh bitmap biển báo** cùng **khoảng cách** đến mỗi điểm cảnh báo phía trước — ứng dụng chỉ cần nhận và hiển thị dữ liệu đó lên UI.

SDK hỗ trợ hai hướng tích hợp:

| | Hướng A | Hướng B |
|---|---|---|
| **Mô tả** | Speed Alert độc lập | Speed Alert + Navigation |
| **Khi nào dùng** | Chỉ cần cảnh báo tốc độ, không cần dẫn đường | Ứng dụng có chức năng điều hướng (xây dựng tuyến đường) |
| **Độ chính xác GPS** | GPS thô từ thiết bị | GPS đã snap về tuyến đường → chính xác hơn |
| **Dependency bổ sung** | Không | Vietmap Navigation SDK |

---

## Mục lục

1. [Cài đặt chung](#1-cài-đặt-chung)
2. [Hướng A — Speed Alert độc lập](#2-hướng-a--speed-alert-độc-lập)
3. [Hướng B — Speed Alert kết hợp Navigation](#3-hướng-b--speed-alert-kết-hợp-navigation)
4. [Dữ liệu SDK trả về](#4-dữ-liệu-sdk-trả-về)
5. [Âm thanh cảnh báo](#5-âm-thanh-cảnh-báo)
6. [Quản lý vòng đời](#6-quản-lý-vòng-đời)
7. [Câu hỏi thường gặp](#7-câu-hỏi-thường-gặp)

---

## 1. Cài đặt chung

Phần này áp dụng cho **cả hai hướng** tích hợp.

### 1.1 Repository

Thêm JitPack vào `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

### 1.2 Dependency

**Hướng A** — chỉ cần Speed Alert:

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("com.github.mapzone-global:mapzone_speed_alert_android:1.0.0")
}
```

**Hướng B** — Speed Alert + Navigation, thêm Vietmap Navigation SDK:

```kotlin
dependencies {
    implementation("com.github.mapzone-global:mapzone_speed_alert_android:1.0.0")

    // Vietmap Maps SDK — hiển thị bản đồ nền
    implementation("com.github.vietmap-company:maps-sdk-android:4.1.1")

    // Vietmap Navigation — điều hướng, SnapToRoute, LocationEngine
    implementation("com.github.vietmap-company:maps-sdk-navigation-android:2.6.5")
    implementation("com.github.vietmap-company:maps-sdk-navigation-ui-android:2.6.5")

    // Vietmap Services — gọi API tính tuyến đường và các tiện ích GeoJSON/Turf
    implementation("com.github.vietmap-company:vietmap-services-android:1.1.2")
    implementation("com.github.vietmap-company:vietmap-services-core:1.0.0")
    implementation("com.github.vietmap-company:vietmap-services-directions-models:1.0.1")
    implementation("com.github.vietmap-company:vietmap-services-turf-android:1.0.2")
    implementation("com.github.vietmap-company:vietmap-services-geojson-android:1.0.0")
}
```

### 1.3 API Key

SDK cần các thông tin xác thực sau. Lưu trong `local.properties` và **không commit file này**:

```properties
# local.properties

# Mapzone Speed Alert credentials (liên hệ Zalo OA để lấy)
SPEED_ALERT_BASE_URL=https://driving.map.zone
SPEED_ALERT_API_KEY_ID=your_api_key_id
SPEED_ALERT_API_KEY=your_api_key
APP_BUNDLE_ID=com.your.app.package   # phải khớp với applicationId
VEHICLE_ID=your_vehicle_id

# Vietmap Map key (chỉ cần nếu dùng Hướng B hoặc hiển thị bản đồ)
VIETMAP_API_KEY=your_vietmap_api_key
```

Đọc giá trị vào `BuildConfig` trong `app/build.gradle.kts`:

```kotlin
android {
    defaultConfig {
        buildConfigField("String", "SPEED_ALERT_BASE_URL",   "\"${prop("SPEED_ALERT_BASE_URL", "https://driving.map.zone")}\"")
        buildConfigField("String", "SPEED_ALERT_API_KEY_ID", "\"${prop("SPEED_ALERT_API_KEY_ID")}\"")
        buildConfigField("String", "SPEED_ALERT_API_KEY",    "\"${prop("SPEED_ALERT_API_KEY")}\"")
        buildConfigField("String", "APP_BUNDLE_ID",  "\"${prop("APP_BUNDLE_ID")}\"")
        buildConfigField("String", "VEHICLE_ID", "\"${prop("VEHICLE_ID")}\"")
    }
    buildFeatures { buildConfig = true }
}
```

### 1.4 Permissions

```xml
<!-- AndroidManifest.xml -->
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

<!-- Tùy chọn: giữ GPS chạy khi màn hình tắt -->
<uses-permission android:name="android.permission.WAKE_LOCK" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_LOCATION" />
```

`ACCESS_FINE_LOCATION` là runtime permission — yêu cầu người dùng cấp quyền trước khi gọi bất kỳ API GPS nào.

---

## 2. Hướng A — Speed Alert độc lập

Dùng khi ứng dụng **không có chức năng điều hướng**. SDK nhận GPS thô từ thiết bị và tự xử lý map-matching.

### Flow

```
┌──────────────────────────────────────────────────────────────────┐
│                                                                  │
│  GPS Hardware                                                    │
│      │                                                           │
│      ▼                                                           │
│  LocationEngine (Android / Vietmap)                              │
│      │  lat, lng, speed (m/s), bearing, accuracy                 │
│      ▼                                                           │
│  ① updateLocation(lat, lng, speedKmh, bearing)                  │
│      │  [Tải zone data từ server nếu cần]                        │
│      ▼                                                           │
│  ② processGps(lat, lng, bearing, speedKmh, accuracy)            │
│      │  [Map-matching + tra cứu biển báo]                        │
│      │                                                           │
│      ├──► BitmapCallback.onBitmap(...)   ← giao diện biển báo    │
│      ├──► ReadyCallback.onReady(...)     ← engine sẵn sàng       │
│      └──► ResultCallback.onResult(...)  ← lỗi / thành công       │
│                                                                  │
└──────────────────────────────────────────────────────────────────┘
```

### Khởi tạo ZoneNetworkManager

```java
ZoneNetworkManager manager = new ZoneNetworkManager(
    BuildConfig.SPEED_ALERT_BASE_URL,
    BuildConfig.SPEED_ALERT_API_KEY_ID,
    BuildConfig.SPEED_ALERT_API_KEY,
    BuildConfig.APP_BUNDLE_ID,   // phải khớp applicationId
    BuildConfig.VEHICLE_ID,
    VehicleType.CAR.getValue(), // loại xe (xem bảng VehicleType bên dưới)
    5,                          // số ghế
    1500.0                      // khối lượng xe (kg)
);
```

### Đăng ký callback

```java
// Nhận biển báo mỗi GPS tick (xem chi tiết tại mục 4)
manager.setBitmapCallback((currentBmp, speedStatus,
                           nextBmp, nextDist,
                           cameraBmp, cameraDist,
                           tollBmp, tollDist,
                           voiceWav) -> {
    // Cập nhật UI với dữ liệu nhận được
    // Toàn bộ callback chạy trên main thread — có thể update View trực tiếp
});

// Biết khi nào engine đã tải xong dữ liệu vùng
manager.setReadyCallback((isReady, linkCount, alertCount) -> {
    if (isReady) {
        // Engine sẵn sàng, bắt đầu hiển thị biển báo
    }
});

// Theo dõi lỗi (hết hạn API key, lỗi mạng, v.v.)
manager.setResultCallback((success, errorCode, errorMessage) -> {
    if (!success) {
        Log.w("SpeedAlert", "Lỗi " + errorCode + ": " + errorMessage);
    }
});
```

### Feed GPS vào SDK

Mỗi lần nhận cập nhật GPS, gọi **hai method theo thứ tự**:

```java
// Bước 1: Thông báo vị trí → SDK tải zone data nếu cần
//   speedKmh: tốc độ km/h (chuyển từ location.getSpeed() * 3.6)
//   bearing:  hướng di chuyển (degrees, 0 = Bắc)
manager.updateLocation(lat, lng, speedKmh, bearing);

// Bước 2: Chạy map-matching và tra cứu biển báo
manager.processGps(lat, lng, bearing, speedKmh, accuracy);
```

> **Lưu ý:** Gọi cả hai method với mỗi frame GPS. SDK tự throttle request mạng bên trong — việc gọi ở tần suất cao (1–2 Hz) không gây tốn bandwidth.

### Dừng và giải phóng

```java
manager.reset();  // Xóa zone data, giải phóng bộ nhớ native
```

---

## 3. Hướng B — Speed Alert kết hợp Navigation

Dùng khi ứng dụng **đã có hoặc muốn tích hợp điều hướng**. Khi xe bám theo một tuyến đường, vị trí GPS được **snap về tuyến** trước khi đưa vào SDK — giúp map-matching chính xác hơn, đặc biệt ở các giao lộ và đường song song.

### Flow

```
┌──────────────────────────────────────────────────────────────────┐
│                                                                  │
│  GPS Hardware                                                    │
│      │                                                           │
│      ▼                                                           │
│  VietmapNavigation (xây dựng tuyến + theo dõi tiến trình)        │
│      │                                                           │
│      ▼  ProgressChangeListener.onProgressChange(location, progress)
│                                                                  │
│  SnapToRoute                                                     │
│  (snap GPS thô → điểm trên tuyến đường)                          │
│      │  snappedLat, snappedLng, snappedBearing                   │
│      ▼                                                           │
│  ① updateLocation(snappedLat, snappedLng, speedKmh, bearing)    │
│      │                                                           │
│      ▼                                                           │
│  ② processGps(snappedLat, snappedLng, bearing, speedKmh, acc)   | 
│      │                                                           │
│      ├──► BitmapCallback.onBitmap(...)                           │
│      ├──► ReadyCallback.onReady(...)                             │
│      └──► ResultCallback.onResult(...)                           │
│                                                                  │
└──────────────────────────────────────────────────────────────────┘
```

### Khởi tạo

`ZoneNetworkManager` được khởi tạo giống Hướng A. Điểm khác biệt nằm ở **nguồn GPS**:

```java
// Implement ProgressChangeListener từ Vietmap Navigation SDK
public class MyNavigationActivity extends AppCompatActivity
        implements ProgressChangeListener {

    private ZoneNetworkManager speedAlert;
    private SnapToRoute snapEngine = new SnapToRoute();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        speedAlert = new ZoneNetworkManager(/* credentials */);
        speedAlert.setBitmapCallback(/* ... */);
        speedAlert.setReadyCallback(/* ... */);
    }

    // Vietmap Navigation gọi method này sau mỗi frame GPS
    @Override
    public void onProgressChange(Location location, RouteProgress routeProgress) {
        // Snap GPS thô về tuyến đường
        Location snapped = snapEngine.getSnappedLocation(location, routeProgress);

        double speedKmh = location.hasSpeed() ? location.getSpeed() * 3.6 : 0.0;

        // Feed vị trí đã snap vào Speed Alert SDK
        speedAlert.updateLocation(snapped.getLatitude(), snapped.getLongitude(),
                                  speedKmh, snapped.getBearing());
        speedAlert.processGps(snapped.getLatitude(), snapped.getLongitude(),
                              snapped.getBearing(), speedKmh, location.getAccuracy());
    }
}
```

### Xây dựng tuyến đường

Tham khảo [Tích hợp Vietmap Navigation SDK](https://github.com/vietmap-company/maps-sdk-navigation-android/tree/v2.6.5) để biết cách gọi và khởi động `VietmapNavigation`. Speed Alert SDK không tham gia vào quá trình này — nó chỉ nhận dữ liệu từ `onProgressChange`.

---

## 4. Dữ liệu SDK trả về

### BitmapCallback — dữ liệu chính

Đây là callback quan trọng nhất, cung cấp toàn bộ thông tin để hiển thị giao diện cảnh báo tốc độ.

```
void onBitmap(
    Bitmap currentBmp,      // Biển tốc độ đang áp dụng tại vị trí hiện tại
    int    speedStatus,     // Trạng thái tốc độ (xem bảng bên dưới)
    Bitmap nextBmp,         // Biển tốc độ tiếp theo phía trước
    int    nextDistMeters,  // Khoảng cách (m) đến biển tiếp theo
    Bitmap cameraBmp,       // Biển camera tốc độ phía trước
    int    cameraDistMeters,// Khoảng cách (m) đến camera
    Bitmap tollBmp,         // Biển trạm thu phí phía trước
    int    tollDistMeters,  // Khoảng cách (m) đến trạm thu phí
    byte[] voiceWav         // Dữ liệu âm thanh cảnh báo (xem mục 5)
)
```

**Quy tắc null:**
- Bất kỳ `Bitmap` nào có thể là `null` — nghĩa là không có đối tượng đó trong khu vực hiện tại.
- Khi `Bitmap` là `null` thì giá trị `distMeters` tương ứng không có nghĩa — bỏ qua.
- `currentBmp` không có `distMeters` (biển đang áp dụng ngay tại vị trí, không có khoảng cách).

**Ý nghĩa `speedStatus`:**

| Giá trị | Ý nghĩa | Gợi ý hiển thị |
|---------|---------|----------------|
| `0` | Đang trong giới hạn tốc độ | Đồng hồ tốc độ màu bình thường |
| `1` | Sắp chạm ngưỡng (trong vòng 5 km/h) | Đồng hồ màu vàng / cảnh báo nhẹ |
| `2` | Đang vượt quá giới hạn | Đồng hồ màu đỏ / cảnh báo mạnh |

Callback này chạy trên **main thread** — cập nhật View trực tiếp mà không cần `runOnUiThread`.

---

### ReadyCallback — trạng thái engine

```
void onReady(boolean isReady, int linkCount, int alertCount)
```

- `isReady = true`: Engine đã tải xong dữ liệu cho khu vực hiện tại, có thể bắt đầu hiển thị biển báo.
- `linkCount`: Số đoạn đường trong zone đã tải (dùng để debug).
- `alertCount`: Số biển báo / camera / trạm thu phí trong zone đã tải.

> Engine tự động tải lại dữ liệu khi xe di chuyển sang vùng mới — `onReady` sẽ được gọi lại sau mỗi lần tải thành công.

---

### ResultCallback — lỗi và trạng thái tải zone

```
void onResult(boolean success, int errorCode, String errorMessage)
```

| `errorCode` | Nguyên nhân |
|-------------|-------------|
| `0` | Thành công |
| `2003` | API key hết hạn hoặc không hợp lệ |
| `1001` | Tham số không hợp lệ |
| `3003` | Loại xe không được hỗ trợ với key này |
| `< 0` | Lỗi mạng hoặc parse dữ liệu phía client |

---

### VehicleType — loại xe

```java
// Sử dụng enum VehicleType có sẵn trong SDK
import map.zone.speedalertsdk.VehicleType;

int vehicleTypeValue = VehicleType.CAR.getValue();
```

| Enum | Giá trị | Mô tả |
|------|---------|-------|
| `CAR` | `1` | Xe ô tô |
| `MOTORCYCLE` | `2` | Xe mô tô |
| `TRUCK` | `3` | Xe tải |
| `COACH` | `4` | Xe khách |
| `BUS` | `5` | Xe bus |
| `TAXI` | `6` | Xe taxi |
| `BICYCLE` | `7` | Xe đạp |
| `PEDESTRIAN` | `8` | Người đi bộ |
| `EMERGENCY` | `9` | Xe ưu tiên |

`vehicleType` ảnh hưởng đến giới hạn tốc độ áp dụng — xe tải, xe khách có ngưỡng khác xe con theo luật giao thông Việt Nam.

---

## 5. Âm thanh cảnh báo

SDK tích hợp sẵn hệ thống phát âm thanh. **Mặc định** (khi không đăng ký `VoiceCallback`), SDK tự động phát các clip WAV qua `MediaPlayer` theo hàng đợi tuần tự.

**Khi nào cần tự xử lý âm thanh:**

```java
// Đăng ký VoiceCallback chỉ khi ứng dụng cần tùy chỉnh audio engine,
// mix âm thanh với nguồn khác, hoặc điều kiện hóa việc phát âm
manager.setVoiceCallback(wavBytes -> {
    // wavBytes là dữ liệu PCM 16-bit LE, mono, 22050 Hz
    // Ứng dụng của bạn sẽ chịu trách nhiệm phát âm thanh khi đăng ký callback này
});
```

> Sau khi đăng ký `VoiceCallback`, built-in `MediaPlayer` của SDK ngừng hoạt động. Pass `null` để khôi phục hành vi mặc định.

---

## 6. Quản lý vòng đời

`ZoneNetworkManager` không tự liên kết với vòng đời Android — ứng dụng cần quản lý thủ công:

```java
public class MyActivity extends AppCompatActivity {

    private ZoneNetworkManager speedAlert;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        speedAlert = new ZoneNetworkManager(/* credentials, vehicleType, seats, weight */);
        speedAlert.setBitmapCallback(/* ... */);
        speedAlert.setReadyCallback(/* ... */);
        // Bắt đầu feed GPS (xem Hướng A hoặc B)
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        speedAlert.reset();  // Dừng engine và giải phóng bộ nhớ native
    }
}
```

**Các method quản lý vòng đời:**

| Method | Khi nào gọi |
|--------|-------------|
| `new ZoneNetworkManager(...)` | Khi Activity/Service khởi tạo |
| `reset()` | Khi kết thúc phiên, đổi loại xe, hoặc `onDestroy()` |
| Đổi vehicleType | Tạo instance `ZoneNetworkManager` mới với thông số mới, gọi `reset()` trên instance cũ |

---

## 7. Vấn đề thường gặp

**Q: `onReady` không bao giờ được gọi?**
Kiểm tra: (1) thiết bị có kết nối Internet, (2) `APP_BUNDLE_ID` khớp với `applicationId` trong `build.gradle.kts`, (3) `SPEED_ALERT_API_KEY_ID` và `SPEED_ALERT_API_KEY` đúng — xem thêm error code từ `ResultCallback`.

**Q: Cần thay đổi loại xe trong lúc đang chạy?**
Gọi `reset()` trên instance cũ, sau đó tạo `ZoneNetworkManager` mới với `vehicleType` cập nhật và đăng ký lại callback.

**Q: App đã có GPS riêng, có cần dùng LocationEngine của Vietmap không?**
Không bắt buộc. Bất kỳ nguồn GPS nào đều dùng được — chỉ cần gọi `updateLocation()` rồi `processGps()` với dữ liệu tọa độ tương ứng.


---

## Liên hệ
- **Vietmap Navigation SDK & Maps:** [maps.vietmap.vn](https://maps.vietmap.vn/)
- **Hỗ trợ:** [Zalo OA](https://zalo.me/3189066936017422854)
- **Tham khảo:** [Source](https://github.com/vietmap/MapzoneSpeedAlert-Demo)
