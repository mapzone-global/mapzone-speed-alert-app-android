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
    implementation("com.github.mapzone-global:mapzone_speed_alert_android:2.0.2")
}
```

**Approach B** — Speed Alert + Navigation, add the Vietmap Navigation SDK:

```kotlin
dependencies {
    implementation("com.github.mapzone-global:mapzone_speed_alert_android:2.0.2")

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

### 1.3 Application ID

Change the `applicationId` in `app/build.gradle.kts` to the package name you registered (contact [Zalo OA](https://zalo.me/3189066936017422854) to register one) — the default `com.mapzone.speedalert` of this sample app will **not** be authorized:

```kotlin
android {
    defaultConfig {
        applicationId = "com.your.registered.package"   // registered with Vietmap
    }
}
```

### 1.4 API Key

The SDK requires the following credentials. Store them in `local.properties` and **do not commit this file**:

```properties
# local.properties

# Mapzone Speed Alert credentials (contact Zalo OA to obtain them)
BASE_URL=https://driving.map.zone
SPEED_ALERT_API_KEY_ID=your_api_key_id
SPEED_ALERT_API_KEY=your_api_key
VEHICLE_ID=your_vehicle_id

# Vietmap keys (only needed for Approach B or to display a map)
VIETMAP_API_KEY=your_vietmap_api_key   # routing / search
VIETMAP_MAP_KEY=your_vietmap_map_key   # map tiles & style
```

Expose the values to `BuildConfig` in `app/build.gradle.kts`:

```kotlin
android {
    defaultConfig {
        buildConfigField("String", "BASE_URL",               "\"${env("BASE_URL", "https://driving.map.zone")}\"")
        buildConfigField("String", "SPEED_ALERT_API_KEY_ID", "\"${env("SPEED_ALERT_API_KEY_ID")}\"")
        buildConfigField("String", "SPEED_ALERT_API_KEY",    "\"${env("SPEED_ALERT_API_KEY")}\"")
        buildConfigField("String", "VEHICLE_ID",             "\"${env("VEHICLE_ID")}\"")
        buildConfigField("String", "VIETMAP_API_KEY",        "\"${env("VIETMAP_API_KEY")}\"")
        buildConfigField("String", "VIETMAP_MAP_KEY",        "\"${env("VIETMAP_MAP_KEY")}\"")
    }
    buildFeatures { buildConfig = true }
}
```

Where `env()` reads `local.properties` first and falls back to an environment variable:

```kotlin
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun env(key: String, default: String = ""): String =
    (localProps.getProperty(key) ?: System.getenv(key) ?: default)
```

### 1.5 Permissions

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
│      │  lat, lng, speed (m/s), bearing, accuracy, time           │
│      ▼                                                           │
│  ① updateLocation(lat, lng, speedKmh, bearing)                  │
│      │  [Download zone data from server if needed]               │
│      ▼                                                           │
│  ② processGps(lat, lng, bearing, speedKmh, accuracy, fixTime)   │
│      │  [Map-matching + sign lookup]                             │
│      │                                                           │
│      ├──► BitmapCallback.onBitmap(...)          ← speed / camera │
│      │                                            / toll signs   │
│      ├──► StopRestrictionCallback               ← no stopping    │
│      ├──► AccessRestrictionCallback             ← road closed    │
│      ├──► BuildupAreaCallback                   ← built-up area  │
│      ├──► VoiceCallback.onVoice(...)            ← alert audio    │
│      ├──► ReadyCallback.onReady(...)            ← engine ready   │
│      └──► ResultCallback.onResult(...)          ← error/success  │
│                                                                  │
└──────────────────────────────────────────────────────────────────┘
```

### Initialize ZoneNetworkManager

Since **2.0.x** the manager is created with the **no-argument constructor** and configured afterwards through `configure()`. The bundle ID is no longer a parameter — the SDK resolves it from the running application (see 1.3).

```java
ZoneNetworkManager manager = new ZoneNetworkManager();

manager.configure(
    BuildConfig.BASE_URL,
    BuildConfig.SPEED_ALERT_API_KEY_ID,
    BuildConfig.SPEED_ALERT_API_KEY,
    BuildConfig.VEHICLE_ID,
    VehicleType.CAR.getValue(), // vehicle type (see the VehicleType table below)
    5,                          // number of seats
    1500.0                      // vehicle weight (kg)
);

// Optional — write the native engine log to a file for troubleshooting
manager.setLogFilePath(new File(getFilesDir(), "mapzone_native.log").getAbsolutePath());
```

> `configure()` must be called before the first `updateLocation()`. To change the vehicle type / seats / weight, call `reset()` and then `configure()` again with the new values.
>
> `configure()` throws `IllegalStateException` if the SDK cannot resolve the host `applicationId` — this happens when the SDK is used from a secondary process (`android:process`) with no default process running. The weight is sent as a whole number of kilograms (the fractional part is dropped).

### Register callbacks

All callbacks are dispatched on the **main thread**, so Views can be updated directly.

```java
// ① Speed-limit / camera / toll signs — the primary callback (see section 4)
manager.setBitmapCallback((currentBmp, speedStatus,
                           nextBmp, nextDist,
                           cameraBmp, cameraDist,
                           tollBmp, tollDist,
                           voiceWav) -> {
    // Update the UI with the received data
});

// ② Prohibition / advisory signs — new in 2.0.x, three independent callbacks.
//    Each one owns its own UI slot: they can all be active at the same time
//    (e.g. inside a built-up area on a no-stopping segment).
//    · bitmap == null or kind == KIND_NONE → hide that slot (not an error;
//      a non-zero kind with a null bitmap means the sign has no artwork yet)
//    · distanceMeters == 0 → you are already on that segment; show the sign
//      without a distance. > 0 → the segment starts that far ahead.
manager.setStopRestrictionCallback((bitmap, kind, distanceMeters) -> {
    // kind: StopRestrictionCallback.KIND_NO_PARKING / KIND_NO_STOPPING
});

manager.setAccessRestrictionCallback((bitmap, kind, distanceMeters) -> {
    // kind: AccessRestrictionCallback.KIND_ROAD_CLOSED / KIND_VEHICLE_RESTRICTED
});

manager.setBuildupAreaCallback((bitmap, kind, distanceMeters) -> {
    // kind: BuildupAreaCallback.KIND_START / KIND_END
});

// ③ Know when the engine has finished loading zone data
manager.setReadyCallback((isReady, linkCount, alertCount) -> {
    if (isReady) {
        // Engine is ready, start displaying signs
    }
});

// ④ Track errors (expired API key, network errors, etc.)
manager.setResultCallback((success, errorCode, errorMessage) -> {
    if (!success && errorCode != 0) {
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
//   fixLocationTime: timestamp of the GPS fix in epoch millis — pass
//   location.getTime(); the engine uses it to reject stale/out-of-order fixes.
manager.processGps(lat, lng, bearing, speedKmh, accuracy, location.getTime());
```

> **Changed in 2.0.x:** `processGps()` takes a sixth argument, `fixLocationTime`. If your GPS source has no timestamp, pass `System.currentTimeMillis()`.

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
│  ② processGps(snappedLat, snappedLng, bearing, speedKmh,        │
│      │        accuracy, location.getTime())                      │
│      │                                                           │
│      ├──► BitmapCallback.onBitmap(...)                           │
│      ├──► Stop / Access / BuildupArea callbacks                  │
│      ├──► ReadyCallback.onReady(...)                             │
│      └──► ResultCallback.onResult(...)                           │
│                                                                  │
└──────────────────────────────────────────────────────────────────┘
```

### Initialization

`ZoneNetworkManager` is created and configured the same way as in Approach A. The difference lies in the **GPS source**:

```java
// Implement ProgressChangeListener from the Vietmap Navigation SDK
public class MyNavigationActivity extends AppCompatActivity
        implements ProgressChangeListener {

    private ZoneNetworkManager speedAlert;
    private SnapToRoute snapEngine = new SnapToRoute();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        speedAlert = new ZoneNetworkManager();
        speedAlert.configure(/* baseUrl, apiKeyId, apiKey, vehicleId,
                                vehicleType, seats, weightKg */);
        speedAlert.setBitmapCallback(/* ... */);
        speedAlert.setStopRestrictionCallback(/* ... */);
        speedAlert.setAccessRestrictionCallback(/* ... */);
        speedAlert.setBuildupAreaCallback(/* ... */);
        speedAlert.setReadyCallback(/* ... */);
    }

    // Vietmap Navigation calls this method after every GPS frame
    @Override
    public void onProgressChange(Location location, RouteProgress routeProgress) {
        // Snap the raw GPS onto the route
        Location snapped = snapEngine.getSnappedLocation(location, routeProgress);

        double speedKmh = location.hasSpeed() ? location.getSpeed() * 3.6 : 0.0;

        // Feed the snapped position into the Speed Alert SDK.
        // Keep the timestamp from the raw fix — the snapped Location may not carry one.
        speedAlert.updateLocation(snapped.getLatitude(), snapped.getLongitude(),
                                  speedKmh, snapped.getBearing());
        speedAlert.processGps(snapped.getLatitude(), snapped.getLongitude(),
                              snapped.getBearing(), speedKmh,
                              location.getAccuracy(), location.getTime());
    }
}
```

> When driving with a route simulator (`ReplayRouteLocationEngine`), take the speed from the simulator setting instead of `location.getSpeed()` — see `NavigationController.onProgressChange` in the sample app.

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

### Prohibition & advisory signs — new in 2.0.x

Three separate callbacks, one per sign group, all with the same shape:

```java
void onStopRestriction  (Bitmap bitmap, int kind, int distanceMeters)  // StopRestrictionCallback
void onAccessRestriction(Bitmap bitmap, int kind, int distanceMeters)  // AccessRestrictionCallback
void onBuildupArea      (Bitmap bitmap, int kind, int distanceMeters)  // BuildupAreaCallback
```

The `kind` values do not overlap between groups, so the UI can map the number straight to a label:

| Constant | Value | Meaning |
|----------|-------|---------|
| `StopRestrictionCallback.KIND_NONE` | `0` | Nothing — hide the slot |
| `StopRestrictionCallback.KIND_NO_PARKING` | `1` | No parking |
| `StopRestrictionCallback.KIND_NO_STOPPING` | `2` | No stopping or parking |
| `AccessRestrictionCallback.KIND_ROAD_CLOSED` | `3` | Road closed |
| `AccessRestrictionCallback.KIND_VEHICLE_RESTRICTED` | `4` | The configured vehicle type is not allowed |
| `BuildupAreaCallback.KIND_START` | `5` | Entering a built-up area |
| `BuildupAreaCallback.KIND_END` | `6` | Leaving a built-up area |

**Rules for all three:**
- The three groups are **independent** — they can be active at the same time (a no-stopping segment inside a built-up area), so give each one its own slot instead of a single shared one.
- `bitmap == null` **or** `kind == KIND_NONE` → hide that slot. This is not an error: the SDK may report a non-zero `kind` with a null bitmap for a sign that has no artwork yet.
- `distanceMeters == 0` → you are already on that segment; show the sign without a distance. `> 0` → the segment starts that far ahead.
- Treat an unknown `kind` as "show the bitmap without a label" — new kinds may be added before your app knows about them.

> The built-up-area artwork is a rectangular sign inside a square canvas (content 233×187 of 241×241), so crop the transparent bands if your slot has a background. See `SpeedSignOverlay` in the sample app.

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

`vehicleType`, together with `seats` and `weightKg`, affects the applicable speed limit — trucks and coaches have different thresholds than passenger cars under Vietnamese traffic law.

> **Note:** the sample app does not pass the enum value directly. `SpeedAlertController.start()` sends a vehicle **class** `1..5` computed from the selected seats/weight (`VehicleProfile.resolveVehicleClass()`), because that is what the key used by the sample expects. Confirm with Mapzone support which of the two encodings your API key is provisioned for.

---

## 5. Alert Audio

The SDK has a built-in audio playback system. **By default** (when no `VoiceCallback` is registered), the SDK automatically plays the WAV clips via `MediaPlayer`, prioritizing more important clips based on an internal priority value.

### `VoiceCallback` — new interface in version 2.0.x

`VoiceCallback` is an interface with **two** `onVoice` methods. The engine always calls the three-argument method; the single-argument method is a shorthand kept for backward compatibility.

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

Registering a handler (Java lambda or Kotlin object):

```java
manager.setVoiceCallback((wavBytes, trigger, priority) ->
        myPlayer.play(wavBytes, trigger, priority));
```

### Muting specific alert types — `setMutedAlertTypes()`

Instead of taking over playback just to silence a few alerts, mute them at the source. `setMutedAlertTypes()` **replaces** the whole muted set on each call — pass an empty call to unmute everything.

```java
// Mute toll-booth and rest-station announcements, keep everything else
manager.setMutedAlertTypes(VoiceAlertType.TOLL, VoiceAlertType.REST_STATION);

// Unmute all
manager.setMutedAlertTypes();

// Or pass a Set
manager.setMutedAlertTypes(EnumSet.of(VoiceAlertType.NO_PARKING));
```

`VoiceAlertType` values (the enum's `getTriggerValue()` is the same `trigger` code delivered to `VoiceCallback`):

| Enum | `trigger` | Enum | `trigger` |
|------|-----------|------|-----------|
| `SPEED_CAMERA` | `3` | `NO_OVERTAKING` | `12` |
| `TOLL` | `4` | `NO_OVERTAKING_END` | `13` |
| `TRAFFIC_ENFORCEMENT_CAMERA` | `6` | `NO_PARKING` | `14` |
| `RED_LIGHT_CAMERA` | `7` | `NO_STRAIGHT` | `15` |
| `AI_CAMERA` | `8` | `BUILDUP_AREA_START` | `16` |
| `NO_LEFT_TURN` | `9` | `BUILDUP_AREA_END` | `17` |
| `NO_RIGHT_TURN` | `10` | `REST_STATION` | `18` |
| `NO_UTURN` | `11` | `NO_STOPPING` | `19` |
| | | `ROAD_CLOSED` | `20` |
| | | `VEHICLE_RESTRICTED` | `21` |

> Muting applies to the **audio** only — the corresponding sign is still delivered through `BitmapCallback` and the restriction callbacks.

---

## 6. Lifecycle Management

`ZoneNetworkManager` does not bind to the Android lifecycle automatically — the app must manage it manually:

```java
public class MyActivity extends AppCompatActivity {

    private ZoneNetworkManager speedAlert;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        speedAlert = new ZoneNetworkManager();
        speedAlert.configure(/* credentials, vehicleId, vehicleType, seats, weight */);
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
| `new ZoneNetworkManager()` + `configure(...)` | When the Activity/Service is created |
| `reset()` | At the end of a session, when changing vehicle type, or in `onDestroy()` |
| Change vehicleType | Call `reset()`, then `configure()` again with the new `vehicleType` / seats / weight (the registered callbacks are kept) |

### Troubleshooting the native engine

```java
manager.setLogFilePath(new File(getFilesDir(), "mapzone_native.log").getAbsolutePath());
manager.flushLog();               // force-write the buffer before reading the file
String path = manager.getLogFilePath();
```

---

## 7. FAQ

**Q: `onReady` is never called?**
Check: (1) `configure()` was called before the first `updateLocation()`, (2) the device has an Internet connection, (3) the `applicationId` in `build.gradle.kts` is exactly the package registered with Vietmap (see 1.3), (4) `SPEED_ALERT_API_KEY_ID` and `SPEED_ALERT_API_KEY` are correct — also check the error code from `ResultCallback`.

**Q: Need to change the vehicle type at runtime?**
Call `reset()`, then `configure()` again with the updated `vehicleType`. The callbacks stay registered.

**Q: The app already has its own GPS — do I need to use Vietmap's LocationEngine?**
Not required. Any GPS source works — just call `updateLocation()` and then `processGps()` with the corresponding coordinate data and the fix timestamp.

**Q: Upgrading from 1.x — what changed?**
Four things: (1) `new ZoneNetworkManager(...)` with credentials is replaced by `new ZoneNetworkManager()` + `configure(...)`, (2) the bundle-ID argument is gone — the SDK reads the `applicationId` itself, (3) `processGps()` takes a sixth argument, `fixLocationTime`, (4) there are three new sign callbacks (`setStopRestrictionCallback`, `setAccessRestrictionCallback`, `setBuildupAreaCallback`) plus `setMutedAlertTypes()` for audio.


---

## Contact
- **Vietmap Navigation SDK & Maps:** [maps.vietmap.vn](https://maps.vietmap.vn/)
- **Support:** [Zalo OA](https://zalo.me/3189066936017422854)
