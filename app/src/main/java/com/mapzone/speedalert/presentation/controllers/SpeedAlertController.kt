package com.mapzone.speedalert.presentation.controllers

import android.content.Context
import android.graphics.Bitmap
import android.location.Location
import android.util.Log
import com.mapzone.speedalert.config.AppConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.mapzone.speedalert.core.util.VoiceUtils
import map.zone.speedalertsdk.AccessRestrictionCallback
import map.zone.speedalertsdk.BuildupAreaCallback
import map.zone.speedalertsdk.StopRestrictionCallback
import map.zone.speedalertsdk.VoiceCallback
import map.zone.speedalertsdk.ZoneNetworkManager
import java.io.File

data class SignSlot(
    val bitmap: Bitmap? = null,
    val distanceMeters: Int? = null,
)

/**
 * Một ô biển cấm/chỉ dẫn, kèm mã loại để UI chọn nhãn và hình nền.
 *
 * [kind] là hằng KIND_* của đúng nhóm biển đó. Giá trị không trùng nhau giữa
 * các nhóm (1,2 = cấm dừng/đỗ · 3,4 = đường cấm · 5,6 = khu dân cư) nên UI
 * map thẳng từ số sang nhãn được. Ô rỗng khi [bitmap] null.
 */
data class RestrictionSlot(
    val bitmap: Bitmap? = null,
    val distanceMeters: Int? = null,
    val kind: Int = 0,
)

data class SpeedAlertUiState(
    val ready: Boolean = false,
    val statusText: String = "Chưa khởi động",
    val current: SignSlot = SignSlot(),
    val next: SignSlot = SignSlot(),
    val camera: SignSlot = SignSlot(),
    val toll: SignSlot = SignSlot(),
    val errorMessage: String? = null,
    val speedStatus: Int = 0,
    // ── Ba ô biển cấm/chỉ dẫn, mỗi loại một vị trí cố định trên overlay ──
    //
    // Ba nhóm hoàn toàn độc lập: SDK có callback riêng cho từng nhóm và
    // chúng chồng nhau được ngoài thực tế (đang trong khu dân cư trên đoạn
    // cấm dừng), nên cả ba có thể cùng hiện.
    /** Cấm dừng và/hoặc cấm đỗ. */
    val stopRestriction: RestrictionSlot = RestrictionSlot(),
    /** Đường cấm hoặc cấm loại xe đang cấu hình. */
    val accessRestriction: RestrictionSlot = RestrictionSlot(),
    /** Bắt đầu/kết thúc khu dân cư. */
    val buildupArea: RestrictionSlot = RestrictionSlot(),
)

/**
 * Dựng ô biển từ một lần callback. Dùng chung cho cả ba nhóm — chúng chỉ khác
 * nhau ở hằng KIND_NONE của riêng mình.
 */
private fun toSlot(bitmap: Bitmap?, kind: Int, noneKind: Int, distM: Int): RestrictionSlot =
    if (bitmap != null && kind != noneKind) {
        RestrictionSlot(bitmap, distM.takeIf { it > 0 }, kind)
    } else {
        RestrictionSlot()
    }

/**
 * Bọc ZoneNetworkManager: khởi tạo bằng credentials từ env, expose state cho UI.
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
        val m = ZoneNetworkManager()
        m.configure(
            AppConfig.baseUrl, AppConfig.speedAlertApiKeyId, AppConfig.speedAlertApiKey,
            AppConfig.vehicleId, vehicleType, 1, 1.0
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
                statusText = if (isReady) "Sẵn sàng — $linkCount links, $alertCount alerts"
                else "Tải dữ liệu thất bại",
            )
        }
        m.setResultCallback { success, errorCode, errorMessage ->
            if (!success && errorCode != 0) {
                Log.w(tag, "Error code=$errorCode msg=$errorMessage")
                _state.value = _state.value.copy(
                    errorMessage = "Lỗi $errorCode: $errorMessage"
                )
            }
        }
        // Ba callback độc lập — mỗi cái chỉ đụng vào ô của mình, không cái nào
        // xoá cái nào. Quy ước chung cho cả ba:
        //   · bitmap null hoặc kind == KIND_NONE → ẩn ô, KHÔNG phải lỗi. SDK
        //     gửi kind khác 0 kèm bitmap null cho biển chưa có artwork.
        //   · distM == 0 → đang đứng trên đoạn đó, hiện biển nhưng bỏ khoảng
        //     cách; > 0 → đoạn đó bắt đầu ở phía trước.
        m.setAccessRestrictionCallback { bitmap, kind, distM ->
            _state.value = _state.value.copy(
                accessRestriction = toSlot(bitmap, kind,
                    AccessRestrictionCallback.KIND_NONE, distM),
            )
        }
        m.setStopRestrictionCallback { bitmap, kind, distM ->
            _state.value = _state.value.copy(
                stopRestriction = toSlot(bitmap, kind,
                    StopRestrictionCallback.KIND_NONE, distM),
            )
        }
        m.setBuildupAreaCallback { bitmap, kind, distM ->
            _state.value = _state.value.copy(
                buildupArea = toSlot(bitmap, kind,
                    BuildupAreaCallback.KIND_NONE, distM),
            )
        }
//        Custom voice handling
//        m.setVoiceCallback {
//            object : VoiceCallback {
//                override fun onVoice(voiceData: ByteArray) {
//                    onVoice(voiceData, trigger = 0, priority = 0)
//                }
//
//                override fun onVoice(wavBytes: ByteArray, trigger: Int, priority: Int) {
//                    VoiceUtils.playVoice(wavBytes, trigger, priority)
//                }
//            }
//        }
        manager = m
    }

    fun feedLocation(
        lat: Double,
        lng: Double,
        speedKmh: Double,
        heading: Double,
        accuracy: Double,
        fixLocationTime: Long = System.currentTimeMillis()
    ) {
        val m = manager ?: return
        m.updateLocation(lat, lng, speedKmh, heading)
        m.processGps(lat, lng, heading, speedKmh, accuracy, fixLocationTime)
    }

    fun reset() {
        runCatching { manager?.reset() }
        _state.value = _state.value.copy(
            current = SignSlot(),
            next = SignSlot(),
            camera = SignSlot(),
            toll = SignSlot(),
            speedStatus = 0,
            stopRestriction = RestrictionSlot(),
            accessRestriction = RestrictionSlot(),
            buildupArea = RestrictionSlot(),
        )
    }

    fun release() {
        runCatching { manager?.reset() }
        manager = null
        VoiceUtils.stop()
        _state.value = SpeedAlertUiState()
    }
}
