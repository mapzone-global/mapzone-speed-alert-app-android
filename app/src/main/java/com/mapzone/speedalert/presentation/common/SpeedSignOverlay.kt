package com.mapzone.speedalert.presentation.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.mapzone.speedalert.presentation.controllers.RestrictionSlot
import com.mapzone.speedalert.presentation.controllers.SignSlot
import map.zone.speedalertsdk.AccessRestrictionCallback
import map.zone.speedalertsdk.BuildupAreaCallback
import map.zone.speedalertsdk.StopRestrictionCallback

/**
 * Chồng biển báo ở góc trên bên trái bản đồ.
 *
 * Mỗi loại biển có một vị trí cố định trong cột, ô nào không có biển thì không
 * chiếm chỗ. Vị trí cố định để tài xế liếc mắt là biết ngay đang xem biển gì mà
 * không phải đọc nhãn — biển nhảy vị trí giữa các lần hiện thì mất lợi thế đó.
 *
 * Thứ tự: những gì mô tả đoạn đường ĐANG đi nằm trên (tốc độ, cấm dừng/đỗ,
 * đường cấm, khu dân cư), những gì SẮP tới nằm dưới (tốc độ kế, camera, trạm
 * thu phí).
 */
@Composable
fun SpeedSignOverlay(
    current: SignSlot,
    next: SignSlot,
    camera: SignSlot,
    toll: SignSlot,
    stopRestriction: RestrictionSlot,
    accessRestriction: RestrictionSlot,
    buildupArea: RestrictionSlot,
    modifier: Modifier = Modifier,
) {
    val hasAny = current.bitmap != null || next.bitmap != null ||
            camera.bitmap != null || toll.bitmap != null ||
            stopRestriction.bitmap != null || accessRestriction.bitmap != null ||
            buildupArea.bitmap != null
    if (!hasAny) return

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SignTile(current, size = 76)
        RestrictionTile(accessRestriction)   // đường cấm / cấm loại xe
        RestrictionTile(stopRestriction)     // cấm dừng, cấm đỗ
        RestrictionTile(buildupArea)         // khu dân cư
        SignTile(next, size = 50)
        SignTile(camera, size = 50)
        SignTile(toll, size = 50)
    }
}

// ---------------------------------------------------------------------
//  Kiểu hiển thị theo loại biển
// ---------------------------------------------------------------------

/** Biển cấm — đỏ, theo quy ước biển báo cấm của VN. */
private val CaptionProhibitive = Color(0xCCC62828)

/** Biển chỉ dẫn (khu dân cư) — xanh, không phải lệnh cấm nên không tô đỏ. */
private val CaptionAdvisory = Color(0xCC1565C0)

/**
 * Nền cho biển vuông. Biển khu dân cư (R.420/R.421) là biển chữ nhật, đặt lên
 * nền tròn thì bốn góc bị cắt cụt. Bo nhẹ 8dp để vẫn ăn nhập với các ô tròn còn
 * lại mà không xén mất viền biển.
 */
private val SquareSignShape = RoundedCornerShape(8.dp)

private data class RestrictionStyle(
    val label: String,
    val captionColor: Color,
    val shape: Shape,
    /**
     * Tỉ lệ cao/rộng của phần nội dung thật trong ảnh, dùng để cắt bỏ dải trong
     * suốt. 1f = nội dung lấp đầy canvas vuông (biển tròn).
     */
    val contentAspect: Float,
)

/**
 * Nội dung biển khu dân cư là 233x187 trong canvas 241x241 — tức khoảng 11%
 * chiều cao ở trên và dưới là trong suốt:
 *
 *     canvas 241x241            ô hiển thị sau khi cắt
 *     ┌───────────────┐
 *     │···trong suốt··│
 *     ├───────────────┤         ┌───────────────┐
 *     │███ biển 187 ██│   ──►   │███ biển ██████│
 *     ├───────────────┤         └───────────────┘
 *     │···trong suốt··│
 *     └───────────────┘
 *
 * Nếu để nguyên ô vuông, nền trắng sẽ lòi ra hai dải ở trên và dưới biển. Cắt
 * theo đúng tỉ lệ nội dung thì nền ôm sát biển, mép đều bốn phía.
 */
private const val BuildupAreaAspect = 187f / 233f

/**
 * Nhãn tiếng Việt, màu và hình nền cho từng loại biển.
 *
 * Tách cấm/chỉ dẫn bằng màu vì hai nhóm khác hẳn nhau về mức khẩn: "đường cấm"
 * nghĩa là đang đi sai, còn "khu dân cư" chỉ là ngữ cảnh tốc độ. Tô cùng một
 * màu đỏ sẽ làm tài xế quen mắt rồi bỏ qua cả hai.
 *
 * Trả null cho KIND_NONE và mọi mã lạ — SDK có thể thêm loại mới trước khi app
 * kịp cập nhật, khi đó ô vẫn hiện bitmap với kiểu mặc định thay vì gắn nhãn
 * đoán sai.
 */
private fun restrictionStyle(kind: Int): RestrictionStyle? = when (kind) {
    StopRestrictionCallback.KIND_NO_PARKING ->
        RestrictionStyle("Cấm đỗ xe", CaptionProhibitive, CircleShape, 1f)

    StopRestrictionCallback.KIND_NO_STOPPING ->
        RestrictionStyle("Cấm dừng, đỗ", CaptionProhibitive, CircleShape, 1f)

    AccessRestrictionCallback.KIND_ROAD_CLOSED ->
        RestrictionStyle("Đường cấm", CaptionProhibitive, CircleShape, 1f)

    AccessRestrictionCallback.KIND_VEHICLE_RESTRICTED ->
        RestrictionStyle("Cấm loại xe này", CaptionProhibitive, CircleShape, 1f)

    // Hai biển khu dân cư là biển chữ nhật ngang, không phải biển tròn.
    BuildupAreaCallback.KIND_START ->
        RestrictionStyle("Khu dân cư", CaptionAdvisory, SquareSignShape, BuildupAreaAspect)

    BuildupAreaCallback.KIND_END ->
        RestrictionStyle("Hết khu dân cư", CaptionAdvisory, SquareSignShape, BuildupAreaAspect)

    else -> null
}

// ---------------------------------------------------------------------
//  Tiles
// ---------------------------------------------------------------------

@Composable
private fun RestrictionTile(slot: RestrictionSlot) {
    if (slot.bitmap == null) return
    val style = restrictionStyle(slot.kind)
    SignTile(
        slot = SignSlot(slot.bitmap, slot.distanceMeters),
        size = 56,
        caption = style?.label,
        captionColor = style?.captionColor ?: CaptionProhibitive,
        shape = style?.shape ?: CircleShape,
        contentAspect = style?.contentAspect ?: 1f,
    )
}

@Composable
private fun SignTile(
    slot: SignSlot,
    size: Int,
    caption: String? = null,
    captionColor: Color = CaptionProhibitive,
    shape: Shape = CircleShape,
    contentAspect: Float = 1f,
) {
    val bmp = slot.bitmap ?: return
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .background(Color.White.copy(alpha = 0.92f), shape)
                .padding(4.dp),
        ) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                // Crop cắt bỏ dải trong suốt của những biển không lấp đầy canvas
                // vuông; với contentAspect = 1f (biển tròn) nó không cắt gì cả.
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(size.dp)
                    .height((size * contentAspect).dp),
            )
        }
        slot.distanceMeters?.let { d ->
            Text(
                if (d >= 1000) "%.1f km".format(d / 1000.0) else "$d m",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        caption?.let { text ->
            Text(
                text,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .background(captionColor, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
