package com.mapzone.speedalert.presentation.controllers

import android.content.Context
import android.graphics.Bitmap
import android.location.Location
import android.util.Log
import com.mapzone.speedalert.config.AppConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import map.zone.speedalertsdk.ZoneNetworkManager
import java.io.File

data class SignSlot(
    val bitmap: Bitmap? = null,
    val distanceMeters: Int? = null,
)

data class SpeedAlertUiState(
    val ready: Boolean = false,
    val statusText: String = "V3: chưa khởi động",
    val current: SignSlot = SignSlot(),
    val next: SignSlot = SignSlot(),
    val camera: SignSlot = SignSlot(),
    val toll: SignSlot = SignSlot(),
    val errorMessage: String? = null,
    val speedStatus: Int = 0,
)

/**
 * Bọc ZoneNetworkManager: khởi tạo bằng V3 credentials từ env, expose state cho UI.
 * Có thể recreate khi user thay đổi profile (vehicle id khác).
 */
class SpeedAlertController(private val context: Context) {

    private val tag = "SpeedAlertCtrl"
    private var manager: ZoneNetworkManager? = null

    private val _state = MutableStateFlow(SpeedAlertUiState())
    val state: StateFlow<SpeedAlertUiState> = _state.asStateFlow()

    fun start(vehicleType: Int) {
        release()
        val logDir = File(context.filesDir, "logs").apply { if (!exists()) mkdirs() }
        val logFile = File(logDir, "mapzone_native.log")
        val m = ZoneNetworkManager(
            AppConfig.v3BaseUrl,
            AppConfig.v3ApiKeyId,
            AppConfig.v3ApiKey,
            AppConfig.v3BundleId,
            AppConfig.v3VehicleId,
            vehicleType, 1, 1.0,
        )
        m.logFilePath = logFile.absolutePath

        m.setBitmapCallback { currentBmp, speedStatus,
                              nextBmp, nextDist,
                              cameraBmp, cameraDist,
                              tollBmp, tollDist,
                              _ ->
            _state.value = _state.value.copy(
                current = SignSlot(currentBmp, null),
                next = SignSlot(nextBmp, nextDist),
                camera = SignSlot(cameraBmp, cameraDist),
                toll = SignSlot(tollBmp, tollDist),
                speedStatus = speedStatus,
            )
        }
        m.setReadyCallback { isReady, linkCount, alertCount ->
            _state.value = _state.value.copy(
                ready = isReady,
                statusText = if (isReady) "V3: sẵn sàng — $linkCount links, $alertCount alerts"
                else "V3: tải dữ liệu thất bại",
            )
        }
        m.setResultCallback { success, errorCode, errorMessage ->
            if (!success && errorCode != 0) {
                Log.w(tag, "V3 error code=$errorCode msg=$errorMessage")
                _state.value = _state.value.copy(
                    errorMessage = "V3 lỗi $errorCode: $errorMessage"
                )
            }
        }
        manager = m
    }

    /** Đẩy GPS update vào engine V3. */
    fun feedLocation(
        lat: Double,
        lng: Double,
        speedKmh: Double,
        heading: Double,
        accuracy: Double
    ) {
        val m = manager ?: return
        Log.d(tag, "feedLocation: lat=$lat lng=$lng speedKmh=$speedKmh heading=$heading accuracy=$accuracy")
        m.updateLocation(lat, lng, speedKmh, heading)
        m.processGps(lat, lng, heading, speedKmh, accuracy)
    }

    fun feedLocation(location: Location, overrideSpeedKmh: Double? = null) {
        val speed = overrideSpeedKmh ?: if (location.hasSpeed()) location.speed * 3.6 else 0.0
        feedLocation(
            lat = location.latitude,
            lng = location.longitude,
            speedKmh = speed,
            heading = location.bearing.toDouble(),
            accuracy = location.accuracy.toDouble(),
        )
    }

    fun reset() {
        runCatching { manager?.reset() }
        _state.value = _state.value.copy(
            current = SignSlot(),
            next = SignSlot(),
            camera = SignSlot(),
            toll = SignSlot(),
            speedStatus = 0,
        )
    }

    fun release() {
        runCatching { manager?.reset() }
        manager = null
        _state.value = SpeedAlertUiState()
    }
}
