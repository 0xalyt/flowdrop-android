package com.flowdrop

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.flowdrop.ui.OnboardingScreen
import com.flowdrop.ui.FlowDropTheme

/** Onboarding and settings. Explains permissions and starts or stops the shelf service. */
class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FlowDropTheme {
                var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(this)) }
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
                    onRefreshPermission = { overlayGranted = Settings.canDrawOverlays(this) },
                    onStartShelf = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                        FloatingShelfService.start(this)
                    },
                    onStopShelf = { FloatingShelfService.stop(this) }
                )
            }
        }
    }
}
