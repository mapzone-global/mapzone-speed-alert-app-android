package com.mapzone.speedalert.domain.model

enum class VehicleType(val label: String, val routingProfile: String) {
    CAR("Ô tô", "car"),
    MOTORCYCLE("Xe máy", "motorcycle"),
    TRUCK("Xe tải", "truck"),
    BIKE("Xe đạp", "bike");
}

data class VehicleProfile(
    val type: VehicleType = VehicleType.CAR,
    val seats: Int = 5,
    val weightKg: Int = 1500,
) {
    /**
     * Map về vehicle-class V3 (1..5) dựa trên seats/weight — tham khảo routing.txt.
     * Truck dùng class theo weight; passenger car theo seats.
     */
    fun resolveV3VehicleClass(): Int = when (type) {
        VehicleType.MOTORCYCLE, VehicleType.BIKE -> 1
        VehicleType.CAR -> when {
            seats <= 12 -> 1
            seats <= 30 -> 2
            else -> 3
        }
        VehicleType.TRUCK -> when {
            weightKg < 2_000 -> 1
            weightKg < 4_000 -> 2
            weightKg < 10_000 ->3
            weightKg < 18_000 ->4
            else -> 5
        }
    }
}
