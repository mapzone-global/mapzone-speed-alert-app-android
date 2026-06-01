package com.mapzone.speedalert

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mapzone.speedalert.config.AppConfig
import com.mapzone.speedalert.presentation.controllers.NavigationController
import com.mapzone.speedalert.presentation.controllers.SpeedAlertController
import com.mapzone.speedalert.presentation.feature.map.MapScreen
import com.mapzone.speedalert.presentation.theme.MapzoneSpeedAlertTheme
import vn.vietmap.vietmapsdk.Vietmap

class MainActivity : ComponentActivity() {

    private lateinit var navController: NavigationController
    private lateinit var speedAlert: SpeedAlertController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            Vietmap.getInstance(applicationContext)
        } catch (t: Throwable) {
            Log.w("MainActivity", "Vietmap init: ${t.message}")
        }
        try {
            AppConfig.assertReady()
        } catch (t: Throwable) {
            Log.e("MainActivity", t.message, t)
        }

        speedAlert = SpeedAlertController(applicationContext)
        navController = NavigationController(applicationContext, speedAlert)

        enableEdgeToEdge()
        setContent {
            MapzoneSpeedAlertTheme {
                MapScreen(
                    navController = navController,
                    speedAlert = speedAlert,
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        navController.destroy()
        speedAlert.release()
    }
}
