package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.example.data.local.BlockItemEntity
import com.example.data.local.SavedPlaceEntity
import com.example.domain.engine.TravelOrigin
import com.example.data.remote.PlaceSearchService
import com.example.data.remote.PlaceSuggestion
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.TravelEstimate
import com.example.domain.schedule.BlockItinerary
import com.example.domain.schedule.Recurrence
import com.example.domain.engine.TravelTimeManager
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.AccentIndigoDeep
import com.example.ui.theme.AccentIndigoBg
import com.example.ui.theme.OnIndigoTint
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate450
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate600
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900

/**
 * Add / edit a time block.
 *
 * Laid out the way phone calendar apps lay out an event: the title is the first thing you touch,
 * everything else is a single-line row you tap to change, and Save lives in a header bar that
 * cannot scroll away. The previous version put every control on one long scroll with the Save
 * button last -- and because the dialog had no height cap, that button rendered past the bottom of
 * the screen with no scroll range to reach it, so a task could not be saved at all.
 *
 * Fields the scheduler needs to place a block (title, time, duration, category) stay on the face.
 * The tuning controls (energy match, buffer, lock, pin) sit behind "More options" so the common
 * case is four decisions rather than twelve.
 */
@Composable
fun AddEditTaskDialog(
    taskToEdit: TaskBlockEntity?,
    currentDateString: String,
    onDismiss: () -> Unit,
    /** The block, and whatever the user listed inside it. Items are saved with their parent. */
    onSave: (TaskBlockEntity, List<BlockItemEntity>) -> Unit,
    savedPlaces: List<SavedPlaceEntity> = emptyList(),
    /** The rest of the day, so the journey's starting point can be worked out rather than asked for. */
    dayBlocks: List<TaskBlockEntity> = emptyList(),
    /** What is already inside this block, when one is being edited. */
    existingItems: List<BlockItemEntity> = emptyList(),
    /** Who the companion is shared with, so a block can be marked as one you're both in. */
    partnerName: String = ""
) {
    // Held as a plain list rather than one state per row: the whole set is written on save, and a
    // half-saved checklist is worse than none.
    val items = remember(taskToEdit?.id) { mutableStateListOf<BlockItemEntity>().apply { addAll(existingItems) } }

    // Items arrive on a flow, so they can land after this screen is first composed. Seeding only
    // at composition meant opening a block a moment too early gave an empty list -- and saving
    // that list is what deletes everything in it. Seeded once, and never over the top of an edit.
    var itemsSeeded by remember(taskToEdit?.id) { mutableStateOf(existingItems.isNotEmpty()) }
    LaunchedEffect(existingItems) {
        if (!itemsSeeded && existingItems.isNotEmpty() && items.isEmpty()) {
            items.addAll(existingItems)
            itemsSeeded = true
        }
    }
    var title by remember { mutableStateOf(taskToEdit?.title ?: "") }
    var description by remember { mutableStateOf(taskToEdit?.description ?: "") }
    var category by remember { mutableStateOf(taskToEdit?.category ?: "Deep Work") }
    var startMinutes by remember { mutableIntStateOf(taskToEdit?.startTimeMinutes ?: 540) }
    var durationMinutes by remember { mutableIntStateOf(taskToEdit?.durationMinutes ?: 60) }
    /**
     * Whether the user has committed to a start time.
     *
     * A new block begins without one. Making someone pick a time before they can write anything
     * down is the friction that stops a plan being made at all -- most of what people want to do
     * has no natural hour, it just has to happen. Left off, Auto-Schedule finds the slot.
     */
    var hasFixedTime by remember { mutableStateOf(taskToEdit?.hasFixedTime ?: (taskToEdit != null)) }
    var durationChosen by remember { mutableStateOf(taskToEdit?.isDurationEstimated != true) }
    var energyLevel by remember { mutableStateOf(taskToEdit?.energyLevel ?: "HIGH_DEEP") }
    var location by remember { mutableStateOf(taskToEdit?.location ?: "") }
    var originLocation by remember { mutableStateOf(taskToEdit?.originLocation ?: "") }
    var returnsHomeAfter by remember { mutableStateOf(taskToEdit?.returnsHomeAfter ?: false) }
    var isSharedWithPartner by remember { mutableStateOf(taskToEdit?.isSharedWithPartner ?: false) }
    // Only the first of a series carries the rule; an occurrence shows it read-only, because
    // editing "every Tuesday" from inside one Tuesday is how people accidentally rewrite a month.
    var recurrenceRule by remember { mutableStateOf(taskToEdit?.recurrenceRule ?: "") }
    val isGeneratedOccurrence = (taskToEdit?.recurrenceParentId ?: 0L) != 0L
    var overrideOrigin by remember { mutableStateOf(false) }
    var travelTimeMinutes by remember { mutableIntStateOf(taskToEdit?.travelTimeMinutes ?: 0) }
    var travelMode by remember { mutableStateOf(taskToEdit?.travelMode ?: "DRIVING") }
    var isPinned by remember { mutableStateOf(taskToEdit?.isPinned ?: false) }
    var isDefensiveLocked by remember { mutableStateOf(taskToEdit?.isDefensiveLocked ?: false) }
    var bufferMinutes by remember { mutableIntStateOf(taskToEdit?.bufferMinutes ?: 10) }
    var isBacklog by remember { mutableStateOf(taskToEdit?.isBacklog ?: false) }
    var latitude by remember { mutableStateOf(taskToEdit?.latitude) }
    var longitude by remember { mutableStateOf(taskToEdit?.longitude) }
    var formattedAddress by remember { mutableStateOf(taskToEdit?.formattedAddress) }
    var distanceKm by remember { mutableStateOf(taskToEdit?.distanceKm) }

    // Address search: which field is being searched, and what came back.
    var searchingField by remember { mutableStateOf<String?>(null) }
    var suggestions by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchFailure by remember { mutableStateOf<PlaceSearchService.Failure?>(null) }

    var showMoreOptions by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDurationPicker by remember { mutableStateOf(false) }
    var travelState by remember { mutableStateOf<TravelEstimate?>(null) }
    var isResolvingTravel by remember { mutableStateOf(false) }

    // Travel is only worth resolving once there is somewhere to go and somewhere to leave from.
    // Anything short of both is left blank rather than guessed at.
    // Worked out from the day, not asked for. See TravelOrigin.
    val inferredOrigin = remember(dayBlocks, startMinutes, originLocation, taskToEdit?.id) {
        TravelOrigin.forBlock(
            dayBlocks = dayBlocks,
            startMinutes = startMinutes,
            explicitOrigin = originLocation,
            excludeId = taskToEdit?.id ?: 0L
        )
    }
    val originDescription = remember(dayBlocks, startMinutes, originLocation, taskToEdit?.id) {
        TravelOrigin.describe(
            dayBlocks = dayBlocks,
            startMinutes = startMinutes,
            explicitOrigin = originLocation,
            excludeId = taskToEdit?.id ?: 0L
        )
    }

    // Look up whichever location field is being edited, a beat after typing stops.
    //
    // The old design geocoded the raw text and silently took the first hit, so "Gym" resolved to
    // somebody's gym on another continent with nothing on screen to say so. Candidates are shown
    // and the user picks; only then does the block carry coordinates.
    LaunchedEffect(searchingField, location, originLocation) {
        val query = when (searchingField) {
            "destination" -> location
            "origin" -> originLocation
            else -> null
        }
        if (query == null || query.isBlank()) {
            suggestions = emptyList()
            searchFailure = null
            return@LaunchedEffect
        }
        // A saved place is already resolved; there is nothing to search for.
        if (savedPlaces.any { it.label.equals(query.trim(), ignoreCase = true) }) {
            suggestions = emptyList()
            searchFailure = null
            return@LaunchedEffect
        }
        delay(ADDRESS_SEARCH_DEBOUNCE_MILLIS)
        isSearching = true
        val outcome = PlaceSearchService.searchDetailed(query)
        isSearching = false
        suggestions = outcome.suggestions
        // Kept apart on purpose: "nothing by that name" is a typo the user can fix, "couldn't
        // reach the service" is not, and showing the first for the second wastes their time.
        searchFailure = outcome.failure
    }

    LaunchedEffect(location, inferredOrigin, travelMode, savedPlaces) {
        val destination = location.trim()
        val origin = inferredOrigin.trim()
        if (destination.isBlank() || origin.isBlank()) {
            travelState = null
            isResolvingTravel = false
            return@LaunchedEffect
        }
        isResolvingTravel = true
        // "Gym" means nothing to a map, but it means something here. A name that matches a saved
        // place is swapped for the address that place was geocoded from, so the short label the
        // user actually types still produces a real route.
        val estimate = TravelTimeManager.estimateRoute(
            origin = savedPlaces.addressFor(origin),
            destination = savedPlaces.addressFor(destination),
            mode = travelMode,
            // The exact points, when we have them: either picked from the search list or stored
            // against a saved place. Passing these stops the router being handed re-geocoded text.
            originPoint = savedPlaces.pointFor(origin),
            destinationPoint = latitude?.let { lat ->
                longitude?.let { lon -> TravelTimeManager.GeoPoint(lat, lon, destination) }
            } ?: savedPlaces.pointFor(destination)
        )
        travelState = estimate
        isResolvingTravel = false
        if (estimate is TravelEstimate.Routed) {
            latitude = estimate.destinationLatitude
            longitude = estimate.destinationLongitude
            formattedAddress = estimate.destinationAddress
            distanceKm = estimate.distanceKm
            // An implausible result is shown but never applied on its own. Silently reserving six
            // hours because a place name matched somewhere on another continent is how a whole
            // day gets wrecked without the user touching anything.
            if (!estimate.needsConfirmation) travelTimeMinutes = estimate.durationMinutes
        }
    }

    val categories = listOf("Deep Work", "Essential", "Work", "Health", "Exercise", "Relationship", "Home")
    val endMinutes = startMinutes + durationMinutes

    // Until the user names a length themselves, the block takes the typical length for its kind.
    // Something is better than nothing here: a block with no duration cannot be placed at all, and
    // "45 minutes, adjustable" is a far better starting point than an empty required field.
    LaunchedEffect(category, durationChosen) {
        if (!durationChosen) durationMinutes = typicalDurationFor(category)
    }

    // A full-screen overlay in the normal composition, not a Dialog.
    //
    // `Dialog` puts the content in its own window, and that window is sized to its content rather
    // than to the screen -- `usePlatformDefaultWidth = false` frees the width but not the height.
    // A form taller than the display therefore measured against constraints larger than the
    // screen: the Save header stayed put but the body ran off the bottom with no scroll range,
    // which is why the button and the lower half of the form could not be reached. Rendered here,
    // it gets the real window constraints and real insets, exactly like the focus session does.
    BackHandler(onBack = onDismiss)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {

                // --- Header: never scrolls, so Save is always one tap away ---
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .statusBarsPadding()
                        .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cancel_task")) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = Slate600)
                    }
                    Text(
                        text = if (taskToEdit == null) "New block" else "Edit block",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Slate900,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp)
                    )
                    TextButton(
                        onClick = {
                            if (title.isNotBlank()) {
                                onSave(
                                    TaskBlockEntity(
                                        id = taskToEdit?.id ?: 0L,
                                        title = title.trim(),
                                        description = description.trim(),
                                        category = category,
                                        dateString = taskToEdit?.dateString ?: currentDateString,
                                        startTimeMinutes = startMinutes,
                                        durationMinutes = durationMinutes,
                                        hasFixedTime = hasFixedTime,
                                        isDurationEstimated = !durationChosen,
                                        isCompleted = taskToEdit?.isCompleted ?: false,
                                        energyLevel = energyLevel,
                                        isPinned = isPinned,
                                        isDefensiveLocked = isDefensiveLocked,
                                        bufferMinutes = bufferMinutes,
                                        isBacklog = isBacklog,
                                        calendarSource = taskToEdit?.calendarSource ?: "LOCAL",
                                        externalUid = taskToEdit?.externalUid ?: "",
                                        calendarSubscriptionId = taskToEdit?.calendarSubscriptionId ?: 0L,
                                        actualMinutesSpent = taskToEdit?.actualMinutesSpent ?: 0,
                                        notes = taskToEdit?.notes ?: "",
                                        location = location.trim(),
                                        originLocation = if (location.isBlank()) "" else inferredOrigin,
                                        returnsHomeAfter = returnsHomeAfter,
                                        isSharedWithPartner = isSharedWithPartner,
                                        recurrenceRule = if (isGeneratedOccurrence) "" else recurrenceRule,
                                        recurrenceParentId = taskToEdit?.recurrenceParentId ?: 0L,
                                        recurrenceEndDate = taskToEdit?.recurrenceEndDate ?: "",
                                        recurrenceExceptionsCsv = taskToEdit?.recurrenceExceptionsCsv ?: "",
                                        travelTimeMinutes = travelTimeMinutes,
                                        travelMode = travelMode,
                                        latitude = latitude,
                                        longitude = longitude,
                                        formattedAddress = formattedAddress,
                                        distanceKm = distanceKm
                                    ),
                                    items.filter { it.title.isNotBlank() }
                                )
                            }
                        },
                        enabled = title.isNotBlank(),
                        modifier = Modifier.testTag("btn_save_task")
                    ) {
                        Text(
                            text = "Save",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (title.isNotBlank()) AccentIndigo else Slate400
                        )
                    }
                }
                HorizontalDivider(color = Slate200)

                // --- Body ---
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 32.dp)
                ) {
                    // Title, as the first and largest thing on the screen.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 20.dp, vertical = 20.dp)
                    ) {
                        BasicTextField(
                            value = title,
                            onValueChange = { title = it },
                            textStyle = MaterialTheme.typography.headlineSmall.copy(
                                color = Slate900,
                                fontWeight = FontWeight.Bold
                            ),
                            cursorBrush = SolidColor(AccentIndigo),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_task_title"),
                            decorationBox = { inner ->
                                if (title.isEmpty()) {
                                    Text(
                                        text = "Add a title",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = Slate400
                                    )
                                }
                                inner()
                            }
                        )
                    }

                    SectionGap()

                    // --- When ---
                    RowGroup {
                        DetailRow(
                            icon = Icons.Filled.Schedule,
                            label = "Starts",
                            value = if (hasFixedTime) formatClockTime(startMinutes) else "Timely picks",
                            supporting = if (hasFixedTime) null else "Fitted around the rest of your day",
                            testTag = "row_task_start",
                            onClick = { showTimePicker = true }
                        )
                        // One tap back to "you decide". Without it, choosing a time once would
                        // lock the block to the clock for good.
                        if (hasFixedTime) {
                            RowDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { hasFixedTime = false }
                                    .padding(start = 60.dp, end = 20.dp, top = 4.dp, bottom = 10.dp)
                                    .testTag("btn_clear_start_time")
                            ) {
                                Text(
                                    text = "Let Timely choose the time instead",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = AccentIndigo
                                )
                            }
                        }
                        RowDivider()
                        DetailRow(
                            icon = Icons.Filled.Timelapse,
                            label = "Lasts",
                            value = formatDuration(durationMinutes),
                            supporting = when {
                                !durationChosen -> "Typical for ${category.lowercase()} — tap to change"
                                hasFixedTime -> "Ends ${formatClockTime(endMinutes)}"
                                else -> null
                            },
                            testTag = "row_task_duration",
                            onClick = { showDurationPicker = !showDurationPicker }
                        )
                        AnimatedVisibility(visible = showDurationPicker) {
                            DurationPicker(
                                minutes = durationMinutes,
                                onChange = {
                                    durationMinutes = it
                                    durationChosen = true
                                }
                            )
                        }
                    }

                    SectionGap()

                    // --- What kind ---
                    RowGroup {
                        LabelledBlock(label = "Category") {
                            ChipStrip(
                                options = categories,
                                selected = category,
                                label = { it },
                                onSelect = { category = it },
                                testTagPrefix = "chip_category"
                            )
                        }
                    }

                    RowGroup {
                        LabelledBlock(label = "Repeats") {
                            if (isGeneratedOccurrence) {
                                Text(
                                    text = "One of a repeating series. Change the repeat on the first one.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Slate500,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                )
                            } else {
                                ChipStrip(
                                    options = listOf("") + Recurrence.OFFERED,
                                    selected = recurrenceRule,
                                    label = { Recurrence.label(it) },
                                    onSelect = { recurrenceRule = it },
                                    testTagPrefix = "chip_repeat"
                                )
                            }
                        }
                    }

                    SectionGap()

                    // --- What's inside this block ---
                    RowGroup {
                        BlockItemsSection(
                            items = items,
                            savedPlaces = savedPlaces,
                            blockStartMinutes = startMinutes,
                            blockMinutes = durationMinutes,
                            startingAt = location.ifBlank { inferredOrigin },
                            onResizeBlock = {
                                durationMinutes = it
                                // The user chose this length by accepting it, so the category
                                // default must stop overwriting it a moment later.
                                durationChosen = true
                            }
                        )
                    }

                    SectionGap()

                    // --- Where ---
                    RowGroup {
                        InlineFieldRow(
                            icon = Icons.Filled.LocationOn,
                            placeholder = "Add a location",
                            value = location,
                            onValueChange = {
                                location = it
                                searchingField = "destination"
                                // The typed text no longer describes the pinned point.
                                latitude = null
                                longitude = null
                                formattedAddress = null
                            },
                            testTag = "input_task_location"
                        )
                        if (searchingField == "destination") {
                            AddressSuggestions(
                                suggestions = suggestions,
                                isSearching = isSearching,
                                failure = searchFailure,
                                onPick = { picked ->
                                    location = picked.fullAddress
                                    latitude = picked.latitude
                                    longitude = picked.longitude
                                    formattedAddress = picked.fullAddress
                                    suggestions = emptyList()
                                    searchingField = null
                                }
                            )
                        }
                        // Places the user has named, one tap away. Typing a full address into
                        // every block is what stops travel times ever being used.
                        if (savedPlaces.isNotEmpty()) {
                            PlaceChips(
                                places = savedPlaces,
                                onPick = { location = it.label },
                                testTagPrefix = "chip_place_dest"
                            )
                        }
                        if (location.isNotBlank()) {
                            RowDivider()

                            // Where you're coming from, stated rather than asked for.
                            //
                            // This used to be an empty text field, and travel was only measured
                            // when both ends were filled -- so anyone who entered just a
                            // destination, which is everyone, got no journey at all and concluded
                            // the location feature was broken.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { overrideOrigin = !overrideOrigin }
                                    .heightIn(min = 56.dp)
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                                    .testTag("row_task_origin"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DirectionsCar,
                                    contentDescription = null,
                                    tint = Slate500,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = originDescription,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Slate900,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (overrideOrigin) "Tap to go back to working it out" else "Tap to set it yourself",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Slate450
                                    )
                                }
                            }

                            if (overrideOrigin) {
                                InlineFieldRow(
                                    icon = Icons.Filled.LocationOn,
                                    placeholder = "Starting from…",
                                    value = originLocation,
                                    onValueChange = {
                                        originLocation = it
                                        searchingField = "origin"
                                    },
                                    testTag = "input_task_origin"
                                )
                                if (savedPlaces.isNotEmpty()) {
                                    PlaceChips(
                                        places = savedPlaces,
                                        onPick = { originLocation = it.label },
                                        testTagPrefix = "chip_place_origin"
                                    )
                                }
                                if (searchingField == "origin") {
                                    AddressSuggestions(
                                        suggestions = suggestions,
                                        isSearching = isSearching,
                                        failure = searchFailure,
                                        onPick = { picked ->
                                            originLocation = picked.fullAddress
                                            suggestions = emptyList()
                                            searchingField = null
                                        }
                                    )
                                }
                            }

                            RowDivider()
                            ToggleRow(
                                icon = Icons.Filled.Home,
                                label = "Head home afterwards",
                                supporting = "The next block's journey starts from home, not here.",
                                checked = returnsHomeAfter,
                                onCheckedChange = { returnsHomeAfter = it }
                            )
                            if (savedPlaces.isNotEmpty()) {
                                PlaceChips(
                                    places = savedPlaces,
                                    onPick = { originLocation = it.label },
                                    testTagPrefix = "chip_place_origin"
                                )
                            }
                            RowDivider()
                            TravelSummary(
                                estimate = travelState,
                                isResolving = isResolvingTravel,
                                travelMode = travelMode,
                                originBlank = inferredOrigin.isBlank(),
                                startMinutes = startMinutes,
                                travelTimeMinutes = travelTimeMinutes,
                                onModeChange = { travelMode = it },
                                onTravelTimeChange = { travelTimeMinutes = it }
                            )
                        }
                    }

                    SectionGap()

                    // --- Notes ---
                    RowGroup {
                        InlineFieldRow(
                            icon = Icons.Filled.Notes,
                            placeholder = "Add notes",
                            value = description,
                            onValueChange = { description = it },
                            singleLine = false,
                            testTag = "input_task_notes"
                        )
                    }

                    SectionGap()

                    // --- Everything the scheduler can decide for you ---
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable { showMoreOptions = !showMoreOptions }
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                            .testTag("btn_more_options"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "More options",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Slate600,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (showMoreOptions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = Slate500
                        )
                    }

                    AnimatedVisibility(visible = showMoreOptions) {
                        // Same surface as the rows above it -- expanded, this section was
                        // rendering straight onto the page background.
                        Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                            FullDivider()
                            LabelledBlock(
                                label = "Energy match",
                                supporting = "Which part of your rhythm this belongs in."
                            ) {
                                ChipStrip(
                                    options = listOf(
                                        "HIGH_DEEP", "MEDIUM_COLLAB", "LOW_SHALLOW", "EVENING_ROUTINE"
                                    ),
                                    selected = energyLevel,
                                    label = { energyLabel(it) },
                                    onSelect = { energyLevel = it },
                                    testTagPrefix = "chip_energy"
                                )
                            }
                            FullDivider()
                            LabelledBlock(
                                label = "Buffer after",
                                supporting = "Breathing room before the next block starts."
                            ) {
                                ChipStrip(
                                    options = listOf(0, 5, 10, 15, 30),
                                    selected = bufferMinutes,
                                    label = { if (it == 0) "None" else "$it min" },
                                    onSelect = { bufferMinutes = it },
                                    testTagPrefix = "chip_buffer"
                                )
                            }
                            FullDivider()
                            ToggleRow(
                                icon = Icons.Filled.Lock,
                                label = "Show as busy",
                                supporting = "Keeps other blocks from overlapping this one.",
                                checked = isDefensiveLocked,
                                onCheckedChange = { isDefensiveLocked = it }
                            )
                            FullDivider()
                            ToggleRow(
                                icon = Icons.Filled.PushPin,
                                label = "Pin to this time",
                                supporting = "Auto-Schedule will leave it exactly here.",
                                checked = isPinned,
                                onCheckedChange = { isPinned = it }
                            )
                            if (partnerName.isNotBlank()) {
                                FullDivider()
                                // Its title crosses to them whatever the sharing level says. The
                                // level is about privacy, and a block they are also in is not
                                // private from them -- they are standing in it.
                                ToggleRow(
                                    icon = Icons.Filled.Home,
                                    label = "$partnerName and I are both in this",
                                    supporting = "They see it by name on their day, whatever else you share.",
                                    checked = isSharedWithPartner,
                                    onCheckedChange = { isSharedWithPartner = it }
                                )
                            }
                            FullDivider()
                            ToggleRow(
                                icon = Icons.Filled.Inbox,
                                label = "Keep in backlog",
                                supporting = "Unscheduled until you or Auto-Schedule place it.",
                                checked = isBacklog,
                                onCheckedChange = { isBacklog = it }
                            )
                        }
                    }

                Spacer(modifier = Modifier.height(16.dp).navigationBarsPadding())
            }
        }
    }

    if (showTimePicker) {
        TimeWheelDialog(
            title = "Start time",
            initialMinutes = startMinutes,
            onDismiss = { showTimePicker = false },
            onConfirm = {
                startMinutes = it
                hasFixedTime = true
                showTimePicker = false
            }
        )
    }
}

/**
 * The places the search came back with, or an honest line saying it found none.
 *
 * Nothing is resolved until one of these is tapped, so the app cannot quietly attach the wrong
 * coordinates to a block.
 */
@Composable
private fun AddressSuggestions(
    suggestions: List<PlaceSuggestion>,
    isSearching: Boolean,
    failure: PlaceSearchService.Failure?,
    onPick: (PlaceSuggestion) -> Unit
) {
    when {
        isSearching -> {
            Text(
                text = "Searching…",
                style = MaterialTheme.typography.labelMedium,
                color = Slate500,
                modifier = Modifier.padding(start = 60.dp, end = 20.dp, bottom = 12.dp)
            )
        }

        failure != null && failure != PlaceSearchService.Failure.TOO_SHORT -> {
            Text(
                text = failure.message,
                style = MaterialTheme.typography.labelMedium,
                color = Slate500,
                modifier = Modifier
                    .padding(start = 60.dp, end = 20.dp, bottom = 12.dp)
                    .testTag("text_search_failure")
            )
        }

        suggestions.isNotEmpty() -> {
            Column(modifier = Modifier.padding(bottom = 8.dp)) {
                suggestions.forEach { suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(suggestion) }
                            .padding(start = 60.dp, end = 20.dp, top = 10.dp, bottom = 10.dp)
                            .testTag("suggestion_${suggestion.label}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocationOn,
                            contentDescription = null,
                            tint = Slate400,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = suggestion.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Slate900,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (suggestion.detail.isNotBlank()) {
                                Text(
                                    text = suggestion.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate500,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How long typing has to stop before a lookup is worth making. */
private const val ADDRESS_SEARCH_DEBOUNCE_MILLIS = 450L

/**
 * Expands a saved place's name into the address it was geocoded from.
 *
 * Anything that is not a saved place is passed through untouched, so a one-off address typed
 * straight into the field still works.
 */
private fun List<SavedPlaceEntity>.pointFor(value: String): TravelTimeManager.GeoPoint? {
    val place = firstOrNull { it.label.equals(value.trim(), ignoreCase = true) } ?: return null
    val lat = place.latitude ?: return null
    val lon = place.longitude ?: return null
    return TravelTimeManager.GeoPoint(lat, lon, place.address.ifBlank { place.label })
}

private fun List<SavedPlaceEntity>.addressFor(value: String): String {
    val place = firstOrNull { it.label.equals(value.trim(), ignoreCase = true) } ?: return value
    return place.address.ifBlank { value }
}

/**
 * The places the user has named, as one-tap chips.
 *
 * A saved place is geocoded once when it is created, so picking one here gives the router a real
 * pair of coordinates rather than a free-text string it has to guess at every time.
 */
@Composable
private fun PlaceChips(
    places: List<SavedPlaceEntity>,
    onPick: (SavedPlaceEntity) -> Unit,
    testTagPrefix: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 60.dp, end = 20.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        places.forEach { place ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Slate100,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onPick(place) }
                    .testTag("${testTagPrefix}_${place.id}")
            ) {
                Text(
                    text = place.label,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Slate700,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * How long a block of this kind usually runs.
 *
 * Used only until the user says otherwise. The point is that a duration is never *required*:
 * a block with a sensible default can be scheduled, and one with a blank field cannot.
 */
private fun typicalDurationFor(category: String): Int = when (category) {
    "Deep Work" -> 90
    "Work" -> 60
    "Essential" -> 30
    "Health" -> 30
    "Exercise" -> 45
    "Relationship" -> 60
    "Home" -> 30
    else -> 45
}

// --- Row vocabulary -------------------------------------------------------------------------
//
// One set of primitives for every row in this dialog, so label-to-value spacing is decided once
// rather than re-guessed per row. Text was running flush into its neighbours all over the old
// layout; these enforce a 16.dp gutter and a 56.dp minimum touch target throughout.

@Composable
private fun RowGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        content()
    }
}

@Composable
private fun SectionGap() {
    Spacer(modifier = Modifier.height(12.dp))
}

/** Divider inset past the leading icon column, for rows that have one. */
@Composable
private fun RowDivider() {
    HorizontalDivider(
        color = Slate200,
        modifier = Modifier.padding(start = 60.dp)
    )
}

/** Full-bleed divider, for blocks with no leading icon to align to. */
@Composable
private fun FullDivider() {
    HorizontalDivider(color = Slate200)
}

@Composable
private fun DetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    supporting: String? = null,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Slate500, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Slate600,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                color = Slate900
            )
            if (supporting != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate450
                )
            }
        }
    }
}

@Composable
private fun InlineFieldRow(
    icon: ImageVector,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = true,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Slate500,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
        )
        Spacer(modifier = Modifier.width(20.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Slate900),
            cursorBrush = SolidColor(AccentIndigo),
            singleLine = singleLine,
            modifier = Modifier
                .weight(1f)
                .testTag(testTag),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Slate400
                    )
                }
                inner()
            }
        )
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    label: String,
    supporting: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Slate500, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = Slate900
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = supporting,
                style = MaterialTheme.typography.labelSmall,
                color = Slate500
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AccentIndigo
            )
        )
    }
}

@Composable
private fun LabelledBlock(
    label: String,
    supporting: String? = null,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.padding(top = 16.dp, bottom = 16.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = Slate600,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp)
        )
        if (supporting != null) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = supporting,
                style = MaterialTheme.typography.labelSmall,
                color = Slate500,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun <T> ChipStrip(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    testTagPrefix: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) AccentIndigoDeep else Slate100)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) AccentIndigo else Slate200,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("${testTagPrefix}_$option"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(option),
                    color = if (isSelected) Color.White else Slate600,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

/**
 * What we actually know about the journey.
 *
 * Every branch here says something true: routed distance and duration when the router answered,
 * an explicit "couldn't work it out" when it did not. It never falls back to a plausible-looking
 * number, which is what the previous version did.
 */
@Composable
private fun TravelSummary(
    estimate: TravelEstimate?,
    isResolving: Boolean,
    travelMode: String,
    originBlank: Boolean,
    startMinutes: Int,
    travelTimeMinutes: Int,
    onModeChange: (String) -> Unit,
    onTravelTimeChange: (Int) -> Unit
) {
    // Tightened throughout. This section had 16.dp above and below plus 12-14.dp between every
    // element, so a three-line summary occupied most of a phone screen on its own.
    Column(modifier = Modifier.padding(top = 10.dp, bottom = 10.dp)) {
        Text(
            text = "Getting there",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = Slate600,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        ChipStrip(
            options = TravelTimeManager.TRAVEL_MODES.map { it.first },
            selected = travelMode,
            label = { key -> TravelTimeManager.TRAVEL_MODES.first { it.first == key }.second },
            onSelect = onModeChange,
            testTagPrefix = "chip_travel_mode"
        )
        Spacer(modifier = Modifier.height(8.dp))

        val routed = estimate as? TravelEstimate.Routed
        val message: String = when {
            originBlank -> "Add where you're coming from and I'll measure the route."
            isResolving -> "Measuring the route…"
            routed != null -> {
                val departure = formatClockTime(startMinutes - routed.durationMinutes)
                val basis = if (routed.durationIsMeasured) {
                    "${routed.formattedDistance} by road."
                } else {
                    "${routed.formattedDistance} by road — the time is estimated from that " +
                        "distance, not measured for ${getModeWord(travelMode)}."
                }
                if (routed.needsConfirmation) {
                    // Named plainly, with both ends shown below, because the user is the only one
                    // who can tell "I really do drive three hours" from "that pin is wrong".
                    "That routes as ${routed.formattedDistance}, about " +
                        "${formatDuration(routed.durationMinutes)}. That looks wrong — check the " +
                        "two addresses below, or set the time yourself."
                } else {
                    "Leave by $departure · ${formatDuration(routed.durationMinutes)} · $basis"
                }
            }
            estimate is TravelEstimate.Unavailable -> estimate.reason
            else -> "Add where you're coming from and I'll measure the route."
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (routed != null) AccentIndigoBg else Slate100)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                // On the pale indigo tint, the accent itself only reaches 3.55:1 at this size.
                color = if (routed != null) OnIndigoTint else Slate600,
                textAlign = TextAlign.Start,
                modifier = Modifier.testTag("text_travel_summary")
            )
        }

        if (routed != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                // Both ends, not just the destination. When a route comes back absurd it is
                // because one of these resolved somewhere unexpected, and the only way to see
                // that is to be shown what was actually used.
                text = if (routed.needsConfirmation && routed.originAddress.isNotBlank()) {
                    "${routed.originAddress}  →  ${routed.destinationAddress}"
                } else {
                    routed.destinationAddress
                },
                style = MaterialTheme.typography.labelSmall,
                color = Slate450,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }

        // When the route could not be measured, the user still needs a way to reserve the time --
        // otherwise refusing to guess would cost them the feature entirely.
        // Also offered when a routed answer looks wrong, so the user can override it rather than
        // being stuck with six hours they did not ask for.
        if ((routed == null || routed.needsConfirmation) && !isResolving && !originBlank) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Set it yourself",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = Slate600,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            ChipStrip(
                options = listOf(0, 10, 15, 20, 30, 45, 60, 90),
                selected = travelTimeMinutes,
                label = { if (it == 0) "None" else formatDuration(it) },
                onSelect = onTravelTimeChange,
                testTagPrefix = "chip_travel_time"
            )
        }
    }
}

private fun getModeWord(mode: String): String = when (mode.uppercase()) {
    "WALKING" -> "walking"
    "CYCLING" -> "cycling"
    "TRANSIT" -> "transit"
    else -> "driving"
}

private fun energyLabel(key: String): String = when (key) {
    "HIGH_DEEP" -> "Deep focus"
    "MEDIUM_COLLAB" -> "Collaborative"
    "LOW_SHALLOW" -> "Light admin"
    "EVENING_ROUTINE" -> "Wind-down"
    else -> key
}

/**
 * How long a block lasts, typed rather than picked from a list.
 *
 * The eight preset chips covered the common cases and nothing else: a 25-minute pomodoro, a
 * 50-minute lesson, an 80-minute film, a 3h20 flight were all unreachable, so the block was saved
 * at whichever preset was nearest and the schedule was wrong by design. The presets are still
 * here, because most durations really are round, but they are now shortcuts into a field rather
 * than the only way in.
 *
 * Hours and minutes are separate fields because "1h 45m" is how people hold the number. Minutes
 * above 59 roll into hours rather than being rejected — someone typing "90" into the minutes box
 * means an hour and a half, and telling them off for it would be pedantry.
 */
@Composable
private fun DurationPicker(
    minutes: Int,
    onChange: (Int) -> Unit
) {
    val hoursPart = minutes / 60
    val minutesPart = minutes % 60

    Column(modifier = Modifier.padding(start = 60.dp, end = 20.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NumberField(
                value = hoursPart,
                suffix = "h",
                maxValue = 23,
                testTag = "input_duration_hours",
                onValueChange = { onChange(clampDuration(it * 60 + minutesPart)) }
            )
            Spacer(modifier = Modifier.width(14.dp))
            NumberField(
                value = minutesPart,
                suffix = "m",
                // 90 typed here means an hour and a half. Rejecting it would be pedantry.
                maxValue = 59 * 60,
                testTag = "input_duration_minutes",
                onValueChange = { onChange(clampDuration(hoursPart * 60 + it)) }
            )
            Spacer(modifier = Modifier.width(16.dp))
            StepButton("−5", "btn_duration_minus") { onChange(clampDuration(minutes - 5)) }
            Spacer(modifier = Modifier.width(8.dp))
            StepButton("+5", "btn_duration_plus") { onChange(clampDuration(minutes + 5)) }
        }

        Spacer(modifier = Modifier.height(10.dp))
        ChipStrip(
            options = listOf(15, 25, 30, 45, 50, 60, 90, 120, 180),
            selected = minutes,
            label = { formatDuration(it) },
            onSelect = { onChange(it) },
            testTagPrefix = "chip_duration"
        )
    }
}

/** A block runs from a minute to a full day; anything outside that cannot be drawn or scheduled. */
private fun clampDuration(minutes: Int): Int = minutes.coerceIn(1, 24 * 60)

@Composable
private fun NumberField(
    value: Int,
    suffix: String,
    maxValue: Int,
    testTag: String,
    onValueChange: (Int) -> Unit
) {
    // Held locally so the box can be empty mid-edit.
    //
    // Keyed on nothing, deliberately. Keying it on `value` -- which is what this did -- meant every
    // keystroke reset the box from the model, and deleting the last digit set the model to 0,
    // changed the key, and snapped "0" straight back in. The field could not be cleared at all.
    // Instead the text follows the model only when the two have genuinely diverged, which is a
    // change from outside (a preset chip, or ±5) rather than from this keyboard.
    var text by remember { mutableStateOf(value.toString()) }
    if ((text.toIntOrNull() ?: -1) != value && !(text.isEmpty() && value == 0)) {
        text = value.toString()
    }

    Row(verticalAlignment = Alignment.Bottom) {
        BasicTextField(
            value = text,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(4)
                text = digits
                val parsed = digits.toIntOrNull() ?: 0
                onValueChange(parsed.coerceAtMost(maxValue))
            },
            textStyle = MaterialTheme.typography.titleMedium.copy(
                color = Slate900,
                fontWeight = FontWeight.Bold
            ),
            cursorBrush = SolidColor(AccentIndigo),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .widthIn(min = 34.dp)
                .testTag(testTag),
            decorationBox = { inner ->
                Box {
                    if (text.isEmpty()) {
                        Text("0", style = MaterialTheme.typography.titleMedium, color = Slate400)
                    }
                    inner()
                }
            }
        )
        Text(
            text = suffix,
            style = MaterialTheme.typography.bodyMedium,
            color = Slate500,
            modifier = Modifier.padding(start = 2.dp, bottom = 1.dp)
        )
    }
}

@Composable
private fun StepButton(label: String, testTag: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Slate100,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = Slate700,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}


/**
 * The tasks that happen inside this block.
 *
 * The case this exists for: a nine-to-five "Work" block that contains the day's actual work, two
 * of which are at the bank and the post office. Recording those as top-level blocks was the only
 * option before, and it broke both the schedule (a day of eight ten-minute fragments) and the
 * counting (each fragment worth as much as a real block).
 *
 * These are real tasks, not a checklist. Each carries its own length, optionally its own start
 * time, and its own journey — because the errand case demands all three: the dentist inside an
 * "Errands" afternoon is at 2:15 whatever else happens, and the twenty minutes to get there come
 * out of the same afternoon. Travel inside a block is time out of that block, so it is counted in
 * the block's own accounting and the block can be resized in one tap to hold what is in it.
 *
 * What items still do not do: reach the hour grid, or earn anything. Only the block does.
 */
@Composable
private fun BlockItemsSection(
    items: SnapshotStateList<BlockItemEntity>,
    savedPlaces: List<SavedPlaceEntity>,
    /** When the block itself starts, so an item's own clock has something to sit on. */
    blockStartMinutes: Int,
    blockMinutes: Int,
    /** Where the user is when the block starts, so the first journey inside it is counted once. */
    startingAt: String,
    /** One tap to make the block long enough for what is in it, travel included. */
    onResizeBlock: (Int) -> Unit
) {
    var expandedItemId by remember { mutableStateOf<Long?>(null) }
    var nextTempId by remember { mutableLongStateOf(-1L) }

    // A stand-in for the block being edited. The layout engine only reads its start, length and
    // origin, and using the real draft values means what the editor shows is what the card will.
    val draftParent = TaskBlockEntity(
        title = "",
        dateString = "",
        startTimeMinutes = blockStartMinutes,
        durationMinutes = blockMinutes,
        location = startingAt
    )
    val laidOut = remember(items.toList(), blockStartMinutes, blockMinutes, startingAt) {
        BlockItinerary.layOut(draftParent, items.toList(), startingAt)
    }
    val placedById = laidOut.placements.associateBy { it.item.id }
    val usedMinutes = BlockItinerary.requiredMinutes(items.toList(), startingAt)

    Column(modifier = Modifier.padding(vertical = 6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.FormatListBulleted,
                contentDescription = null,
                tint = Slate500,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Inside this block",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Slate900
                )
                Text(
                    text = when {
                        items.isEmpty() -> "Tasks to do during it — they don't get their own slot"
                        usedMinutes == 0 -> "${items.size} task${if (items.size == 1) "" else "s"}, none timed"
                        !laidOut.fits ->
                            "${formatDuration(usedMinutes)} of tasks — ${formatDuration(laidOut.overflowMinutes)} more than the block holds"
                        laidOut.travelMinutes > 0 ->
                            "${formatDuration(usedMinutes)} of ${formatDuration(blockMinutes)} used · ${laidOut.travelMinutes}m of it travel"
                        else -> "${formatDuration(usedMinutes)} of ${formatDuration(blockMinutes)} used"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!laidOut.fits) Color(0xFFB45309) else Slate500,
                    modifier = Modifier.testTag("text_items_summary")
                )
            }
        }

        // Offered, never done automatically. Stretching a block on the user's behalf moves
        // everything after it, and that is their decision to make, not the app's.
        if (!laidOut.fits) {
            val fitted = BlockItinerary.fittedDuration(draftParent, items.toList())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onResizeBlock(fitted) }
                    .padding(start = 60.dp, end = 20.dp, top = 2.dp, bottom = 8.dp)
                    .testTag("btn_fit_block"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = AccentIndigo,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Make the block ${formatDuration(fitted)} so it all fits",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = AccentIndigo
                )
            }
        }

        items.forEachIndexed { index, item ->
            BlockItemRow(
                item = item,
                expanded = expandedItemId == item.id,
                savedPlaces = savedPlaces,
                blockStartMinutes = blockStartMinutes,
                // Where the user is just before this task: whoever last named a place ahead of it,
                // and the block's own origin when nobody did.
                leavingFrom = items.take(index)
                    .lastOrNull { it.location.isNotBlank() }?.location ?: startingAt,
                plannedStartMinutes = placedById[item.id]?.startMinutes,
                onToggleExpanded = { expandedItemId = if (expandedItemId == item.id) null else item.id },
                onChange = { items[index] = it },
                onRemove = {
                    if (expandedItemId == item.id) expandedItemId = null
                    items.removeAt(index)
                }
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    // Negative ids for rows that have never been saved. Room's autoGenerate takes
                    // over on insert; using 0 for all of them would make them collide as keys.
                    val fresh = BlockItemEntity(
                        id = nextTempId,
                        parentTaskId = 0L,
                        title = "",
                        orderIndex = items.size
                    )
                    nextTempId -= 1
                    items.add(fresh)
                    expandedItemId = fresh.id
                }
                .padding(start = 60.dp, end = 20.dp, top = 6.dp, bottom = 10.dp)
                .testTag("btn_add_block_item"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = AccentIndigo, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Add a task inside",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = AccentIndigo
            )
        }
    }
}

/**
 * One task inside a block: its name, its length, when it starts and how far away it is.
 *
 * Collapsed, it is a line with a tick box. Opened, it has everything a block has except a date —
 * because it is the same kind of thing, just held inside something else.
 */
@Composable
private fun BlockItemRow(
    item: BlockItemEntity,
    expanded: Boolean,
    savedPlaces: List<SavedPlaceEntity>,
    blockStartMinutes: Int,
    leavingFrom: String,
    /** Where the layout engine put it, shown so the running order is visible while editing. */
    plannedStartMinutes: Int?,
    onToggleExpanded: () -> Unit,
    onChange: (BlockItemEntity) -> Unit,
    onRemove: () -> Unit
) {
    var showTimePicker by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchFailure by remember { mutableStateOf<PlaceSearchService.Failure?>(null) }
    var searching by remember { mutableStateOf(false) }
    var travelState by remember { mutableStateOf<TravelEstimate?>(null) }
    var isResolvingTravel by remember { mutableStateOf(false) }

    // The same rule the block follows: candidates are shown and the user picks. Nothing is
    // resolved from raw text, so an item cannot quietly acquire coordinates on another continent.
    LaunchedEffect(searching, item.location) {
        val query = item.location
        if (!searching || query.isBlank() ||
            savedPlaces.any { it.label.equals(query.trim(), ignoreCase = true) }
        ) {
            suggestions = emptyList()
            searchFailure = null
            return@LaunchedEffect
        }
        delay(ADDRESS_SEARCH_DEBOUNCE_MILLIS)
        isSearching = true
        val outcome = PlaceSearchService.searchDetailed(query)
        isSearching = false
        suggestions = outcome.suggestions
        searchFailure = outcome.failure
    }

    // Measured, never invented. An item's journey is routed from wherever the previous one left
    // the user, which is the number that actually belongs in the block's accounting.
    LaunchedEffect(item.location, leavingFrom, item.travelMode, savedPlaces) {
        val destination = item.location.trim()
        val origin = leavingFrom.trim()
        if (destination.isBlank() || origin.isBlank() || destination.equals(origin, ignoreCase = true)) {
            travelState = null
            isResolvingTravel = false
            return@LaunchedEffect
        }
        isResolvingTravel = true
        val estimate = TravelTimeManager.estimateRoute(
            origin = savedPlaces.addressFor(origin),
            destination = savedPlaces.addressFor(destination),
            mode = item.travelMode,
            originPoint = savedPlaces.pointFor(origin),
            destinationPoint = item.latitude?.let { lat ->
                item.longitude?.let { lon -> TravelTimeManager.GeoPoint(lat, lon, destination) }
            } ?: savedPlaces.pointFor(destination)
        )
        travelState = estimate
        isResolvingTravel = false
        if (estimate is TravelEstimate.Routed && !estimate.needsConfirmation) {
            onChange(
                item.copy(
                    travelTimeMinutes = estimate.durationMinutes,
                    latitude = estimate.destinationLatitude,
                    longitude = estimate.destinationLongitude,
                    formattedAddress = estimate.destinationAddress
                )
            )
        }
    }

    Column(modifier = Modifier.padding(start = 60.dp, end = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (item.isDone) AccentIndigo else Slate100)
                    .clickable { onChange(item.copy(isDone = !item.isDone)) }
                    .testTag("check_block_item_${item.id}"),
                contentAlignment = Alignment.Center
            ) {
                if (item.isDone) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            BasicTextField(
                value = item.title,
                onValueChange = { onChange(item.copy(title = it)) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Slate900),
                cursorBrush = SolidColor(AccentIndigo),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("input_block_item_${item.id}"),
                decorationBox = { inner ->
                    if (item.title.isEmpty()) {
                        Text("Something to do", style = MaterialTheme.typography.bodyMedium, color = Slate400)
                    }
                    inner()
                }
            )
            IconButton(onClick = onToggleExpanded, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Fewer options" else "Time and place",
                    tint = Slate500,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("btn_remove_block_item_${item.id}")
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Remove", tint = Slate400, modifier = Modifier.size(16.dp))
            }
        }

        // The summary line when collapsed. A pinned task says its own time; a flowing one says
        // where the block's running order lands it, so the list reads like a plan either way.
        if (!expanded) {
            val clock = when {
                item.hasFixedTime && item.startTimeMinutes >= 0 -> formatClockTime(item.startTimeMinutes)
                plannedStartMinutes != null && item.durationMinutes > 0 -> "~${formatClockTime(plannedStartMinutes)}"
                else -> null
            }
            val summary = listOfNotNull(
                clock,
                item.durationMinutes.takeIf { it > 0 }?.let { formatDuration(it) },
                item.location.takeIf { it.isNotBlank() },
                item.travelTimeMinutes.takeIf { it > 0 }?.let { "${it}m travel" }
            ).joinToString(" · ")
            if (summary.isNotEmpty()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate500,
                    modifier = Modifier
                        .padding(start = 32.dp, bottom = 6.dp)
                        .testTag("text_item_summary_${item.id}")
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(start = 32.dp, top = 4.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Takes", style = MaterialTheme.typography.labelMedium, color = Slate500)
                    Spacer(modifier = Modifier.width(10.dp))
                    NumberField(
                        value = item.durationMinutes,
                        suffix = "m",
                        maxValue = 24 * 60,
                        testTag = "input_item_duration_${item.id}",
                        onValueChange = { onChange(item.copy(durationMinutes = it)) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "· leave at 0 for an untimed reminder",
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate400
                    )
                }

                // A start time is optional on purpose. Most things inside a block just happen in
                // order; the ones that do not — an appointment, a call someone else booked — are
                // exactly the ones that break a block when they cannot say so.
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Starts at a set time",
                            style = MaterialTheme.typography.labelMedium,
                            color = Slate500
                        )
                        Text(
                            text = if (item.hasFixedTime && item.startTimeMinutes >= 0) {
                                "Pinned to ${formatClockTime(item.startTimeMinutes)} — the rest fits around it"
                            } else {
                                "Flows in order after whatever is above it"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate400
                        )
                    }
                    Switch(
                        checked = item.hasFixedTime && item.startTimeMinutes >= 0,
                        onCheckedChange = { on ->
                            onChange(
                                if (on) {
                                    item.copy(
                                        hasFixedTime = true,
                                        startTimeMinutes = when {
                                            item.startTimeMinutes >= 0 -> item.startTimeMinutes
                                            plannedStartMinutes != null -> plannedStartMinutes
                                            else -> blockStartMinutes
                                        }
                                    )
                                } else {
                                    item.copy(hasFixedTime = false, startTimeMinutes = -1)
                                }
                            )
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = AccentIndigo),
                        modifier = Modifier.testTag("switch_item_fixed_time_${item.id}")
                    )
                }

                if (item.hasFixedTime && item.startTimeMinutes >= 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Slate100,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showTimePicker = true }
                            .testTag("btn_item_start_time_${item.id}")
                    ) {
                        Text(
                            text = formatClockTime(item.startTimeMinutes),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = Slate700,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                BasicTextField(
                    value = item.location,
                    onValueChange = {
                        searching = true
                        // The typed text no longer describes the pinned point.
                        onChange(
                            item.copy(
                                location = it,
                                latitude = null,
                                longitude = null,
                                formattedAddress = null
                            )
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Slate900),
                    cursorBrush = SolidColor(AccentIndigo),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_item_location_${item.id}"),
                    decorationBox = { inner ->
                        if (item.location.isEmpty()) {
                            Text(
                                "Somewhere else? Name it and the trip gets measured",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Slate400
                            )
                        }
                        inner()
                    }
                )

                if (searching) {
                    ItemAddressSuggestions(
                        suggestions = suggestions,
                        isSearching = isSearching,
                        failure = searchFailure,
                        onPick = { picked ->
                            onChange(
                                item.copy(
                                    location = picked.fullAddress,
                                    latitude = picked.latitude,
                                    longitude = picked.longitude,
                                    formattedAddress = picked.fullAddress
                                )
                            )
                            suggestions = emptyList()
                            searching = false
                        }
                    )
                }

                if (savedPlaces.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        savedPlaces.take(4).forEach { place ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Slate100,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        searching = false
                                        suggestions = emptyList()
                                        onChange(
                                            item.copy(
                                                location = place.label,
                                                latitude = place.latitude,
                                                longitude = place.longitude,
                                                formattedAddress = place.address
                                            )
                                        )
                                    }
                            ) {
                                Text(
                                    text = place.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate700,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (item.location.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    ChipStrip(
                        options = TravelTimeManager.TRAVEL_MODES.map { it.first },
                        selected = item.travelMode,
                        label = { mode ->
                            TravelTimeManager.TRAVEL_MODES.firstOrNull { it.first == mode }?.second ?: mode
                        },
                        onSelect = { onChange(item.copy(travelMode = it)) },
                        testTagPrefix = "chip_item_mode_${item.id}"
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Travel there", style = MaterialTheme.typography.labelMedium, color = Slate500)
                        Spacer(modifier = Modifier.width(10.dp))
                        NumberField(
                            value = item.travelTimeMinutes,
                            suffix = "m",
                            maxValue = 12 * 60,
                            testTag = "input_item_travel_${item.id}",
                            onValueChange = { onChange(item.copy(travelTimeMinutes = it)) }
                        )
                    }

                    // What the router actually said, and where it measured from. A number with no
                    // stated basis is a number nobody can check.
                    val routed = travelState as? TravelEstimate.Routed
                    Text(
                        text = when {
                            isResolvingTravel -> "Measuring the trip from ${leavingFrom.ifBlank { "the block's start" }}…"
                            routed != null && routed.needsConfirmation ->
                                "That route looks wrong (${formatDuration(routed.durationMinutes)}) — check the place, or set the minutes yourself."
                            routed != null ->
                                "${formatDuration(routed.durationMinutes)} from ${leavingFrom.ifBlank { "the block's start" }} · counted inside this block"
                            travelState is TravelEstimate.Unavailable ->
                                "Couldn't measure it — set the minutes yourself and they'll still be counted."
                            else -> "Counted inside this block, so it can't quietly overrun."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (routed?.needsConfirmation == true) Color(0xFFB45309) else Slate400,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .testTag("text_item_travel_basis_${item.id}")
                    )
                }
            }
        }
    }

    if (showTimePicker) {
        TimeWheelDialog(
            title = "Starts at",
            initialMinutes = item.startTimeMinutes.takeIf { it >= 0 } ?: blockStartMinutes,
            onDismiss = { showTimePicker = false },
            onConfirm = {
                onChange(item.copy(startTimeMinutes = it, hasFixedTime = true))
                showTimePicker = false
            }
        )
    }
}

/** [AddressSuggestions] indented for the item rows, which sit one level in from a block's fields. */
@Composable
private fun ItemAddressSuggestions(
    suggestions: List<PlaceSuggestion>,
    isSearching: Boolean,
    failure: PlaceSearchService.Failure?,
    onPick: (PlaceSuggestion) -> Unit
) {
    when {
        isSearching -> {
            Text(
                text = "Searching…",
                style = MaterialTheme.typography.labelMedium,
                color = Slate500,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        failure != null && failure != PlaceSearchService.Failure.TOO_SHORT -> {
            Text(
                text = failure.message,
                style = MaterialTheme.typography.labelMedium,
                color = Slate500,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        suggestions.isNotEmpty() -> {
            Column(modifier = Modifier.padding(top = 4.dp)) {
                suggestions.take(4).forEach { suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(suggestion) }
                            .padding(vertical = 8.dp)
                            .testTag("item_suggestion_${suggestion.label}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocationOn,
                            contentDescription = null,
                            tint = Slate400,
                            modifier = Modifier.size(14.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = suggestion.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Slate900,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (suggestion.detail.isNotBlank()) {
                                Text(
                                    text = suggestion.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate500,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
