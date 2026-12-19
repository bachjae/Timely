package com.example.ui.screens

import androidx.compose.ui.semantics.contentDescription

import androidx.compose.ui.semantics.semantics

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.remote.LatLng
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.domain.location.Locations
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
import kotlinx.coroutines.launch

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
    requestFocus: Boolean = false,
    /** When set, the keyboard shows a search key that calls this. */
    onSearch: (() -> Unit)? = null,
    /** When set, the keyboard shows a done key that calls this (otherwise it just closes the keyboard). */
    onDone: (() -> Unit)? = null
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
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, keyboardType = keyboardType,
                        imeAction = if (onSearch != null) ImeAction.Search else if (singleLine) ImeAction.Done else ImeAction.Default),
                    keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }, onDone = { onDone?.invoke() ?: defaultKeyboardAction(ImeAction.Done) }),
                    // The label above is drawn separately; screen readers need it on the field.
                    modifier = Modifier.fillMaxWidth().focusRequester(requester)
                        .semantics { label.ifEmpty { placeholder }.takeIf { it.isNotEmpty() }?.let { contentDescription = it } }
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

/**
 * Place search: saved places first, then Photon suggestions biased to where the phone is, then a
 * full Nominatim search when suggestions come back empty (typed street addresses often do).
 * "Use current location" fills in the address of where you are standing.
 */
@Composable
fun PlaceSearchField(
    label: String,
    initial: String,
    saved: List<PickedPlace>,
    requestFocus: Boolean = false,
    onPick: (PickedPlace) -> Unit,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initial) }
    var results by remember { mutableStateOf<List<PickedPlace>>(emptyList()) }
    var editing by remember { mutableStateOf(false) }
    var searchHint by remember { mutableStateOf("") }
    var near by remember { mutableStateOf<LatLng?>(null) }
    var locating by remember { mutableStateOf(false) }
    // Bumped by every edit or pick; a location lookup that finishes after one is dropped.
    var generation by remember { mutableIntStateOf(0) }
    var offerFullSearch by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { near = Locations.current(context, timeoutMs = 3_000)?.point }
    LaunchedEffect(query, editing) {
        searchHint = ""
        results = emptyList()
        val text = query.trim()
        if (!editing || text.length < 2 || saved.any { it.name.equals(text, true) }) return@LaunchedEffect
        delay(400)
        val found = OpenStreetMapGeocodingService.search(text, near)
        // Photon can miss full street addresses. The full search is a submitted query, so it
        // runs only when asked (row below or the keyboard's search key), never per keystroke.
        offerFullSearch = found.matches.isEmpty() && !found.unavailable && text.length >= 4
        searchHint = if (found.matches.isNotEmpty() || offerFullSearch) "" else if (found.unavailable) "Search unavailable. Check your connection." else "No match. Try adding a town or postcode."
        results = found.matches.map { PickedPlace(placeName(it.formattedAddress, text), it.formattedAddress, LatLng(it.latitude, it.longitude)) }
    }
    fun fullSearch() {
        val text = query.trim()
        if (text.length < 2) return
        offerFullSearch = false
        searchHint = "Searching addresses…"
        val asked = generation
        scope.launch {
            val found = OpenStreetMapGeocodingService.search(text, near, submit = true)
            if (asked != generation) return@launch
            searchHint = if (found.matches.isNotEmpty()) "" else if (found.unavailable) "Search unavailable. Check your connection." else "No match. Try adding a town or postcode."
            results = found.matches.map { PickedPlace(placeName(it.formattedAddress, text), it.formattedAddress, LatLng(it.latitude, it.longitude)) }
        }
    }
    TimelyField(
        query, { query = it; editing = true; generation++; offerFullSearch = false; onClear() }, label,
        placeholder = "Search address or place", requestFocus = requestFocus, onSearch = ::fullSearch,
        leading = { Icon(Icons.Rounded.Search, null, tint = TimelyColors.TextMuted, modifier = Modifier.size(20.dp)) }
    )
    @Composable
    fun Option(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) = Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(Radii.Field)).clickable(onClick = onClick).padding(vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = TimelyColors.TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text(title, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Text(subtitle, style = TimelyType.Caption, color = TimelyColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    fun pick(p: PickedPlace) { generation++; query = p.name; editing = false; results = emptyList(); searchHint = ""; offerFullSearch = false; onPick(p) }
    if (editing || initial.isBlank()) {
        Option(Icons.Rounded.MyLocation, if (locating) "Finding you…" else "Use current location", if (Locations.hasAny(context)) "" else "Allow location to use this") {
            if (locating) return@Option
            locating = true
            val asked = ++generation
            scope.launch {
                val fix = Locations.current(context)?.takeIf { System.currentTimeMillis() - it.timeMillis < 5 * 60_000 }
                if (asked != generation) { locating = false; return@launch }
                if (fix == null) {
                    searchHint = if (!Locations.hasAny(context)) "Location permission is off for Timely." else if (!Locations.isEnabled(context)) "Turn on Location in quick settings, then try again." else "Couldn't get a fix. Step outside or try again."
                } else {
                    val address = OpenStreetMapGeocodingService.reverse(fix.point)?.formattedAddress.orEmpty()
                    if (asked != generation) { locating = false; return@launch }
                    pick(PickedPlace(if (address.isBlank()) "Current location" else placeName(address, ""), address.ifBlank { "%.5f, %.5f".format(fix.point.latitude, fix.point.longitude) }, fix.point))
                }
                locating = false
            }
        }
    }
    val local = saved.filter { it.name.contains(query.trim(), true) || it.address.contains(query.trim(), true) }
    val options = if (editing) local + results else if (initial.isBlank()) saved else emptyList()
    if (searchHint.isNotBlank()) Text(searchHint, style = TimelyType.Caption, color = TimelyColors.TextMuted)
    options.take(8).forEach { p -> Option(Icons.Rounded.Place, p.name, p.address) { pick(p) } }
    if (editing && offerFullSearch && results.isEmpty()) Option(Icons.Rounded.Search, "Search full addresses for “${query.trim()}”", "Finds house numbers and streets") { fullSearch() }
}

/**
 * A short label for a search hit: the venue name, or "12 Baker Street" for an address whose
 * first segment is only a house number.
 */
internal fun placeName(formatted: String, query: String): String {
    val parts = formatted.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val first = parts.firstOrNull() ?: return query
    return if (first.all { it.isDigit() || it in "-/ " } && parts.size > 1) "$first ${parts[1]}" else first
}

fun formatDate(date: LocalDate) = Dates.relativeDay(date)
