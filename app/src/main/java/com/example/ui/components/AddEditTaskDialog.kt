package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.TravelTimeManager
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnAccentSolid
import com.example.ui.theme.OnLimeContainer
import com.example.ui.theme.SoftLavender
import java.util.Locale

@Composable
fun AddEditTaskDialog(
    taskToEdit: TaskBlockEntity?,
    currentDateString: String,
    onDismiss: () -> Unit,
    onSave: (TaskBlockEntity) -> Unit
) {
    var title by remember { mutableStateOf(taskToEdit?.title ?: "") }
    var description by remember { mutableStateOf(taskToEdit?.description ?: "") }
    var category by remember { mutableStateOf(taskToEdit?.category ?: "Deep Work") }
    var startHours by remember { mutableIntStateOf((taskToEdit?.startTimeMinutes ?: 540) / 60) }
    var startMins by remember { mutableIntStateOf((taskToEdit?.startTimeMinutes ?: 540) % 60) }
    var durationMinutes by remember { mutableIntStateOf(taskToEdit?.durationMinutes ?: 60) }
    var energyLevel by remember { mutableStateOf(taskToEdit?.energyLevel ?: "HIGH_DEEP") }
    var location by remember { mutableStateOf(taskToEdit?.location ?: "") }
    var originLocation by remember { mutableStateOf(taskToEdit?.originLocation ?: "Home") }
    var travelTimeMinutes by remember { mutableIntStateOf(taskToEdit?.travelTimeMinutes ?: 0) }
    var travelMode by remember { mutableStateOf(taskToEdit?.travelMode ?: "DRIVING") }
    var isPinned by remember { mutableStateOf(taskToEdit?.isPinned ?: false) }
    var isDefensiveLocked by remember { mutableStateOf(taskToEdit?.isDefensiveLocked ?: false) }
    var bufferMinutes by remember { mutableIntStateOf(taskToEdit?.bufferMinutes ?: 10) }
    var isBacklog by remember { mutableStateOf(taskToEdit?.isBacklog ?: false) }
    var latitude by remember { mutableStateOf<Double?>(taskToEdit?.latitude) }
    var longitude by remember { mutableStateOf<Double?>(taskToEdit?.longitude) }
    var formattedAddress by remember { mutableStateOf<String?>(taskToEdit?.formattedAddress) }
    var distanceKm by remember { mutableStateOf<Double?>(taskToEdit?.distanceKm) }
    var isGeocodingResolving by remember { mutableStateOf(false) }

    LaunchedEffect(location, originLocation, travelMode) {
        if (location.isNotBlank()) {
            isGeocodingResolving = true
            val (durationMins, distKm, resolvedDest) = TravelTimeManager.resolveAndEstimateTravel(
                origin = originLocation,
                destination = location,
                mode = travelMode
            )
            latitude = resolvedDest.latitude
            longitude = resolvedDest.longitude
            formattedAddress = resolvedDest.formattedAddress
            distanceKm = distKm
            if (travelTimeMinutes == 0 || (taskToEdit == null && travelTimeMinutes != durationMins)) {
                travelTimeMinutes = durationMins
            }
            isGeocodingResolving = false
        }
    }

    val categories = listOf("Deep Work", "Essential", "Work", "Health", "Exercise", "Relationship", "Home")
    val durations = listOf(15, 30, 45, 60, 90, 120, 180)
    val travelDurations = listOf(0, 15, 25, 30, 45, 60)
    val energies = listOf(
        "HIGH_DEEP" to "Deep Work ⚡",
        "MEDIUM_COLLAB" to "Collab 👥",
        "LOW_SHALLOW" to "Shallow ☕",
        "EVENING_ROUTINE" to "Routine 🌙"
    )

    val calculatedStartMinutes = startHours * 60 + startMins
    val departureMinutes = (calculatedStartMinutes - travelTimeMinutes).coerceAtLeast(0)
    val departureFormatted = TravelTimeManager.formatMinutesToTime(departureMinutes)
    val arrivalFormatted = TravelTimeManager.formatMinutesToTime(calculatedStartMinutes)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp)),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Title Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (taskToEdit == null) "Schedule New Block" else "Edit Time Block",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Title Field
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task / Event Title") },
                    placeholder = { Text("e.g., Deep Architecture Sprint") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_task_title"),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Description Field
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description & Notes") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Category Selection
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        val selected = category == cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) LimeChartreuse else LightNeutralCard)
                                .clickable { category = cat }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = cat,
                                color = if (selected) OnAccentSolid else DarkCharcoal,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Energy / Circadian Level
                Text(
                    text = "Energy & Circadian Match",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = DarkCharcoal
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    energies.forEach { (key, label) ->
                        val selected = energyLevel == key
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) DarkCharcoal else LightNeutralCard)
                                .clickable { energyLevel = key }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color.White else DarkCharcoal,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Duration Selector
                Text(
                    text = "Duration: $durationMinutes min",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = DarkCharcoal
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    durations.forEach { dur ->
                        val selected = durationMinutes == dur
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) LimeChartreuse else LightNeutralCard)
                                .clickable { durationMinutes = dur }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${dur}m",
                                color = if (selected) OnAccentSolid else DarkCharcoal,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Location & Travel Time Section
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = LightNeutralCard
                    ),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocationOn,
                                contentDescription = null,
                                tint = DarkCharcoal,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Location & Travel Time Allocation",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                color = DarkCharcoal
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Location Input Field
                        OutlinedTextField(
                            value = location,
                            onValueChange = { location = it },
                            label = { Text("Destination Location") },
                            placeholder = { Text("e.g. Work Office, Fitness Gym, Client HQ") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_task_location"),
                            singleLine = true
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        // Quick Location Chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TravelTimeManager.PRESET_LOCATIONS.forEach { preset ->
                                val selected = location.equals(preset.name, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) DarkCharcoal else Color.White)
                                        .clickable {
                                            location = preset.name
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "${preset.emoji} ${preset.name}",
                                        color = if (selected) Color.White else DarkCharcoal,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        // Coordinates & Geocoded Distance Badge
                        if (location.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp)),
                                color = SoftLavender,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("📍", fontSize = 13.sp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isGeocodingResolving) "Resolving coordinates with OpenStreetMap..." else "OSM Coords: (${String.format(Locale.getDefault(), "%.4f", latitude ?: 37.7749)}, ${String.format(Locale.getDefault(), "%.4f", longitude ?: -122.4194)})",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = DarkCharcoal
                                        )
                                        if (distanceKm != null && distanceKm!! > 0.0) {
                                            Text(
                                                text = "Calculated distance: ${TravelTimeManager.formatDistance(distanceKm!!)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = DarkCharcoal.copy(alpha = 0.8f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Origin Location Field (e.g. Departing from)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Departing from:", style = MaterialTheme.typography.labelSmall, color = DarkCharcoal)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Home", "Work Office").forEach { origin ->
                                    val isOriginSelected = originLocation.equals(origin, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isOriginSelected) DarkCharcoal else Color.White)
                                            .clickable {
                                                originLocation = origin
                                                if (location.isNotBlank()) {
                                                    travelTimeMinutes = TravelTimeManager.estimateTravelTime(origin, location, travelMode)
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = origin,
                                            color = if (isOriginSelected) Color.White else DarkCharcoal,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Travel Mode Selector
                        Text(
                            text = "Travel Mode",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TravelTimeManager.TRAVEL_MODES.forEach { (modeKey, modeLabel) ->
                                val selected = travelMode == modeKey
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) DarkCharcoal else Color.White)
                                        .clickable {
                                            travelMode = modeKey
                                            if (location.isNotBlank() && originLocation.isNotBlank()) {
                                                travelTimeMinutes = TravelTimeManager.estimateTravelTime(originLocation, location, modeKey)
                                            }
                                        }
                                        .padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = modeLabel,
                                        color = if (selected) Color.White else DarkCharcoal,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Travel Duration Selector
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Allocated Travel Time: ${if (travelTimeMinutes == 0) "None (0m)" else "$travelTimeMinutes min"}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            travelDurations.forEach { mins ->
                                val selected = travelTimeMinutes == mins
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) LimeChartreuse else LightNeutralCard)
                                        .clickable { travelTimeMinutes = mins }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (mins == 0) "No travel" else if (mins == 25) "25m (Work)" else "${mins}m",
                                        color = if (selected) OnAccentSolid else DarkCharcoal,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Real-time Commute / Departure Preview Banner
                        if (travelTimeMinutes > 0) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp)),
                                color = LightNeutralCard
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(TravelTimeManager.getTravelModeEmoji(travelMode), fontSize = 18.sp)
                                    Column {
                                        Text(
                                            text = "Leave by $departureFormatted",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = DarkCharcoal
                                        )
                                        Text(
                                            text = "$travelTimeMinutes min ${TravelTimeManager.getTravelModeLabel(travelMode).lowercase()} from ${originLocation.ifBlank { "origin" }} to arrive by $arrivalFormatted",
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                            color = DarkCharcoal
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Start Time Pickers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hour (0-23)", style = MaterialTheme.typography.labelSmall)
                        OutlinedTextField(
                            value = startHours.toString(),
                            onValueChange = { startHours = it.toIntOrNull()?.coerceIn(0, 23) ?: 9 },
                            singleLine = true
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Minute (0-59)", style = MaterialTheme.typography.labelSmall)
                        OutlinedTextField(
                            value = startMins.toString(),
                            onValueChange = { startMins = it.toIntOrNull()?.coerceIn(0, 59) ?: 0 },
                            singleLine = true
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Defensive Lock & Pin Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Defensive Lock (Busy)", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp))
                        Text("Protects focus window from overlap", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = isDefensiveLocked,
                        onCheckedChange = { isDefensiveLocked = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = DarkCharcoal, checkedTrackColor = LimeChartreuse)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Pin to exact slot 📌", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp))
                        Text("Prevent auto-scheduler from shifting", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = isPinned,
                        onCheckedChange = { isPinned = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = DarkCharcoal, checkedTrackColor = LimeChartreuse)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Submit Button
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            val calculatedStart = startHours * 60 + startMins
                            val entity = TaskBlockEntity(
                                id = taskToEdit?.id ?: 0L,
                                title = title.trim(),
                                description = description.trim(),
                                category = category,
                                dateString = taskToEdit?.dateString ?: currentDateString,
                                startTimeMinutes = calculatedStart,
                                durationMinutes = durationMinutes,
                                energyLevel = energyLevel,
                                isPinned = isPinned,
                                isDefensiveLocked = isDefensiveLocked,
                                bufferMinutes = bufferMinutes,
                                isBacklog = isBacklog,
                                calendarSource = taskToEdit?.calendarSource ?: "LOCAL",
                                location = location.trim(),
                                originLocation = originLocation.trim(),
                                travelTimeMinutes = travelTimeMinutes,
                                travelMode = travelMode,
                                latitude = latitude,
                                longitude = longitude,
                                formattedAddress = formattedAddress,
                                distanceKm = distanceKm
                            )
                            onSave(entity)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_save_task"),
                    colors = ButtonDefaults.buttonColors(containerColor = DarkCharcoal, contentColor = Color.White),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = if (taskToEdit == null) "Schedule Block" else "Save Changes",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}
