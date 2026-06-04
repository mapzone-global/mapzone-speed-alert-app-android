# Mapzone Speed Alert SDK — Android Integration Guide

> **Navigation SDK integration:** [maps.vietmap.vn](https://maps.vietmap.vn/).
> **Speed Alert SDK integration:** Contact Zalo OA [Mapzone Support](https://zalo.me/3189066936017422854)

---

## Introduction

The Mapzone Speed Alert SDK provides real-time speed alerts based on the device's GPS data. The SDK handles all the logic and returns results as **sign bitmap images** together with the **distance** to each upcoming alert point — the app only needs to receive and render that data on its UI.

The SDK supports two integration approaches:

| | Approach A | Approach B |
|---|---|---|
| **Description** | Standalone Speed Alert | Speed Alert + Navigation |
| **When to use** | You only need speed alerts, no turn-by-turn navigation | Your app has navigation features (route building) |
| **GPS accuracy** | Raw GPS from the device | GPS snapped to the route → more accurate |
| **Extra dependency** | None | Vietmap Navigation SDK |

---

## Table of Contents

1. [Common Setup](#1-common-setup)
2. [Approach A — Standalone Speed Alert](#2-approach-a--standalone-speed-alert)
3. [Approach B — Speed Alert with Navigation](#3-approach-b--speed-alert-with-navigation)
4. [Data Returned by the SDK](#4-data-returned-by-the-sdk)
5. [Alert Audio](#5-alert-audio)
6. [Lifecycle Management](#6-lifecycle-management)
7. [FAQ](#7-faq)

---

## 1. Common Setup

This section applies to **both** integration approaches.

### 1.1 Repository

Add JitPack to `settings.gradle.kts`:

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

**Approach A** — Speed Alert only:

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("com.github.mapzone-global:mapzone_speed_alert_android:2.0.0")
}
```

**Approach B** — Speed Alert + Navigation, add the Vietmap Navigation SDK:

```kotlin
dependencies {
    implementation("com.github.mapzone-global:mapzone_speed_alert_android:2.0.0")

    // Vietmap Maps SDK — renders the base map
    implementation("com.github.vietmap-company:maps-sdk-android:4.1.1")

    // Vietmap Navigation — navigation, SnapToRoute, LocationEngine
    implementation("com.github.vietmap-company:maps-sdk-navigation-android:2.6.5")
    implementation("com.github.vietmap-company:maps-sdk-navigation-ui-android:2.6.5")

    // Vietmap Services — route calculation API and GeoJSON/Turf utilities
    implementation("com.github.vietmap-company:vietmap-services-android:1.1.2")
    implementation("com.github.vietmap-company:vietmap-services-core:1.0.0")
    implementation("com.github.vietmap-company:vietmap-services-directions-models:1.0.1")
    implementation("com.github.vietmap-company:vietmap-services-turf-android:1.0.2")
    implementation("com.github.vietmap-company:vietmap-services-geojson-android:1.0.0")
}
```

### 1.3 API Key

The SDK requires the following credentials. Store them in `local.properties` and **do not commit this file**:

```properties
# local.properties

# Mapzone Speed Alert credentials (contact Zalo OA to obtain them)
SPEED_ALERT_BASE_URL=https://driving.map.zone
SPEED_ALERT_API_KEY_ID=your_api_key_id
SPEED_ALERT_API_KEY=your_api_key
APP_BUNDLE_ID=com.your.app.package   # must match applicationId
VEHICLE_ID=your_vehicle_id

# Vietmap Map key (only needed for Approach B or to display a map)
VIETMAP_API_KEY=your_vietmap_api_key
```

Expose the values to `BuildConfig` in `app/build.gradle.kts`:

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

<!-- Optional: keep GPS running while the screen is off -->
<uses-permission android:name="android.permission.WAKE_LOCK" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_LOCATION" />
```

`ACCESS_FINE_LOCATION` is a runtime permission — request it from the user before calling any GPS API.

---

## 2. Approach A — Standalone Speed Alert

Use this when your app has **no navigation feature**. The SDK takes raw GPS from the device and performs map-matching itself.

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
│      │  [Download zone data from server if needed]               │
│      ▼                                                           │
│  ② processGps(lat, lng, bearing, speedKmh, accuracy)            │
│      │  [Map-matching + sign lookup]                             │
│      │                                                           │
│      ├──► BitmapCallback.onBitmap(...)   ← sign UI               │
│      ├──► ReadyCallback.onReady(...)     ← engine ready          │
│      └──► ResultCallback.onResult(...)  ← error / success        │
│                                                                  │
└──────────────────────────────────────────────────────────────────┘
```

### Initialize ZoneNetworkManager

```java
ZoneNetworkManager manager = new ZoneNetworkManager(
    BuildConfig.SPEED_ALERT_BASE_URL,
    BuildConfig.SPEED_ALERT_API_KEY_ID,
    BuildConfig.SPEED_ALERT_API_KEY,
    BuildConfig.APP_BUNDLE_ID,   // must match applicationId
    BuildConfig.VEHICLE_ID,
    VehicleType.CAR.getValue(), // vehicle type (see the VehicleType table below)
    5,                          // number of seats
    1500.0                      // vehicle weight (kg)
);
```

### Register callbacks

```java
// Receive signs on every GPS tick (see section 4 for details)
manager.setBitmapCallback((currentBmp, speedStatus,
                           nextBmp, nextDist,
                           cameraBmp, cameraDist,
                           tollBmp, tollDist,
                           voiceWav) -> {
    // Update the UI with the received data
    // The entire callback runs on the main thread — you can update Views directly
});

// Know when the engine has finished loading zone data
manager.setReadyCallback((isReady, linkCount, alertCount) -> {
    if (isReady) {
        // Engine is ready, start displaying signs
    }
});

// Track errors (expired API key, network errors, etc.)
manager.setResultCallback((success, errorCode, errorMessage) -> {
    if (!success) {
        Log.w("SpeedAlert", "Error " + errorCode + ": " + errorMessage);
    }
});
```

### Feed GPS into the SDK

On every GPS update, call **two methods in order**:

```java
// Step 1: Report the location → the SDK downloads zone data if needed
//   speedKmh: speed in km/h (convert from location.getSpeed() * 3.6)
//   bearing:  heading (degrees, 0 = North)
manager.updateLocation(lat, lng, speedKmh, bearing);

// Step 2: Run map-matching and sign lookup
manager.processGps(lat, lng, bearing, speedKmh, accuracy);
```

> **Note:** Call both methods on every GPS frame. The SDK throttles network requests internally — calling at a high frequency (1–2 Hz) does not waste bandwidth.

### Stop and release

```java
manager.reset();  // Clear zone data, free native memory
```

---

## 3. Approach B — Speed Alert with Navigation

Use this when your app **already has, or wants to integrate, navigation**. When the vehicle follows a route, the GPS position is **snapped to the route** before being fed into the SDK — making map-matching more accurate, especially at intersections and parallel roads.

### Flow

```
┌──────────────────────────────────────────────────────────────────┐
│                                                                  │
│  GPS Hardware                                                    │
│      │                                                           │
│      ▼                                                           │
│  VietmapNavigation (route building + progress tracking)          │
│      │                                                           │
│      ▼  ProgressChangeListener.onProgressChange(location, progress)
│                                                                  │
│  SnapToRoute                                                     │
│  (snap raw GPS → point on the route)                             │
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

### Initialization

`ZoneNetworkManager` is initialized the same way as in Approach A. The difference lies in the **GPS source**:

```java
// Implement ProgressChangeListener from the Vietmap Navigation SDK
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

    // Vietmap Navigation calls this method after every GPS frame
    @Override
    public void onProgressChange(Location location, RouteProgress routeProgress) {
        // Snap the raw GPS onto the route
        Location snapped = snapEngine.getSnappedLocation(location, routeProgress);

        double speedKmh = location.hasSpeed() ? location.getSpeed() * 3.6 : 0.0;

        // Feed the snapped position into the Speed Alert SDK
        speedAlert.updateLocation(snapped.getLatitude(), snapped.getLongitude(),
                                  speedKmh, snapped.getBearing());
        speedAlert.processGps(snapped.getLatitude(), snapped.getLongitude(),
                              snapped.getBearing(), speedKmh, location.getAccuracy());
    }
}
```

### Building the route

See [Vietmap Navigation SDK integration](https://github.com/vietmap-company/maps-sdk-navigation-android/tree/v2.6.5) for how to call and start `VietmapNavigation`. The Speed Alert SDK is not involved in this process — it only consumes the data from `onProgressChange`.

---

## 4. Data Returned by the SDK

### BitmapCallback — the primary data

This is the most important callback; it provides all the information needed to render the speed-alert UI.

```
void onBitmap(
    Bitmap currentBmp,      // Speed-limit sign currently in effect at the current position
    int    speedStatus,     // Speed status (see the table below)
    Bitmap nextBmp,         // Next speed-limit sign ahead
    int    nextDistMeters,  // Distance (m) to the next sign
    Bitmap cameraBmp,       // Speed-camera sign ahead
    int    cameraDistMeters,// Distance (m) to the camera
    Bitmap tollBmp,         // Toll-booth sign ahead
    int    tollDistMeters,  // Distance (m) to the toll booth
    byte[] voiceWav         // Alert audio data (see section 5)
)
```

**Null rules:**
- Any `Bitmap` may be `null` — meaning there is no such object in the current area.
- When a `Bitmap` is `null`, the corresponding `distMeters` value is meaningless — ignore it.
- `currentBmp` has no `distMeters` (the sign applies right at the current position, so there is no distance).

**Meaning of `speedStatus`:**

| Value | Meaning | Suggested display |
|---------|---------|----------------|
| `0` | Within the speed limit | Normal-colored speedometer |
| `1` | Approaching the limit (within 5 km/h) | Yellow speedometer / mild warning |
| `2` | Exceeding the limit | Red speedometer / strong warning |

This callback runs on the **main thread** — update Views directly without `runOnUiThread`.

---

### ReadyCallback — engine state

```
void onReady(boolean isReady, int linkCount, int alertCount)
```

- `isReady = true`: The engine has finished loading data for the current area; you can start displaying signs.
- `linkCount`: Number of road links in the loaded zone (for debugging).
- `alertCount`: Number of signs / cameras / toll booths in the loaded zone.

> The engine automatically reloads data as the vehicle moves into a new area — `onReady` is called again after each successful load.

---

### ResultCallback — errors and zone-loading status

```
void onResult(boolean success, int errorCode, String errorMessage)
```

| `errorCode` | Cause |
|-------------|-------------|
| `0` | Success |
| `2003` | API key expired or invalid |
| `1001` | Invalid parameter |
| `3003` | Vehicle type not supported with this key |
| `< 0` | Network error or client-side data parsing error |

---

### VehicleType — vehicle types

```java
// Use the VehicleType enum provided by the SDK
import map.zone.speedalertsdk.VehicleType;

int vehicleTypeValue = VehicleType.CAR.getValue();
```

| Enum | Value | Description |
|------|---------|-------|
| `CAR` | `1` | Car |
| `MOTORCYCLE` | `2` | Motorcycle |
| `TRUCK` | `3` | Truck |
| `COACH` | `4` | Coach |
| `BUS` | `5` | Bus |
| `TAXI` | `6` | Taxi |
| `BICYCLE` | `7` | Bicycle |
| `PEDESTRIAN` | `8` | Pedestrian |
| `EMERGENCY` | `9` | Emergency vehicle |

`vehicleType` affects the applicable speed limit — trucks and coaches have different thresholds than passenger cars under Vietnamese traffic law.

---

## 5. Alert Audio

The SDK has a built-in audio playback system. **By default** (when no `VoiceCallback` is registered), the SDK automatically plays the WAV clips via `MediaPlayer`, prioritizing more important clips based on an internal priority value.

### `VoiceCallback` — new interface in version 2.0.0

Starting with **2.0.0**, `VoiceCallback` is an interface with **two** `onVoice` methods. The engine always calls the three-argument method; the single-argument method is a shorthand kept for backward compatibility.

```java
public interface VoiceCallback {
    // Required — receives the raw WAV data
    void onVoice(byte[] wavBytes);

    // Default method — carries the trigger & priority info.
    // The default implementation just calls onVoice(wavBytes), ignoring trigger/priority.
    default void onVoice(byte[] wavBytes, int trigger, int priority) {
        onVoice(wavBytes);
    }
}
```

| Parameter | Meaning |
|---------|---------|
| `wavBytes` | A complete WAV file (with a RIFF header). |
| `trigger` | A code for the kind of event that triggered the audio (overspeed, approaching camera, toll booth, …). |
| `priority` | The clip's priority — **a larger number means higher priority**. Used to decide whether a new clip may interrupt the currently playing one. |

> **Audio format:** `wavBytes` is a complete WAV file with a RIFF header — **read the sample rate / channel count / bit depth from the header** instead of assuming a fixed format. See `VoiceUtils` in the sample app for how to parse the header and play through `AudioTrack` with priority-based interruption.

> Once a `VoiceCallback` is registered, the SDK's built-in player (`MediaPlayer`) stops working — your app is responsible for playing the audio.

---

## 6. Lifecycle Management

`ZoneNetworkManager` does not bind to the Android lifecycle automatically — the app must manage it manually:

```java
public class MyActivity extends AppCompatActivity {

    private ZoneNetworkManager speedAlert;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        speedAlert = new ZoneNetworkManager(/* credentials, vehicleType, seats, weight */);
        speedAlert.setBitmapCallback(/* ... */);
        speedAlert.setReadyCallback(/* ... */);
        // Start feeding GPS (see Approach A or B)
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        speedAlert.reset();  // Stop the engine and free native memory
    }
}
```

**Lifecycle management methods:**

| Method | When to call |
|--------|-------------|
| `new ZoneNetworkManager(...)` | When the Activity/Service is created |
| `reset()` | At the end of a session, when changing vehicle type, or in `onDestroy()` |
| Change vehicleType | Create a new `ZoneNetworkManager` instance with the new parameters, and call `reset()` on the old instance |

---

## 7. FAQ

**Q: `onReady` is never called?**
Check: (1) the device has an Internet connection, (2) `APP_BUNDLE_ID` matches the `applicationId` in `build.gradle.kts`, (3) `SPEED_ALERT_API_KEY_ID` and `SPEED_ALERT_API_KEY` are correct — also check the error code from `ResultCallback`.

**Q: Need to change the vehicle type at runtime?**
Call `reset()` on the old instance, then create a new `ZoneNetworkManager` with the updated `vehicleType` and re-register the callbacks.

**Q: The app already has its own GPS — do I need to use Vietmap's LocationEngine?**
Not required. Any GPS source works — just call `updateLocation()` and then `processGps()` with the corresponding coordinate data.


---

## Contact
- **Vietmap Navigation SDK & Maps:** [maps.vietmap.vn](https://maps.vietmap.vn/)
- **Support:** [Zalo OA](https://zalo.me/3189066936017422854)
