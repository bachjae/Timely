package com.example.ui.screens

import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.LocalPermissions
import com.example.domain.focus.*
import com.example.domain.location.Locations
import com.example.domain.time.Dates
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.PlannerViewModel
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FocusRulesSheet(planner: PlannerViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { FocusRules.prefs(context) }
    val connected by FocusService.connected.collectAsState()
    var rules by remember { mutableStateOf(FocusRules.read(context)) }
    var failed by remember { mutableStateOf(emptySet<String>()) }
    var canLocate by remember { mutableStateOf(false) }
    // Saved as JSON so a rotation keeps an unsaved rule.
    var editing by rememberSaveable(stateSaver = Saver<FocusRule?, String>(
        save = { it?.let { r -> r.id + "\n" + FocusRules.encode(r) } },
        restore = { FocusRules.decode(it.substringBefore('\n'), it.substringAfter('\n')) }
    )) { mutableStateOf(null) }
    val apps by produceState<Map<String, String>?>(null) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val excluded = protectedPackages(context)
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .filterNot { it.activityInfo.packageName in excluded }
                .sortedBy { it.loadLabel(pm).toString().lowercase() }
                .associate { it.activityInfo.packageName to it.loadLabel(pm).toString() }
        }
    }
    LifecycleResumeEffect(context) {
        canLocate = FocusRules.canLocate(context)
        fun reload() {
            rules = FocusRules.read(context)
            failed = rules.filter { prefs.getBoolean("error:${it.id}", false) }.map { it.id }.toSet()
        }
        reload()
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> reload() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onPauseOrDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val draft = editing
    TimelySheet(if (draft == null) "App limits" else "Focus rule", close,
        onBack = if (draft == null) null else ({ editing = null }), footer = {
        if (draft == null) PrimaryButton("Add rule", { editing = FocusRule() }, Modifier.fillMaxWidth(), Icons.Rounded.Shield)
        else {
            val valid = if (draft.place != null) canLocate && draft.place.name.isNotBlank()
                else draft.days != 0 && draft.start != draft.end
            PrimaryButton("Save rule", { FocusRules.save(context, draft); editing = null },
                Modifier.fillMaxWidth(), enabled = draft.packages.isNotEmpty() && valid)
        }
    }) {
        if (draft == null) {
            Text(if (connected) "Accessibility connected" else "Blocking is off", style = TimelyType.BodyStrong, color = TimelyColors.Accent)
            Text("With your permission, Timely checks which app opens and returns you to Home if a rule applies. It never reads screen contents or stores your app history. You can turn this off in Accessibility.",
                style = TimelyType.Label, color = TimelyColors.TextSecondary)
            TextAction(if (connected) "Accessibility settings" else "Enable Timely Focus", {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            })
            if (rules.isEmpty()) Text("Choose distracting apps, then set hours or a saved place.", style = TimelyType.Body)
            for (rule in rules) {
                val place = rule.place
                Column(Modifier.fillMaxWidth().padding(vertical = Space.s).glass(RoundedCornerShape(Radii.Card)).padding(Space.m)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { editing = rule }) {
                            Text(place?.let { "${it.name} · ${it.radius} m" } ?: "${Dates.formatTime(rule.start)} – ${Dates.formatTime(rule.end)}",
                                style = TimelyType.BodyStrong)
                            if (place == null) Text(repeatLabel(rule.days), style = TimelyType.Caption, color = TimelyColors.Accent)
                            Text(rule.packages.joinToString { apps?.get(it) ?: it }, style = TimelyType.Label, color = TimelyColors.TextSecondary)
                        }
                        Switch(rule.enabled, { FocusRules.save(context, rule.copy(enabled = it)) }, Modifier.semantics {
                            contentDescription = "Rule " + (place?.name ?: "${Dates.formatTime(rule.start)} to ${Dates.formatTime(rule.end)}")
                        })
                        IconAction(Icons.Rounded.Delete, "Remove rule", { FocusRules.remove(context, rule) })
                    }
                    if (place != null && rule.enabled && (!canLocate || rule.id in failed)) {
                        Text("Place unavailable. Check location access, GPS and Google Play services.", style = TimelyType.Label)
                        TextAction("Try again", { FocusRules.save(context, rule) })
                    }
                }
            }
        } else RuleEditor(planner, draft, { editing = it }, apps, canLocate)
    }
}

@Composable
private fun RuleEditor(planner: PlannerViewModel, rule: FocusRule, update: (FocusRule) -> Unit,
                       apps: Map<String, String>?, canLocate: Boolean) {
    val context = LocalContext.current
    val permissions = LocalPermissions.current
    val places by planner.places.collectAsState()
    var picking by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("") }
    val point = rule.place
    val byPlace = point != null
    SegmentedControl(listOf(false, true), byPlace, { if (it) "At a place" else "By time" }, { place ->
        update(rule.copy(place = if (place) FocusPlace("", 0.0, 0.0) else null))
    }, Modifier.fillMaxWidth())
    if (point == null) {
        PickerRow("From", Dates.formatTime(rule.start), { picking = "From" })
        PickerRow(if (rule.end < rule.start) "Until next day" else "Until", Dates.formatTime(rule.end), { picking = "Until" })
        if (rule.start == rule.end) Text("Choose different start and end times.", style = TimelyType.Caption)
        picking?.let { key ->
            val minute = if (key == "From") rule.start else rule.end
            TimePickerSheet(LocalTime.ofSecondOfDay(minute * 60L), { picking = null }) {
                val value = it.hour * 60 + it.minute
                update(if (key == "From") rule.copy(start = value) else rule.copy(end = value))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            DayOfWeek.entries.forEach { day ->
                val bit = 1 shl day.ordinal
                TimelyChip(day.getDisplayName(TextStyle.SHORT, Locale.getDefault()), selected = rule.days and bit != 0) {
                    update(rule.copy(days = rule.days xor bit))
                }
            }
        }
    } else {
        Spacer(Modifier.height(Space.m))
        Text("Choose a pin saved in Map. Timely uses precise background location to detect entry and exit. Android can delay changes by a few minutes.",
            style = TimelyType.Label, color = TimelyColors.TextSecondary)
        if (!canLocate) {
            Text("Turn on GPS and choose “Allow all the time” in location permissions.", style = TimelyType.Label, color = TimelyColors.Accent)
            if (!Locations.hasPrecise(context)) TextAction("Allow precise location", permissions.location)
            TextAction("Open location permissions", {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            })
        }
        if (places.isEmpty()) Text("Save Home, Work or another bookmark on Map first.", color = TimelyColors.Accent)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            places.forEach { p ->
                TimelyChip(p.name, selected = point.name == p.name) {
                    update(rule.copy(place = FocusPlace(p.name, p.latitude, p.longitude, point.radius)))
                }
            }
        }
        if (point.name.isNotEmpty()) {
            Text("Radius around ${point.name}", style = TimelyType.Caption)
            Stepper(point.radius, { update(rule.copy(place = point.copy(radius = it))) }, 100..1000, 100) { "$it m" }
        }
    }
    Spacer(Modifier.height(Space.m))
    Text("Apps to pause · ${rule.packages.size}", style = TimelyType.TitleM)
    TimelyField(filter, { filter = it }, "Find an app", placeholder = "Search installed apps")
    val items = apps?.filterValues { it.contains(filter.trim(), true) }
    if (items.isNullOrEmpty()) Text(if (apps == null) "Loading apps…" else "No matching apps", style = TimelyType.Label)
    items?.forEach { (pkg, label) ->
        ToggleRow(label, pkg in rule.packages, { on ->
            update(rule.copy(packages = if (on) rule.packages + pkg else rule.packages - pkg))
        })
    }
}
