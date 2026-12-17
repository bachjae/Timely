package com.example.ui.screens.onboarding

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.domain.location.Locations
import com.example.domain.notifications.AppNotifications
import com.example.ui.components.GlassCard
import com.example.ui.components.TextAction
import com.example.ui.components.glass
import com.example.ui.screens.OnboardingTitle
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType

@Composable
internal fun PermissionSetup(
    askedNotifications: Boolean, askedLocation: Boolean, compact: Boolean,
    onNotifications: () -> Unit, onLocation: () -> Unit
) {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(NotificationManager::class.java) }
    var notifications by remember { mutableStateOf(false) }
    var location by remember { mutableStateOf(false) }
    // The activity owns the permission launchers. Recheck after prompts and trips to Settings.
    LifecycleResumeEffect(context) {
        notifications = AppNotifications.canPost(context) && manager.areNotificationsEnabled()
        location = Locations.hasAny(context)
        onPauseOrDispose {}
    }
    val settings = {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }

    if (!compact) {
        AlertIllustration()
        Spacer(Modifier.height(Space.xxl))
    }
    OnboardingTitle("Stay on time", "Choose what Timely can access. You can change this later in Settings.")
    Spacer(Modifier.height(Space.x3))
    PermissionCard(
        Icons.Outlined.Notifications, "Notifications", "Get reminders and know when to leave.",
        notifications, askedNotifications, onNotifications, settings
    )
    Spacer(Modifier.height(Space.m))
    PermissionCard(
        Icons.Outlined.LocationOn, "Location", "Get directions and travel times from your current location.",
        location, askedLocation, onLocation, settings
    )
}

@Composable
private fun PermissionCard(
    icon: ImageVector, title: String, reason: String,
    granted: Boolean, asked: Boolean, request: () -> Unit, settings: () -> Unit
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column {
            val label = @Composable {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Icon(icon, null, tint = TimelyColors.TextPrimary)
                    Text(title, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
                }
            }
            val action = @Composable {
                if (granted) {
                    Row(Modifier.heightIn(min = Space.x5), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = TimelyColors.Accent)
                        Spacer(Modifier.width(Space.xs))
                        Text("Allowed", style = TimelyType.Label, color = TimelyColors.TextPrimary)
                    }
                } else {
                    TextAction(
                        if (asked) "Settings" else "Allow", if (asked) settings else request,
                        Modifier.background(TimelyColors.Raised, CircleShape).semantics {
                            contentDescription = if (asked) "$title requested. Open settings" else "Allow $title"
                        }
                    )
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 248.dp * LocalDensity.current.fontScale) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) { label(); action() }
                } else {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { label(); action() }
                }
            }
            Spacer(Modifier.height(Space.s))
            Text(reason, style = TimelyType.Body, color = TimelyColors.TextSecondary)
        }
    }
}

@Composable
private fun AlertIllustration() {
    Box(Modifier.fillMaxWidth().height(176.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Brush.radialGradient(listOf(TimelyColors.AccentGlow, Color.Transparent), radius = 120.dp.toPx()), 120.dp.toPx())
            for (ring in 1..3) {
                drawCircle(TimelyColors.Hairline.copy(alpha = .18f / ring), (32 + ring * 24).dp.toPx(), style = Stroke(1.dp.toPx()))
            }
        }
        Box(
            Modifier.offset(x = (-14).dp, y = (-6).dp).rotate(-10f)
                .size(88.dp).glass(RoundedCornerShape(Radii.Dock)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Notifications, null, Modifier.size(46.dp), tint = TimelyColors.TextPrimary)
            Spacer(Modifier.offset(x = 14.dp, y = (-14).dp).size(14.dp).background(TimelyColors.Accent, CircleShape))
        }
        Box(
            Modifier.offset(x = 32.dp, y = 24.dp).rotate(10f)
                .size(60.dp).glass(RoundedCornerShape(Radii.Button)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.NearMe, null, Modifier.size(32.dp), tint = TimelyColors.Accent)
        }
    }
}
