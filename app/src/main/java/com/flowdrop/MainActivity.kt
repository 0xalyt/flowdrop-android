package com.flowdrop

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.flowdrop.ui.FlowDropTheme
import com.flowdrop.ui.OnboardingScreen

/** Onboarding and settings. Explains permissions and starts or stops the shelf service. */
class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FlowDropTheme {
                var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(this@MainActivity)) }
                OnboardingScreen(
                    overlayGranted = overlayGranted,
                    onRequestOverlay = {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    },
                    onRefreshPermission = {
                        overlayGranted = Settings.canDrawOverlays(this@MainActivity)
                    },
                    onStartShelf = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        FloatingShelfService.start(this@MainActivity)
                    },
                    onStopShelf = { FloatingShelfService.stop(this@MainActivity) }
                )
            }
        }
    }
}
