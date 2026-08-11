package com.mapzone.speedalert.presentation.controllers

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import android.util.Log
import com.mapbox.api.directions.v5.DirectionsCriteria
import com.mapbox.api.directions.v5.models.DirectionsResponse
import com.mapbox.api.directions.v5.models.DirectionsRoute
import com.mapbox.geojson.Point
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import vn.vietmap.vietmapsdk.location.engine.LocationEngine
import vn.vietmap.vietmapsdk.location.engine.LocationEngineCallback
import vn.vietmap.vietmapsdk.location.engine.LocationEngineRequest
import vn.vietmap.vietmapsdk.location.engine.LocationEngineResult
import vn.vietmap.services.android.navigation.v5.location.engine.LocationEngineProvider
import vn.vietmap.services.android.navigation.v5.location.replay.ReplayRouteLocationEngine
import vn.vietmap.services.android.navigation.v5.navigation.NavigationRoute
import vn.vietmap.services.android.navigation.v5.navigation.VietmapNavigation
import vn.vietmap.services.android.navigation.v5.navigation.VietmapNavigationOptions
import vn.vietmap.services.android.navigation.v5.routeprogress.ProgressChangeListener
import vn.vietmap.services.android.navigation.v5.routeprogress.RouteProgress
import vn.vietmap.services.android.navigation.v5.snap.SnapToRoute

data class NavigationUiState(
    val isNavigating: Boolean = false,
    val isSpeedAlertOnly: Boolean = false,
    val isBuildingRoute: Boolean = false,
    val isSimulator: Boolean = false,
    val simulatorSpeed: Int = 70,
    val origin: Point? = null,
    val destination: Point? = null,
    val currentRoute: DirectionsRoute? = null,
    val routeSummary: String? = null,
    val status: String = "Chọn điểm đến hoặc bật navigation để bắt đầu",
    val lastLocation: Location? = null,
    /** Vị trí đã snap về tuyến — chỉ có giá trị khi đang nav với route. */
    val snappedLocation: Location? = null,
    val isFollowingUser: Boolean = true,
)

/**
 * Bọc VietmapNavigation + LocationEngine raw cho speed-alert-only.
 * Sở hữu toàn bộ GPS pipeline: snap → state → feed [SpeedAlertController].
 * MapScreen chỉ subscribe state và vẽ map.
 */
class NavigationController(
    private val context: Context,
    private val speedAlert: SpeedAlertController,
) : ProgressChangeListener {
    private val tag = "NavigationCtrl"
    private val _state = MutableStateFlow(NavigationUiState())
    val state: StateFlow<NavigationUiState> = _state.asStateFlow()

    private val snapEngine = SnapToRoute()
    private var navigation: VietmapNavigation? = null
    private var locationEngine: LocationEngine? = null

    /** Generation counter để invalidate buildRoute callback khi stop() hoặc buildRoute mới. */
    private var routeBuildGen: Int = 0

    /** Engine GPS dùng riêng cho speed-alert-only mode (không build route). */
    private var rawGpsEngine: LocationEngine? = null
    private val rawGpsCallback = object : LocationEngineCallback<LocationEngineResult> {
        override fun onSuccess(result: LocationEngineResult) {
            Log.d(tag, "Raw GPS update: ${result.lastLocation}")
            val loc = result.lastLocation ?: return
            _state.value = _state.value.copy(lastLocation = loc)
            val speedKmh = if (loc.hasSpeed()) loc.speed * 3.6 else 0.0
            speedAlert.feedLocation(
                lat = loc.latitude,
                lng = loc.longitude,
                speedKmh = speedKmh,
                heading = loc.bearing.toDouble(),
                accuracy = loc.accuracy.toDouble(),
                fixLocationTime = loc.time
            )
        }

        override fun onFailure(exception: Exception) {
            Log.e(tag, "Raw GPS update error", exception)
        }
    }

    private val options: VietmapNavigationOptions = VietmapNavigationOptions.builder()
        .maxTurnCompletionOffset(30.0)
        .maneuverZoneRadius(40.0)
        .maximumDistanceOffRoute(50.0)
        .deadReckoningTimeInterval(5.0)
        .maxManipulatedCourseAngle(25.0)
        .userLocationSnapDistance(20.0)
        .secondsBeforeReroute(3)
        .enableOffRouteDetection(true)
        .enableFasterRouteDetection(false)
        .snapToRoute(true)
        .manuallyEndNavigationUponCompletion(false)
        .defaultMilestonesEnabled(true)
        .minimumDistanceBeforeRerouting(10.0)
        .metersRemainingTillArrival(20.0)
        .isFromNavigationUi(false)
        .isDebugLoggingEnabled(false)
        .locationAcceptableAccuracyInMetersThreshold(100)
        .build()

    // ---- State setters ----
    fun setOrigin(p: Point?) {
        _state.value = _state.value.copy(origin = p)
    }

    fun setDestination(p: Point?) {
        _state.value = _state.value.copy(destination = p)
    }

    fun setFollowing(value: Boolean) {
        _state.value = _state.value.copy(isFollowingUser = value)
    }

    fun setSimulator(enabled: Boolean) {
        _state.value = _state.value.copy(isSimulator = enabled)
    }

    /** Đặt tốc độ mô phỏng (km/h) — cập nhật state + ReplayRouteLocationEngine nếu đang chạy. */
    fun setSimulatorSpeed(speedKmh: Int) {
        _state.value = _state.value.copy(simulatorSpeed = speedKmh)
        (locationEngine as? ReplayRouteLocationEngine)?.updateSpeed(speedKmh)
    }

    /** Build route từ origin -> destination, callback trả route. */
    fun buildRoute(
        apikey: String,
        origin: Point,
        destination: Point,
        profile: String = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
        onResult: (DirectionsRoute?) -> Unit,
    ) {
        val myGen = ++routeBuildGen
        _state.value = _state.value.copy(status = "Đang tính tuyến…", isBuildingRoute = true)
        NavigationRoute.builder(context)
            .apikey(apikey)
            .origin(origin)
            .destination(destination)
            .alternatives(true)
            .profile(profile)
            .build()
            .getRoute(object : Callback<DirectionsResponse> {
                override fun onResponse(
                    call: Call<DirectionsResponse>,
                    response: Response<DirectionsResponse>
                ) {
                    if (myGen != routeBuildGen) return // cancelled bởi stop() hoặc buildRoute mới
                    val route = response.body()?.routes()?.firstOrNull()
                    if (route == null) {
                        _state.value = _state.value.copy(
                            status = "Không tìm thấy tuyến",
                            isBuildingRoute = false,
                        )
                        onResult(null)
                        return
                    }
                    val km = (route.distance() ?: 0.0) / 1000.0
                    val min = (route.duration() ?: 0.0) / 60.0
                    _state.value = _state.value.copy(
                        currentRoute = route,
                        routeSummary = "Tuyến %.1f km · %.1f phút".format(km, min),
                        status = "Tuyến đã sẵn sàng",
                        isBuildingRoute = false,
                    )
                    onResult(route)
                }

                override fun onFailure(call: Call<DirectionsResponse>, t: Throwable) {
                    if (myGen != routeBuildGen) return
                    Log.e(tag, "Route failed", t)
                    _state.value = _state.value.copy(
                        status = "Tính tuyến thất bại: ${t.message}",
                        isBuildingRoute = false,
                    )
                    onResult(null)
                }
            })
    }

    @SuppressLint("MissingPermission")
    fun startNavigationWithRoute(route: DirectionsRoute) {
        stopRawGpsEngine()
        val isSim = _state.value.isSimulator
        val simSpeed = _state.value.simulatorSpeed
        locationEngine =
            if (isSim) ReplayRouteLocationEngine() else LocationEngineProvider.getBestLocationEngine(context)

        val nav = VietmapNavigation(context, options, locationEngine!!)
        nav.addProgressChangeListener(this)

        if (isSim) {
            (locationEngine as? ReplayRouteLocationEngine)?.apply {
                updateSpeed(simSpeed)
                assign(route)
            }
        }

        navigation = nav
        nav.startNavigation(route)

        _state.value = _state.value.copy(
            isNavigating = true,
            isSpeedAlertOnly = false,
            currentRoute = route,
            isFollowingUser = true,
            status = if (isSim) "Đang điều hướng (mô phỏng)" else "Đang điều hướng",
        )
    }

    /** Speed-alert-only: không build route, chỉ feed GPS device → SpeedAlertController. */
    @SuppressLint("MissingPermission")
    fun startSpeedAlertOnly() {
        stopRawGpsEngine()
        val engine = LocationEngineProvider.getBestLocationEngine(context)
        val request = LocationEngineRequest.Builder(1000L)
            .setPriority(LocationEngineRequest.PRIORITY_HIGH_ACCURACY)
            .setFastestInterval(500L)
            .build()
        runCatching {
            engine.requestLocationUpdates(request, rawGpsCallback, Looper.getMainLooper())
        }.onFailure { Log.e(tag, "Cannot start raw GPS engine", it) }
        rawGpsEngine = engine
        _state.value = _state.value.copy(
            isSpeedAlertOnly = true,
            isNavigating = false,
            isFollowingUser = true,
            status = "Cảnh báo tốc độ",
        )
    }

    private fun stopRawGpsEngine() {
        runCatching { rawGpsEngine?.removeLocationUpdates(rawGpsCallback) }
        rawGpsEngine = null
    }

    /** Stop everything và giải phóng tài nguyên navigation. */
    fun stop() {
        routeBuildGen++ // invalidate pending buildRoute callback nếu có
        stopRawGpsEngine()
        runCatching { navigation?.stopNavigation() }
        runCatching { navigation?.onDestroy() }
        navigation = null
        locationEngine = null
        _state.value = NavigationUiState(
            status = "Đã kết thúc điều hướng",
        )
    }

    fun destroy() {
        routeBuildGen++
        stopRawGpsEngine()
        runCatching { navigation?.onDestroy() }
        navigation = null
        locationEngine = null
    }

    // ---- VietmapNavigation listeners (implemented directly) ----

    override fun onProgressChange(p0: Location?, p1: RouteProgress?) {
        val loc = p0 ?: return
        val progress = p1 ?: return
        val snapped = snapEngine.getSnappedLocation(loc, progress)
        val cur = _state.value
        _state.value = cur.copy(lastLocation = loc, snappedLocation = snapped)
        val speedKmh = when {
            cur.isSimulator -> cur.simulatorSpeed.toDouble()
            loc.hasSpeed() -> loc.speed * 3.6
            else -> 0.0
        }
        speedAlert.feedLocation(
            lat = snapped.latitude,
            lng = snapped.longitude,
            speedKmh = speedKmh,
            heading = snapped.bearing.toDouble(),
            accuracy = loc.accuracy.toDouble(),
            fixLocationTime = loc.time
        )
    }
}
