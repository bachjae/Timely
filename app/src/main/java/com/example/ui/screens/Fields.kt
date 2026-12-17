package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.remote.LatLng
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.domain.time.Dates
import com.example.ui.components.TextAction
import com.example.ui.components.TimelyDialog
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.delay

/** Labelled text field, 52dp, Field radius, hairline border. */
@Composable
fun TimelyField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    leading: (@Composable () -> Unit)? = null,
    requestFocus: Boolean = false
) {
    val requester = remember { FocusRequester() }
    if (requestFocus) LaunchedEffect(Unit) { requester.requestFocus() }
    Column(modifier.fillMaxWidth().padding(vertical = Space.xs)) {
        if (label.isNotEmpty()) Text(label, style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(bottom = Space.xs))
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(Radii.Field))
                .border(1.dp, TimelyColors.Hairline, RoundedCornerShape(Radii.Field))
                .padding(horizontal = Space.l, vertical = Space.m),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) { leading(); Spacer(Modifier.width(Space.s)) }
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text(placeholder, style = TimelyType.Body, color = TimelyColors.TextDisabled)
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = singleLine,
                    textStyle = TimelyType.Body.copy(color = TimelyColors.TextPrimary),
                    cursorBrush = SolidColor(TimelyColors.Accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, keyboardType = keyboardType),
                    modifier = Modifier.fillMaxWidth().focusRequester(requester)
                )
            }
        }
    }
}

/** Row that shows a value and opens a picker. */
@Composable
fun PickerRow(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(Radii.Field))
            .clickable(onClick = onClick)
            .padding(vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
        Text(value, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null) { Spacer(Modifier.width(Space.s)); trailing() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerSheet(initial: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
    val colors = DatePickerDefaults.colors(
        containerColor = TimelyColors.Solid,
        selectedDayContainerColor = TimelyColors.TextPrimary,
        selectedDayContentColor = TimelyColors.Inverse,
        todayDateBorderColor = TimelyColors.Accent,
        todayContentColor = TimelyColors.Accent
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextAction("Done", {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            })
        },
        dismissButton = { TextAction("Cancel", onDismiss) },
        colors = colors
    ) { DatePicker(state, colors = colors) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerSheet(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute)
    TimelyDialog("Time", onDismiss, "Done", { onPick(LocalTime.of(state.hour, state.minute)); onDismiss() }, dismiss = "Cancel") {
        TimePicker(
            state,
            colors = TimePickerDefaults.colors(
                clockDialColor = TimelyColors.Raised,
                selectorColor = TimelyColors.TextPrimary,
                timeSelectorSelectedContainerColor = TimelyColors.TextPrimary,
                timeSelectorSelectedContentColor = TimelyColors.Inverse,
                timeSelectorUnselectedContainerColor = TimelyColors.Raised,
                timeSelectorUnselectedContentColor = TimelyColors.TextPrimary,
                periodSelectorSelectedContainerColor = TimelyColors.TextPrimary,
                periodSelectorSelectedContentColor = TimelyColors.Inverse,
                periodSelectorUnselectedContentColor = TimelyColors.TextSecondary,
                periodSelectorBorderColor = TimelyColors.Hairline,
                clockDialSelectedContentColor = TimelyColors.Inverse,
                clockDialUnselectedContentColor = TimelyColors.TextPrimary
            )
        )
    }
}

data class PickedPlace(val name: String, val address: String, val point: LatLng)

/** Place search backed by Nominatim, with saved places offered first. */
@Composable
fun PlaceSearchField(
    label: String,
    initial: String,
    saved: List<PickedPlace>,
    requestFocus: Boolean = false,
    onPick: (PickedPlace) -> Unit,
    onClear: () -> Unit
) {
    var query by remember { mutableStateOf(initial) }
    var results by remember { mutableStateOf<List<PickedPlace>>(emptyList()) }
    var editing by remember { mutableStateOf(false) }
    var searchHint by remember { mutableStateOf("") }
    LaunchedEffect(query, editing) {
        searchHint = ""
        results = emptyList()
        if (!editing || query.trim().length < 2 || saved.any { it.name.equals(query.trim(), true) }) { results = emptyList(); return@LaunchedEffect }
        delay(400)
        val found = OpenStreetMapGeocodingService.search(query)
        if (found.matches.isEmpty()) searchHint = if (found.unavailable) "Search unavailable. Check your connection." else "Try adding a town or postcode."
        results = found.matches.map {
            PickedPlace(it.formattedAddress.substringBefore(',').ifBlank { query }, it.formattedAddress, LatLng(it.latitude, it.longitude))
        }
    }
    TimelyField(
        query, { query = it; editing = true; onClear() }, label,
        placeholder = "Search address or place", requestFocus = requestFocus,
        leading = { Icon(Icons.Rounded.Search, null, tint = TimelyColors.TextMuted, modifier = Modifier.size(20.dp)) }
    )
    val local = saved.filter { it.name.contains(query.trim(), true) || it.address.contains(query.trim(), true) }
    val options = if (editing) local + results else if (initial.isBlank()) saved else emptyList()
    if (options.isEmpty() && searchHint.isNotBlank()) Text(searchHint, style = TimelyType.Caption, color = TimelyColors.TextMuted)
    options.take(8).forEach { p ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.Field)).clickable {
                query = p.name; editing = false; results = emptyList(); onPick(p)
            }.padding(vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Place, null, tint = TimelyColors.TextSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.address, style = TimelyType.Caption, color = TimelyColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

fun formatDate(date: LocalDate) = Dates.relativeDay(date)
