package com.mapzone.speedalert.presentation.feature.map

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mapbox.api.directions.v5.DirectionsCriteria
import com.mapbox.geojson.Point
import com.mapzone.speedalert.R
import com.mapzone.speedalert.config.AppConfig
import com.mapzone.speedalert.core.util.drawableToBitmap
import com.mapzone.speedalert.domain.model.VehicleProfile
import com.mapzone.speedalert.permission.rememberLocationPermissionState
import com.mapzone.speedalert.presentation.common.MapViewContainer
import com.mapzone.speedalert.presentation.common.SpeedSignOverlay
import com.mapzone.speedalert.presentation.controllers.NavigationController
import com.mapzone.speedalert.presentation.controllers.SpeedAlertController
import com.mapzone.speedalert.presentation.feature.map.components.BottomActionBar
import com.mapzone.speedalert.presentation.feature.map.components.MapControlCluster
import com.mapzone.speedalert.presentation.feature.search.SearchBar
import com.mapzone.speedalert.presentation.feature.map.components.SettingsDialog
import com.mapzone.speedalert.presentation.feature.search.SearchViewModel
import kotlinx.coroutines.launch
import vn.vietmap.services.android.navigation.ui.v5.route.NavigationMapRoute
import vn.vietmap.vietmapsdk.camera.CameraPosition
import vn.vietmap.vietmapsdk.camera.CameraUpdateFactory
import vn.vietmap.vietmapsdk.geometry.LatLng
import vn.vietmap.vietmapsdk.geometry.LatLngBounds
import vn.vietmap.vietmapsdk.location.LocationComponentActivationOptions
import vn.vietmap.vietmapsdk.location.LocationComponentOptions
import vn.vietmap.vietmapsdk.location.modes.CameraMode
import vn.vietmap.vietmapsdk.location.modes.RenderMode
import vn.vietmap.vietmapsdk.maps.MapView
import vn.vietmap.vietmapsdk.maps.Style
import vn.vietmap.vietmapsdk.maps.VietMapGL
import vn.vietmap.vietmapsdk.plugins.annotation.SymbolManager
import vn.vietmap.vietmapsdk.plugins.annotation.SymbolOptions

private const val DESTINATION_ICON = "destination-pin"

@SuppressLint("MissingPermission")
@Composable
fun MapScreen(
    navController: NavigationController,
    speedAlert: SpeedAlertController,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val searchVm: SearchViewModel = viewModel()

    val permission = rememberLocationPermissionState()
    val navState by navController.state.collectAsStateWithLifecycle()
    val alertState by speedAlert.state.collectAsStateWithLifecycle()

    var mapView by remember { mutableStateOf<MapView?>(null) }
    var vietMap by remember { mutableStateOf<VietMapGL?>(null) }
    var routeRenderer by remember { mutableStateOf<NavigationMapRoute?>(null) }
    var symbolManager by remember { mutableStateOf<SymbolManager?>(null) }

    var vehicleProfile by remember { mutableStateOf(VehicleProfile()) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    // Khi composition leaves: clear map refs để các LaunchedEffect re-trigger với null và return early
    // → tránh access MapView/locationComponent đã bị destroy.
    DisposableEffect(Unit) {
        onDispose {
            vietMap = null
            mapView = null
            routeRenderer = null
            symbolManager = null
        }
    }

    LaunchedEffect(navState.lastLocation) {
        navState.lastLocation?.let { searchVm.focus = it.latitude to it.longitude }
    }

    // Forward snapped location lên LocationComponent của map (chỉ khi nav với route).
    LaunchedEffect(navState.snappedLocation) {
        val snapped = navState.snappedLocation ?: return@LaunchedEffect
        val map = vietMap ?: return@LaunchedEffect
        runCatching {
            if (!map.locationComponent.isLocationComponentActivated) return@runCatching
            map.locationComponent.forceLocationUpdate(snapped)
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val isNavigating = navState.isNavigating || navState.isSpeedAlertOnly
    val hasRoute = navState.currentRoute != null

    Box(modifier = Modifier.fillMaxSize()) {
        MapViewContainer(
            modifier = Modifier.fillMaxSize(),
            onMapReady = { mv, map ->
                mapView = mv
                vietMap = map
                val density = mv.resources.displayMetrics.density
                // Compass — top-right, dưới status bar; fade khi facing-north để không cản trở.
                map.uiSettings.compassGravity = Gravity.CENTER_VERTICAL or Gravity.END
                map.uiSettings.setCompassMargins(
                    0,
                    (statusBarTop.value * density).toInt() + (16 * density).toInt(),
                    (16 * density).toInt(),
                    0,
                )
                map.uiSettings.setCompassFadeFacingNorth(true)
                map.setStyle(Style.Builder().fromUri(AppConfig.styleUrl)) { style ->
                    drawableToBitmap(context, R.drawable.ic_destination_pin)?.let { bmp ->
                        style.addImage(DESTINATION_ICON, bmp)
                    }
                    symbolManager = SymbolManager(mv, map, style).apply {
                        iconAllowOverlap = true
                        iconIgnorePlacement = true
                    }
                    routeRenderer = NavigationMapRoute(null, mv, map)
                    if (permission.granted) {
                        enableLocationComponent(context, map, style)
                    }
                    map.addOnCameraMoveStartedListener { reason ->
                        if (reason == VietMapGL.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                            focusManager.clearFocus()
                            navController.setFollowing(false)
                            // Cả nav và idle đều release tracking khi user pan — để user khám phá tự do.
                            if (map.locationComponent.isLocationComponentActivated) {
                                map.locationComponent.cameraMode = CameraMode.NONE
                            }
                        }
                    }
                    map.addOnMapClickListener {
                        focusManager.clearFocus()
                        false
                    }
                }
            },
        )

        LaunchedEffect(permission.granted, vietMap) {
            val map = vietMap ?: return@LaunchedEffect
            if (!permission.granted) return@LaunchedEffect
            map.getStyle { style -> enableLocationComponent(context, map, style) }
        }

        // Render mode + map padding — idempotent, không tự animate camera.
        // Camera animation được trigger explicit trong event handlers (onStart/onStop/onRecenter).
        LaunchedEffect(
            navState.isNavigating,
            navState.isSpeedAlertOnly,
            vietMap,
            mapView,
            permission.granted,
        ) {
            val map = vietMap ?: return@LaunchedEffect
            val mv = mapView ?: return@LaunchedEffect
            if (!permission.granted) return@LaunchedEffect
            runCatching {
                if (!map.locationComponent.isLocationComponentActivated) return@runCatching
                if (navState.isNavigating || navState.isSpeedAlertOnly) {
                    val topPad = (mv.height * 0.4).toInt()
                    map.setPadding(0, topPad, 0, 0)
                    map.locationComponent.renderMode = RenderMode.GPS
                } else {
                    map.setPadding(0, 0, 0, 0)
                    map.locationComponent.renderMode = RenderMode.COMPASS
                }
            }
        }

        LaunchedEffect(navState.currentRoute) {
            val r = navState.currentRoute ?: run {
                routeRenderer?.removeRoute(); return@LaunchedEffect
            }
            routeRenderer?.removeRoute()
            routeRenderer?.addRoute(r)
        }

        LaunchedEffect(navState.destination, symbolManager) {
            val mgr = symbolManager ?: return@LaunchedEffect
            mgr.deleteAll()
            val dest = navState.destination ?: return@LaunchedEffect
            mgr.create(
                SymbolOptions()
                    .withLatLng(LatLng(dest.latitude(), dest.longitude()))
                    .withIconImage(DESTINATION_ICON)
                    .withIconSize(0.9f)
                    .withIconAnchor("bottom"),
            )
        }

        // === Top: Search bar (ẩn khi nav) ===
        AnimatedVisibility(
            visible = !isNavigating,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = statusBarTop + 12.dp,
                    bottom = 12.dp,
                ),
        ) {
            SearchBar(
                viewModel = searchVm,
                onPickSuggestion = { item ->
                    focusManager.clearFocus()
                    scope.launch {
                        val entry = searchVm.resolveAndRemember(item)
                        if (entry != null) {
                            navController.setDestination(Point.fromLngLat(entry.lng, entry.lat))
                            searchVm.clearQuery()
                            vietMap?.animateCamera(
                                CameraUpdateFactory.newCameraPosition(
                                    CameraPosition.Builder()
                                        .target(LatLng(entry.lat, entry.lng))
                                        .zoom(15.5).build()
                                ),
                                600,
                            )
                        }
                    }
                },
                onPickHistory = { entry ->
                    focusManager.clearFocus()
                    searchVm.pickFromHistory(entry)
                    searchVm.clearQuery()
                    navController.setDestination(Point.fromLngLat(entry.lng, entry.lat))
                    vietMap?.animateCamera(
                        CameraUpdateFactory.newCameraPosition(
                            CameraPosition.Builder()
                                .target(LatLng(entry.lat, entry.lng))
                                .zoom(15.5).build()
                        ),
                        600,
                    )
                },
            )
        }

        // === Top-left: speed sign overlay ===
        SpeedSignOverlay(
            current = alertState.current,
            next = alertState.next,
            camera = alertState.camera,
            toll = alertState.toll,
            stopRestriction = alertState.stopRestriction,
            accessRestriction = alertState.accessRestriction,
            buildupArea = alertState.buildupArea,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = statusBarTop + 16.dp, start = 12.dp),
        )

        MapControlCluster(
            showSettings = !isNavigating, // ẩn Settings khi đang lái
            showOverview = hasRoute,      // chỉ hiện khi đã có tuyến
            onSettings = { showSettingsDialog = true },
            onOverview = {
                val route = navState.currentRoute
                val map = vietMap
                if (route == null || map == null) {
                    Toast.makeText(context, "Chưa có tuyến để xem tổng quan", Toast.LENGTH_SHORT)
                        .show()
                } else {
                    val coords = route.routeOptions()?.coordinates().orEmpty()
                    if (coords.size > 1) {
                        val bounds = LatLngBounds.Builder()
                            .includes(coords.map { LatLng(it.latitude(), it.longitude()) })
                            .build()
                        map.animateCamera(
                            CameraUpdateFactory.newLatLngBounds(bounds, 120, 200, 120, 320),
                        )
                    }
                }
            },
            onRecenter = {
                navController.setFollowing(true)
                val map = vietMap ?: return@MapControlCluster
                if (!map.locationComponent.isLocationComponentActivated) return@MapControlCluster
                if (isNavigating) {
                    map.locationComponent.setCameraMode(
                        CameraMode.TRACKING_GPS, 750L, 16.5, null, 60.0, null,
                    )
                } else {
                    // Idle recenter: re-engage TRACKING_GPS_NORTH + animate về user, zoom 16.5, flat.
                    map.locationComponent.setCameraMode(
                        CameraMode.TRACKING_GPS_NORTH, 750L, 16.5, 0.0, 0.0, null,
                    )
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = 16.dp,
                    bottom = navBarBottom + 96.dp, // chừa chỗ cho BottomActionBar (~80dp)
                ),
        )

        // === Bottom: action bar (Start | nav status) ===
        BottomActionBar(
            isNavigating = isNavigating,
            statusLine = navState.status,
            routeSummary = navState.routeSummary,
            isReady = alertState.ready,
            statusText = alertState.statusText,
            onStart = {
                // Guard double-click & re-entry khi đang build route hoặc đã navigating.
                if (navState.isNavigating || navState.isSpeedAlertOnly || navState.isBuildingRoute) {
                    return@BottomActionBar
                }
                val map = vietMap
                if (map == null || !permission.granted ||
                    !map.locationComponent.isLocationComponentActivated
                ) {
                    Toast.makeText(context, "Chưa có quyền vị trí", Toast.LENGTH_SHORT).show()
                    permission.request()
                    return@BottomActionBar
                }
                val origin = map.locationComponent.lastKnownLocation?.let {
                    Point.fromLngLat(it.longitude, it.latitude)
                }
                if (origin == null) {
                    Toast.makeText(context, "Chưa có vị trí GPS, thử lại sau", Toast.LENGTH_SHORT)
                        .show()
                    return@BottomActionBar
                }
                navController.setOrigin(origin)
                speedAlert.start(vehicleProfile.resolveVehicleClass())
                val destination = navState.destination
                // Trigger smooth nav-camera transition ngay khi click (không đợi state đổi).
                map.locationComponent.setCameraMode(
                    CameraMode.TRACKING_GPS, 1000L, 16.5, null, 60.0, null,
                )
                if (destination == null) {
                    navController.startSpeedAlertOnly()
                } else {
                    navController.buildRoute(
                        apikey = AppConfig.vietmapApiKey,
                        origin = origin,
                        destination = destination,
                        profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                    ) { route ->
                        if (route != null) {
                            symbolManager?.deleteAll()
                            navController.startNavigationWithRoute(route)
                        }
                    }
                }
            },
            onStop = {
                navController.stop()
                speedAlert.release()
                routeRenderer?.removeRoute()
                navController.setDestination(null)
                // Smooth exit: tilt về 0, zoom 16.5, north-up, re-engage TRACKING_GPS_NORTH.
                vietMap?.locationComponent?.takeIf { it.isLocationComponentActivated }?.setCameraMode(
                    CameraMode.TRACKING_GPS_NORTH, 1000L, 16.5, 0.0, 0.0, null,
                )
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = navBarBottom + 12.dp,
                ),
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            initialProfile = vehicleProfile,
            initialSimulatorEnabled = navState.isSimulator,
            initialSimulatorSpeed = navState.simulatorSpeed,
            onDismiss = { showSettingsDialog = false },
            onConfirm = { result ->
                val profileChanged = result.profile != vehicleProfile
                vehicleProfile = result.profile
                navController.setSimulator(result.simulatorEnabled)
                navController.setSimulatorSpeed(result.simulatorSpeed)
                showSettingsDialog = false
                if (profileChanged && isNavigating) {
                    speedAlert.start(result.profile.resolveVehicleClass())
                }
            },
        )
    }
}

@SuppressLint("MissingPermission")
private fun enableLocationComponent(context: Context, map: VietMapGL, style: Style) {
    val opts = LocationComponentOptions.builder(context).pulseEnabled(true).build()
    map.locationComponent.activateLocationComponent(
        LocationComponentActivationOptions.builder(context, style)
            .locationComponentOptions(opts)
            .useDefaultLocationEngine(true)
            .build()
    )
    map.locationComponent.isLocationComponentEnabled = true
    map.locationComponent.renderMode = RenderMode.COMPASS
    map.locationComponent.setCameraMode(
        CameraMode.TRACKING_GPS_NORTH, 750L, 16.5, 0.0, 0.0, null,
    )
}

