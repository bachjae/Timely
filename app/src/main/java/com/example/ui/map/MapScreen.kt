package com.example.ui.map

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.LocalPermissions
import com.example.data.remote.LatLng
import com.example.domain.location.Locations
import com.example.domain.time.Dates
import com.example.domain.travel.TravelMode
import com.example.ui.components.GlassLevel
import com.example.ui.components.IconAction
import com.example.ui.components.LocalBackdrop
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SegmentedControl
import com.example.ui.components.TextAction
import com.example.ui.components.TimelyChip
import com.example.ui.components.TimelySheet
import com.example.ui.components.backdropSource
import com.example.ui.components.glass
import com.example.ui.components.rememberBackdrop
import com.example.ui.screens.TimelyField
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.MapViewModel
import com.example.ui.viewmodel.Place
import com.example.ui.viewmodel.PlannerViewModel
import java.time.LocalTime

@Composable
fun MapScreen(planner: PlannerViewModel, map: MapViewModel) {
    val ui by map.ui.collectAsState()
    val places by planner.places.collectAsState()
    val context = LocalContext.current
    val controller = remember { MapController() }
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    var viewportHeight by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        if (Locations.hasAny(context)) map.locate()
    }
    LaunchedEffect(places) { controller.setPlaces(places.map { LatLng(it.latitude, it.longitude) }) }
    LaunchedEffect(ui.fix?.point) {
        controller.setMe(ui.fix?.point)
        if (ui.guidance == null && ui.selected == null && ui.preview == null) ui.fix?.point?.let { controller.moveTo(it) }
    }
    LaunchedEffect(ui.selected) {
        controller.setSelected(ui.selected?.point)
        if (ui.preview == null) ui.selected?.point?.let { controller.moveTo(it, 15.5) }
    }
    val routePoints = ui.guidance?.routeGeometry ?: ui.preview?.route?.geometry?.map { LatLng(it.lat, it.lng) }.orEmpty()
    LaunchedEffect(routePoints, viewportHeight) {
        controller.setRoute(routePoints)
        if (ui.guidance == null && routePoints.size > 1 && viewportHeight > 0) {
            with(density) { controller.fit(routePoints, viewportHeight / 12, minOf(360.dp.roundToPx(), viewportHeight / 2), 36.dp.roundToPx()) }
        }
    }
    BackHandler(enabled = ui.preview != null && ui.guidance == null) { map.closePreview() }
    val g = ui.guidance
    LaunchedEffect(g?.position, g?.headingDegrees) {
        val p = g?.position ?: return@LaunchedEffect
        controller.setMe(p)
        with(density) { controller.follow(p, g.headingDegrees, minOf(120.dp.roundToPx(), viewportHeight / 6)) }
    }
    LaunchedEffect(g == null) { if (g == null) controller.resetCamera() }

    // Overlays sample the map alone, never themselves.
    val backdrop = rememberBackdrop()
    Box(Modifier.fillMaxSize().background(TimelyColors.Canvas)) {
        MapCanvas(
            controller, Modifier.fillMaxSize().onSizeChanged { viewportHeight = it.height }.backdropSource(backdrop),
            onLongPress = { if (ui.guidance == null && ui.preview == null) { focus.clearFocus(); map.selectPoint(it) } },
            onTap = { focus.clearFocus() }
        )

        CompositionLocalProvider(LocalBackdrop provides backdrop) { when {
            g != null -> NavigationOverlay(map, g, onRecenter = {
                g.position?.let { p -> with(density) { controller.follow(p, g.headingDegrees, minOf(120.dp.roundToPx(), viewportHeight / 6)) } }
            })
            ui.preview != null -> RoutePreviewPanel(map, planner)
            else -> BrowseOverlay(planner, map)
        } }
    }
}

@Composable
internal fun BrowseOverlay(planner: PlannerViewModel, map: MapViewModel) {
    val ui by map.ui.collectAsState()
    val places by planner.places.collectAsState()
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val permissions = LocalPermissions.current
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by rememberSaveable { mutableStateOf<String?>(null) }
    // The bookmark being moved, so Move updates that row and never another with the same name.
    var movingId by rememberSaveable { mutableStateOf<Long?>(null) }
    fun startBookmark(label: String? = null, id: Long? = null) {
        moving = label
        movingId = id
        target = label ?: "bookmark"
        focus.clearFocus()
        map.select(null)
    }
    var saving by rememberSaveable { mutableStateOf(false) }
    fun choose(place: Place?) {
        focus.clearFocus()
        map.select(place)
    }
    BackHandler(ui.query.isNotEmpty() || ui.selected != null || target != null) {
        if (ui.query.isEmpty() && ui.selected == null) { target = null; movingId = null }
        choose(null)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = Space.l, vertical = Space.s)) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .glass(RoundedCornerShape(Radii.Card), GlassLevel.Two, blur = true)
                    .padding(horizontal = Space.l),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconAction(Icons.Rounded.Search, "Search", { focus.clearFocus(); map.submitSearch() })
                Spacer(Modifier.width(Space.m))
                Box(Modifier.weight(1f)) {
                    if (ui.query.isEmpty()) Text(target?.let { "Search for $it" } ?: "Search places", style = TimelyType.Body, color = TimelyColors.TextMuted)
                    BasicTextField(
                        ui.query, map::setQuery,
                        singleLine = true,
                        textStyle = TimelyType.Body.copy(color = TimelyColors.TextPrimary),
                        cursorBrush = SolidColor(TimelyColors.Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); map.submitSearch() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (ui.searching) CircularProgressIndicator(Modifier.size(18.dp), color = TimelyColors.TextSecondary, strokeWidth = 2.dp)
                if (ui.query.isNotEmpty()) IconAction(Icons.Rounded.Close, "Clear search", { map.setQuery(""); focus.clearFocus() })
            }
            val saved = places.filter { ui.query.isNotBlank() && (it.name.contains(ui.query.trim(), true) || it.address.contains(ui.query.trim(), true)) }
            if (ui.results.isNotEmpty() || saved.isNotEmpty() || ui.searchHint != null) {
                Column(
                    Modifier
                        .padding(top = Space.s)
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .glass(RoundedCornerShape(Radii.Card), GlassLevel.Two, blur = true)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = Space.xs)
                ) {
                    saved.forEach { p ->
                        PlaceRow(p.name, p.address, "Saved") { choose(Place(p.name, p.address, LatLng(p.latitude, p.longitude))) }
                    }
                    ui.results.forEach { p -> PlaceRow(p.name, p.address) { choose(p) } }
                    if (saved.isEmpty()) ui.searchHint?.let { Text(it, Modifier.padding(Space.l), style = TimelyType.Label, color = TimelyColors.TextSecondary) }
                }
            }
        }

        if (ui.query.isBlank()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.End) {
                    if (ui.locationError) {
                        Text("Location unavailable. Check GPS and permissions or drop a pin.", Modifier.background(TimelyColors.Solid).padding(Space.s), color = TimelyColors.TextPrimary)
                    }
                    Box(Modifier.size(52.dp).glass(CircleShape, GlassLevel.Two, blur = true).clickable {
                        focus.clearFocus()
                        if (Locations.hasAny(context)) map.locate(selectHere = true) else map.requestPinPermission(permissions.location)
                    }, contentAlignment = Alignment.Center) {
                        if (ui.locating) CircularProgressIndicator(Modifier.size(20.dp), color = TimelyColors.Accent)
                        else Icon(Icons.Rounded.MyLocation, "Use my location", tint = TimelyColors.TextPrimary)
                    }
                    Spacer(Modifier.height(Space.s))
                    val selected = ui.selected
                    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(Radii.Modal), GlassLevel.Two, blur = true).padding(Space.m)) {
                        if (selected != null) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Text(selected.name, style = TimelyType.TitleM, color = TimelyColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(selected.address, style = TimelyType.Label, color = TimelyColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                IconAction(Icons.Rounded.Close, "Close place", { choose(null) })
                            }
                            Spacer(Modifier.height(Space.m))
                            val existing = places.firstOrNull {
                                it.name.equals(selected.name, true) && it.latitude == selected.point.latitude &&
                                    it.longitude == selected.point.longitude && target == null
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                                if (existing != null) {
                                    IconAction(Icons.Outlined.DeleteOutline, "Remove bookmark", {
                                        planner.deletePlace(existing)
                                        choose(null)
                                    })
                                    SecondaryButton("Move", { startBookmark(existing.name, existing.id) }, Modifier.weight(1f))
                                } else {
                                    SecondaryButton(if (target == "Home" || target == "Work") "Set $target" else "Save",
                                        { saving = true }, Modifier.weight(1f))
                                }
                                PrimaryButton("Directions", { map.preview(selected) }, Modifier.weight(1f))
                            }
                        } else {
                            if (target != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Set $target", Modifier.weight(1f), style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
                                    TextAction("Cancel", { target = null; movingId = null })
                                }
                            } else {
                                val names = listOf("Home", "Work")
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                                    // Each saved place gets its own chip, even if two share a name.
                                    val chips = names.flatMap { n ->
                                        places.filter { it.name.equals(n, true) }.map { n to it }.ifEmpty { listOf(n to null) }
                                    } + places.filter { p -> names.none { it.equals(p.name, true) } }.map { it.name to it }
                                    for ((name, place) in chips) {
                                        val icon = when (name) {
                                            "Home" -> Icons.Rounded.Home
                                            "Work" -> Icons.Rounded.Work
                                            else -> Icons.Rounded.Place
                                        }
                                        TimelyChip(if (place == null) "Set $name" else name, icon = icon) {
                                            if (place == null) startBookmark(name)
                                            else choose(Place(name, place.address, LatLng(place.latitude, place.longitude)))
                                        }
                                    }
                                    TimelyChip("New", icon = Icons.Rounded.BookmarkAdd, selected = true) { startBookmark() }
                                }
                            }
                            Text("Search, use your location or hold the map to drop a pin.", style = TimelyType.Caption, color = TimelyColors.TextSecondary)
                        }
                    }
                }
            }
        }
    }
    ui.selected?.takeIf { saving }?.let { place ->
        var name by rememberSaveable(place.point.latitude, place.point.longitude) {
            mutableStateOf(if (target != null) moving ?: place.name else place.name)
        }
        val isMove = movingId != null && target != null
        val replacing = !isMove && places.count { it.name.equals(name.trim(), true) } == 1
        // Two bookmarks with one name can't be told apart in directions or reminders.
        val clash = places.any { it.name.equals(name.trim(), true) && (if (isMove) it.id != movingId else !replacing) }
        TimelySheet("Save place", { saving = false }, footer = {
            PrimaryButton(when { isMove -> "Move bookmark here"; replacing -> "Replace saved location"; else -> "Save place" }, {
                val label = name.trim()
                planner.savePlace(label, place.address, place.point.latitude, place.point.longitude,
                    id = if (isMove) movingId ?: 0L else 0L)
                saving = false
                target = null
                movingId = null
                choose(null)
            }, Modifier.fillMaxWidth(), enabled = name.isNotBlank() && !clash)
        }) {
            Text(place.address, style = TimelyType.Label, color = TimelyColors.TextSecondary)
            if (clash) {
                Text("You already have a place called ${name.trim()}. Pick another name.",
                    style = TimelyType.Caption, color = TimelyColors.TextSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                for (label in listOf("Home", "Work")) {
                    TimelyChip(label, selected = label.equals(name.trim(), true)) { name = label }
                }
            }
            TimelyField(name, { name = it.take(64) }, "Bookmark name", placeholder = "Gym, school, café…")
        }
    }
}

@Composable
private fun PlaceRow(name: String, address: String, trailing: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.l, vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(36.dp).background(TimelyColors.Raised, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Place, null, tint = TimelyColors.TextSecondary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text(name, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(address, style = TimelyType.Caption, color = TimelyColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) Text(trailing, style = TimelyType.MonoS, color = TimelyColors.TextSecondary)
    }
}

@Composable
private fun RoutePreviewPanel(map: MapViewModel, planner: PlannerViewModel) {
    val ui by map.ui.collectAsState()
    val p = ui.preview ?: return
    val context = LocalContext.current
    val permissions = LocalPermissions.current
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(Space.l).navigationBarsPadding().verticalScroll(rememberScrollState())
                .glass(RoundedCornerShape(Radii.Modal), GlassLevel.Three, blur = true).padding(Space.l)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("To ${p.destination.name}", style = TimelyType.TitleM, color = TimelyColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(p.destination.address, style = TimelyType.Caption, color = TimelyColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconAction(Icons.Rounded.Close, "Close route", map::closePreview)
            }
            Spacer(Modifier.height(Space.m))
            SegmentedControl(TravelMode.entries, p.mode, { it.label }, map::setMode, Modifier.fillMaxWidth())
            Spacer(Modifier.height(Space.m))
            when {
                p.loading -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(64.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = TimelyColors.Accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(Space.m))
                    Text("Finding the best route…", style = TimelyType.Body, color = TimelyColors.TextSecondary)
                }
                p.error != null -> {
                    Text(p.error, style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.padding(vertical = Space.m))
                    if (!Locations.hasAny(context)) TextAction("Allow location", permissions.location)
                    else TextAction("Try again", { map.preview(p.destination, p.mode, p.targetKey) })
                }
                else -> {
                    p.routes.forEachIndexed { i, r ->
                        val seconds = r.steps.sumOf { it.duration }
                        val minutes = (seconds / 60).toInt().coerceAtLeast(1)
                        val sel = i == p.selected
                        Row(
                            Modifier.fillMaxWidth().clickable { map.selectRoute(i) }
                                .background(if (sel) TimelyColors.Selected else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(Radii.Field))
                                .padding(Space.m),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(Dates.formatDuration(minutes), style = TimelyType.MonoL, color = if (sel) TimelyColors.Accent else TimelyColors.TextPrimary)
                                }
                                Text(
                                    "${formatDistance(r.distance)} · arrive ${Dates.formatTime(LocalTime.now().plusSeconds(seconds.toLong()))}" +
                                        if (i == 0) " · fastest" else "",
                                    style = TimelyType.Caption, color = TimelyColors.TextMuted
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(Space.m))
                    if (p.mode == TravelMode.DRIVING) {
                        val hasLanes = p.route?.steps?.any { step ->
                            step.visualInstructions.any { visual -> visual.subContent?.laneInfo?.any { it.active } == true }
                        } == true
                        Text(if (hasLanes) "Lane guidance available · arrows and voice" else "No lane data for this route",
                            style = TimelyType.Label, color = TimelyColors.TextSecondary)
                        Spacer(Modifier.height(Space.s))
                    }
                    if (Locations.hasPrecise(context)) {
                        PrimaryButton("Start", map::startNavigation, Modifier.fillMaxWidth(), enabled = p.route != null)
                    } else PrimaryButton("Allow precise location", permissions.location, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

fun formatDistance(meters: Double): String = when {
    meters < 50 -> "${(meters / 5).toInt() * 5} m"
    meters < 1000 -> "${(meters / 10).toInt() * 10} m"
    meters < 10_000 -> "%.1f km".format(meters / 1000)
    else -> "${(meters / 1000).toInt()} km"
}
