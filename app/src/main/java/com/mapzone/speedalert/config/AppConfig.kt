package com.mapzone.speedalert.config

import com.mapzone.speedalert.BuildConfig

object AppConfig {
    val vietmapApiKey: String = BuildConfig.VIETMAP_API_KEY
    val vietmapMapKey: String = BuildConfig.VIETMAP_MAP_KEY
    val baseUrl: String = BuildConfig.BASE_URL
    val speedAlertApiKeyId: String = BuildConfig.SPEED_ALERT_API_KEY_ID
    val speedAlertApiKey: String = BuildConfig.SPEED_ALERT_API_KEY
    val appBundleId: String = BuildConfig.APP_BUNDLE_ID
    val vehicleId: String = BuildConfig.VEHICLE_ID

    val styleUrl: String
        get() = "https://maps.vietmap.vn/maps/styles/lm/style.json?apikey=$vietmapMapKey"

    fun assertReady() {
        require(vietmapApiKey.isNotBlank()) { "VIETMAP_API_KEY does not config in local.properties" }
        require(vietmapMapKey.isNotBlank()) { "VIETMAP_MAP_KEY does not config in local.properties" }
    }
}
