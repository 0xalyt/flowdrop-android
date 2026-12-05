package com.flowdrop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Settings and onboarding: explains each permission and starts or stops the shelf. */
@Composable
fun OnboardingScreen(
    overlayGranted: Boolean,
    onRequestOverlay: () -> Unit,
    onRefreshPermission: () -> Unit,
    onStartShelf: () -> Unit,
    onStopShelf: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowBase)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text("FlowDrop", color = FlowText, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
        Text(
            "A floating shelf. Drop text, links, images, and files on it from any app, then drag them out into another app.",
            color = FlowTextDim,
            style = MaterialTheme.typography.bodyMedium
        )

        PermissionCard(
            title = "Display over other apps",
            body = "Needed so the shelf can float above other apps. FlowDrop only draws the shelf; it does not read your screen.",
            granted = overlayGranted
        )
        PermissionCard(
            title = "Foreground service",
            body = "Keeps the shelf alive while you use other apps. A quiet, minimum-priority notification is shown while it runs.",
            granted = true
        )
        PermissionCard(
            title = "Notifications (Android 13+)",
            body = "Used only for the foreground service notification. You can deny it; the shelf still works.",
            granted = true
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = FlowCard)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("How to summon the shelf", color = FlowText, fontWeight = FontWeight.SemiBold)
                Text("Swipe left from the right screen edge, or shake the phone twice.", color = FlowTextDim, style = MaterialTheme.typography.bodySmall)
                Text("Drag from any app onto the shelf, or use Share and choose FlowDrop.", color = FlowTextDim, style = MaterialTheme.typography.bodySmall)
                Text("Long-press the red handle on an item to drag it into another app.", color = FlowTextDim, style = MaterialTheme.typography.bodySmall)
            }
        }

        if (!overlayGranted) {
            Button(
                onClick = onRequestOverlay,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = FlowAccent)
            ) { Text("Grant display over other apps") }
            OutlinedButton(onClick = onRefreshPermission, modifier = Modifier.fillMaxWidth()) {
                Text("I granted it, refresh")
                
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onStartShelf,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = FlowAccent)
                ) { Text("Start shelf") }
                OutlinedButton(onClick = onStopShelf, modifier = Modifier.weight(1f)) { Text("Stop") }
            }
        }
    }
}

@Composable
private fun PermissionCard(title: String, body: String, granted: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = FlowCard)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = (if (granted) "Granted  " else "Required  ") + title,
                color = if (granted) FlowText else FlowAccent,
                fontWeight = FontWeight.SemiBold
            )
            Text(body, color = FlowTextDim, style = MaterialTheme.typography.bodySmall)
        }
    }
}
