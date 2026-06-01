package com.mapzone.speedalert.config

import com.mapzone.speedalert.BuildConfig

object AppConfig {
    val vietmapApiKey: String = BuildConfig.VIETMAP_API_KEY
    val vietmapMapKey: String = BuildConfig.VIETMAP_MAP_KEY
    val v3BaseUrl: String = BuildConfig.V3_BASE_URL
    val v3ApiKeyId: String = BuildConfig.V3_API_KEY_ID
    val v3ApiKey: String = BuildConfig.V3_API_KEY
    val v3BundleId: String = BuildConfig.V3_BUNDLE_ID
    val v3VehicleId: String = BuildConfig.V3_VEHICLE_ID

    val styleUrl: String
        get() = "https://maps.vietmap.vn/maps/styles/lm/style.json?apikey=$vietmapMapKey"

    fun assertReady() {
        require(vietmapApiKey.isNotBlank()) { "VIETMAP_API_KEY chưa được cấu hình trong local.properties" }
        require(vietmapMapKey.isNotBlank()) { "VIETMAP_MAP_KEY chưa được cấu hình trong local.properties" }
    }
}
