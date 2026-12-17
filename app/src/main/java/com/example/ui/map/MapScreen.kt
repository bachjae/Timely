package com.example.ui.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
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
import com.example.ui.components.LocalBackdrop
import com.example.ui.components.backdropSource
import com.example.ui.components.rememberBackdrop
import androidx.compose.runtime.CompositionLocalProvider
import com.example.ui.components.IconAction
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SegmentedControl
import com.example.ui.components.glass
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
    val permissions = LocalPermissions.current
    val controller = remember { MapController() }
    val density = LocalDensity.current

    LaunchedEffect(Unit) {
        if (Locations.hasAny(context)) map.locate() else permissions.location()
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
    LaunchedEffect(routePoints) {
        controller.setRoute(routePoints)
        if (ui.guidance == null && routePoints.size > 1) {
            with(density) { controller.fit(routePoints, 140.dp.roundToPx(), 360.dp.roundToPx(), 48.dp.roundToPx()) }
        }
    }
    val g = ui.guidance
    LaunchedEffect(g?.position, g?.headingDegrees) {
        val p = g?.position ?: return@LaunchedEffect
        controller.setMe(p)
        with(density) { controller.follow(p, g.headingDegrees, 300.dp.roundToPx()) }
    }
    LaunchedEffect(g == null) { if (g == null) controller.resetCamera() }

    // Overlays sample the map alone, never themselves.
    val backdrop = rememberBackdrop()
    Box(Modifier.fillMaxSize().background(TimelyColors.Canvas)) {
        MapCanvas(
            controller, Modifier.fillMaxSize().backdropSource(backdrop),
            onLongPress = { if (ui.guidance == null) map.selectPoint(it) }
        )

        CompositionLocalProvider(LocalBackdrop provides backdrop) { when {
            g != null -> NavigationOverlay(map, g, onRecenter = {
                g.position?.let { p -> with(density) { controller.follow(p, g.headingDegrees, 300.dp.roundToPx()) } }
            })
            ui.preview != null -> RoutePreviewPanel(map, planner)
            else -> BrowseOverlay(planner, map, controller)
        } }
    }
}

@Composable
private fun BrowseOverlay(planner: PlannerViewModel, map: MapViewModel, controller: MapController) {
    val ui by map.ui.collectAsState()
    val places by planner.places.collectAsState()
    val focus = LocalFocusManager.current
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding().padding(horizontal = Space.l, vertical = Space.s)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .glass(RoundedCornerShape(Radii.Card), GlassLevel.Two, blur = true)
                    .padding(horizontal = Space.l),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = TimelyColors.TextSecondary)
                Spacer(Modifier.width(Space.m))
                Box(Modifier.weight(1f)) {
                    if (ui.query.isEmpty()) Text("Search places", style = TimelyType.Body, color = TimelyColors.TextMuted)
                    BasicTextField(
                        ui.query, map::setQuery,
                        singleLine = true,
                        textStyle = TimelyType.Body.copy(color = TimelyColors.TextPrimary),
                        cursorBrush = SolidColor(TimelyColors.Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (ui.searching) CircularProgressIndicator(Modifier.size(18.dp), color = TimelyColors.TextSecondary, strokeWidth = 2.dp)
                if (ui.query.isNotEmpty()) IconAction(Icons.Rounded.Close, "Clear search", { map.setQuery(""); focus.clearFocus() })
            }
            if (ui.results.isNotEmpty()) {
                Column(
                    Modifier
                        .padding(top = Space.s)
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .glass(RoundedCornerShape(Radii.Card), GlassLevel.Two, blur = true)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = Space.xs)
                ) {
                    ui.results.forEach { p ->
                        PlaceRow(p.name, p.address) { focus.clearFocus(); map.setQuery(""); map.select(p) }
                    }
                }
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = Space.l).padding(bottom = 108.dp).navigationBarsPadding()
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Box(
                    Modifier.size(52.dp).glass(CircleShape, GlassLevel.Two, blur = true).clickable {
                        map.locate(); ui.fix?.point?.let { controller.moveTo(it, 15.0) }
                    },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.MyLocation, "My location", tint = TimelyColors.TextPrimary) }
            }
            Spacer(Modifier.height(Space.m))
            val selected = ui.selected
            if (selected != null) {
                SelectedPlaceCard(selected, ui.fix?.point, planner, map)
            } else if (places.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(Radii.Modal), GlassLevel.Two, blur = true).padding(vertical = Space.m)
                ) {
                    Text("Saved places", style = TimelyType.TitleM, color = TimelyColors.TextPrimary, modifier = Modifier.padding(horizontal = Space.l, vertical = Space.xs))
                    places.take(4).forEach { p ->
                        val here = ui.fix?.point
                        PlaceRow(
                            p.name, p.address,
                            trailing = here?.let { formatDistance(Locations.distanceMeters(it, LatLng(p.latitude, p.longitude))) }
                        ) { map.select(Place(p.name, p.address, LatLng(p.latitude, p.longitude))) }
                    }
                }
            } else {
                Text(
                    "Search, or long-press the map to drop a pin.",
                    style = TimelyType.Label, color = TimelyColors.TextSecondary,
                    modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(Radii.Card), GlassLevel.Two, blur = true).padding(Space.l)
                )
            }
        }
    }
}

@Composable
private fun SelectedPlaceCard(p: Place, here: LatLng?, planner: PlannerViewModel, map: MapViewModel) {
    val places by planner.places.collectAsState()
    val saved = places.any { Locations.distanceMeters(LatLng(it.latitude, it.longitude), p.point) < 30 }
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(Radii.Modal), GlassLevel.Two, blur = true).padding(Space.l)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = TimelyType.TitleM, color = TimelyColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(here?.let { formatDistance(Locations.distanceMeters(it, p.point)) }, p.address).joinToString(" · "),
                    style = TimelyType.Caption, color = TimelyColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            IconAction(Icons.Rounded.Close, "Close", { map.select(null) })
        }
        Spacer(Modifier.height(Space.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            if (!saved) {
                SecondaryButton("Save", { planner.savePlace(p.name, p.address, p.point.latitude, p.point.longitude) }, Modifier.weight(1f), icon = Icons.Rounded.BookmarkAdd)
            }
            PrimaryButton("Directions", { map.preview(p) }, Modifier.weight(1f), icon = Icons.Rounded.Directions)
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
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(Space.l).navigationBarsPadding()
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
                p.error != null -> Text(p.error, style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.padding(vertical = Space.m))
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
                    PrimaryButton("Start", map::startNavigation, Modifier.fillMaxWidth(), enabled = p.route != null)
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
