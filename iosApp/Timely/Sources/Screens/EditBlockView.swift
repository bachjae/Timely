import SwiftUI
import TimelyShared

/// Adding or editing a block.
///
/// The shape follows the Android form, which was itself rebuilt after the original put twelve
/// decisions in front of someone who wanted to write down "gym". What the scheduler needs to place
/// a block — a name, a time, a length, a kind — is on the face; the tuning lives behind "More".
///
/// The specific things worth keeping identical across the two apps, because each was a bug once:
/// a duration is typed rather than picked from a list, a start time is optional, the journey's
/// origin is worked out rather than asked for, and the checklist inside a block is written back
/// whole so a half-save cannot lose it.
struct EditBlockView: View {
    @EnvironmentObject private var model: PlannerModel
    @Environment(\.dismiss) private var dismiss

    let existing: TaskBlockEntity?

    @State private var title = ""
    @State private var notes = ""
    @State private var category = "Deep Work"
    @State private var startMinutes: Int32 = 540
    @State private var durationMinutes: Int32 = 60
    @State private var hasFixedTime = true
    @State private var energyLevel = "HIGH_DEEP"
    @State private var location = ""
    @State private var travelMinutes: Int32 = 0
    @State private var travelMode = "DRIVING"
    @State private var returnsHomeAfter = false
    @State private var overrideOrigin = false
    @State private var statedOrigin = ""
    @State private var recurrenceRule = ""
    @State private var isPinned = false
    @State private var isBacklog = false
    @State private var showMore = false
    @State private var items: [BlockItemEntity] = []
    @State private var latitude: Double?
    @State private var longitude: Double?

    @State private var suggestions: [PlaceSuggestion] = []
    @State private var searchFailure: PlaceSearch.Failure?
    @State private var searchTask: Task<Void, Never>?

    private let categories = ["Deep Work", "Work", "Essential", "Health", "Exercise", "Home", "Relationship"]

    /// True on a generated occurrence. The repeat rule is shown read-only there: editing "every
    /// Tuesday" from inside one Tuesday is how people accidentally rewrite a month.
    private var isGeneratedOccurrence: Bool { (existing?.recurrenceParentId ?? 0) != 0 }

    /// Where the journey starts, worked out rather than asked for.
    ///
    /// This was the fix for the whole location feature: travel was only ever measured when both
    /// ends were filled in, so entering a destination and nothing else — which is what everybody
    /// does — produced no journey at all.
    private var inferredOrigin: String {
        TravelOrigin.shared.forBlock(
            dayBlocks: model.tasksOnSelectedDate,
            startMinutes: startMinutes,
            explicitOrigin: overrideOrigin ? statedOrigin : "",
            excludeId: existing?.id ?? 0,
            homeLabel: TravelOrigin.shared.HOME_LABEL
        )
    }

    private var originDescription: String {
        TravelOrigin.shared.describe(
            dayBlocks: model.tasksOnSelectedDate,
            startMinutes: startMinutes,
            explicitOrigin: overrideOrigin ? statedOrigin : "",
            excludeId: existing?.id ?? 0,
            homeLabel: TravelOrigin.shared.HOME_LABEL
        )
    }

    /// How much time the items actually need, travel included — through the shared engine, so two
    /// items in the same place share one journey rather than being charged for two.
    private var itemsMinutes: Int32 {
        BlockItinerary.shared.requiredMinutes(items: items, startingAt: itemsOrigin)
    }

    /// Where the user is when the block begins, so the first journey inside it is counted once.
    private var itemsOrigin: String { location.isEmpty ? inferredOrigin : location }

    /// A stand-in for the block being edited, so the editor lays items out exactly as the card will.
    private var draftParent: TaskBlockEntity {
        TaskBlockEntity(
            id: existing?.id ?? 0,
            title: title,
            description: "",
            category: category,
            dateString: existing?.dateString ?? model.selectedDate,
            startTimeMinutes: startMinutes,
            durationMinutes: durationMinutes,
            location: itemsOrigin
        )
    }

    private var itemsItinerary: BlockItinerary.Itinerary {
        BlockItinerary.shared.layOut(parent: draftParent, items: items, startingAt: itemsOrigin)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("What is it?", text: $title)
                        .font(.title3)
                    TextField("Notes", text: $notes, axis: .vertical)
                        .lineLimit(1...4)
                }

                Section("When") {
                    Toggle("Pick a time", isOn: $hasFixedTime)
                    if hasFixedTime {
                        Stepper(
                            "Starts \(CalendarDate.shared.formatClock(minutesOfDay: startMinutes))",
                            onIncrement: { startMinutes = min(1425, startMinutes + 15) },
                            onDecrement: { startMinutes = max(0, startMinutes - 15) }
                        )
                    } else {
                        Text("Timely will find a slot. Most of what people want to do has no natural hour — it just has to happen.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }

                    // Typed, not picked. Eight preset chips covered the round numbers and nothing
                    // else, so a 25-minute pomodoro or a 50-minute lesson was saved at whichever
                    // preset was nearest and the schedule was wrong by design.
                    HStack {
                        Text("Lasts")
                        Spacer()
                        Stepper(
                            value: Binding(
                                get: { Int(durationMinutes) },
                                set: { durationMinutes = Int32(max(1, min(24 * 60, $0))) }
                            ),
                            in: 1...(24 * 60),
                            step: 5
                        ) {
                            Text(durationLabel).monospacedDigit()
                        }
                    }
                }

                Section("What kind") {
                    Picker("Category", selection: $category) {
                        ForEach(categories, id: \.self) { Text($0).tag($0) }
                    }

                    if isGeneratedOccurrence {
                        LabeledContent("Repeats", value: "One of a series")
                        Text("Change the repeat on the first one.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    } else {
                        Picker("Repeats", selection: $recurrenceRule) {
                            Text("Does not repeat").tag("")
                            ForEach(Recurrence.shared.OFFERED, id: \.self) { rule in
                                Text(Recurrence.shared.label(rule: rule)).tag(rule)
                            }
                        }
                    }
                }

                blockItemsSection
                locationSection

                if showMore {
                    Section("More") {
                        Picker("Energy", selection: $energyLevel) {
                            Text("Deep focus").tag("HIGH_DEEP")
                            Text("Collaborative").tag("MEDIUM_COLLAB")
                            Text("Shallow").tag("LOW_SHALLOW")
                            Text("Wind-down").tag("EVENING_ROUTINE")
                        }
                        Toggle("Pin to this time", isOn: $isPinned)
                        Toggle("Keep unscheduled", isOn: $isBacklog)
                    }
                } else {
                    Button("More options") { showMore = true }
                }

                if existing != nil {
                    Section {
                        if Recurrence.shared.isPartOfSeries(block: existing!) {
                            Button("Stop repeating from here") {
                                Task {
                                    await model.stopRepeating(existing!)
                                    dismiss()
                                }
                            }
                        }
                        Button("Delete", role: .destructive) {
                            Task {
                                await model.delete(existing!)
                                dismiss()
                            }
                        }
                    }
                }
            }
            .navigationTitle(existing == nil ? "New block" : "Edit block")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") { Task { await save() } }
                        .disabled(title.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .onAppear(perform: load)
        }
    }

    // MARK: - Sections

    @ViewBuilder
    private var blockItemsSection: some View {
        let itinerary = itemsItinerary
        let placed = Dictionary(
            itinerary.placements.map { ($0.item.id, $0) },
            uniquingKeysWith: { first, _ in first }
        )

        Section {
            ForEach(Array($items.enumerated()), id: \.element.id) { index, $item in
                BlockItemEditorRow(
                    item: $item,
                    savedPlaces: model.savedPlaces,
                    blockStartMinutes: startMinutes,
                    // Where the user is just before this task: whoever last named a place ahead of
                    // it, and the block's own origin when nobody did.
                    leavingFrom: items.prefix(index).last { !$0.location.isEmpty }?.location ?? itemsOrigin,
                    plannedStartMinutes: placed[item.id]?.startMinutes
                ) {
                    items.removeAll { $0.id == item.id }
                }
            }

            Button {
                // Negative ids for rows never saved, so they are distinct as list identities. The
                // store maps anything at or below zero to a real id on write — writing a
                // placeholder as a key would let two blocks both claim -1.
                let nextId = (items.map(\.id).min() ?? 0) - 1
                items.append(
                    BlockItemEntity(
                        id: nextId,
                        parentTaskId: existing?.id ?? 0,
                        title: "",
                        orderIndex: Int32(items.count)
                    )
                )
            } label: {
                Label("Add a task inside", systemImage: "plus")
            }

            // Offered, never done for them. Stretching a block moves everything after it, and that
            // is the user's decision.
            if !itinerary.fits {
                let fitted = BlockItinerary.shared.fittedDuration(parent: draftParent, items: items)
                Button {
                    durationMinutes = fitted
                } label: {
                    Label("Make the block \(fitted)m so it all fits", systemImage: "clock.arrow.circlepath")
                }
            }
        } header: {
            Text("Inside this block")
        } footer: {
            if items.isEmpty {
                Text("Real tasks that happen during it — each can have its own length, its own start time and its own journey. They don't get their own slot on the grid, and only the block earns.")
            } else if !itinerary.fits {
                Text("\(itemsMinutes)m of tasks — \(itinerary.overflowMinutes)m more than this block holds.")
                    .foregroundStyle(.orange)
            } else if itinerary.travelMinutes > 0 {
                Text("\(itemsMinutes)m of \(durationMinutes)m used · \(itinerary.travelMinutes)m of it travel, counted inside the block.")
            } else {
                Text("\(itemsMinutes)m of \(durationMinutes)m used.")
            }
        }
    }

    @ViewBuilder
    private var locationSection: some View {
        Section("Where") {
            TextField("Add a location", text: $location)
                .autocorrectionDisabled()
                .onChange(of: location) { _, value in searchPlaces(value) }

            if let searchFailure, !location.isEmpty {
                Text(searchFailure.message)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            ForEach(suggestions) { suggestion in
                Button {
                    choose(suggestion)
                } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(suggestion.label).font(.subheadline)
                        if !suggestion.detail.isEmpty {
                            Text(suggestion.detail).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
            }

            if !location.isEmpty {
                // Read, not filled in. The stated origin is still available for the exception,
                // behind a toggle, rather than being asked for every single time.
                LabeledContent("Setting off", value: originDescription)
                Toggle("Say where I'm coming from", isOn: $overrideOrigin)
                if overrideOrigin {
                    TextField("From…", text: $statedOrigin)
                }
                Toggle("Head home afterwards", isOn: $returnsHomeAfter)

                Picker("Travelling by", selection: $travelMode) {
                    Text("Driving").tag("DRIVING")
                    Text("Transit").tag("TRANSIT")
                    Text("Walking").tag("WALKING")
                    Text("Cycling").tag("CYCLING")
                }

                HStack {
                    Text("Travel time")
                    Spacer()
                    Stepper(
                        value: Binding(
                            get: { Int(travelMinutes) },
                            set: { travelMinutes = Int32(max(0, $0)) }
                        ),
                        in: 0...240,
                        step: 5
                    ) {
                        Text("\(travelMinutes)m").monospacedDigit()
                    }
                }
            }
        }
    }

    // MARK: - Behaviour

    private var durationLabel: String {
        let hours = durationMinutes / 60
        let minutes = durationMinutes % 60
        if hours == 0 { return "\(minutes)m" }
        return minutes == 0 ? "\(hours)h" : "\(hours)h \(minutes)m"
    }

    private func load() {
        guard let existing else { return }
        title = existing.title
        notes = existing.notes
        category = existing.category
        startMinutes = existing.startTimeMinutes
        durationMinutes = existing.durationMinutes
        hasFixedTime = existing.hasFixedTime
        energyLevel = existing.energyLevel
        location = existing.location
        travelMinutes = existing.travelTimeMinutes
        travelMode = existing.travelMode
        returnsHomeAfter = existing.returnsHomeAfter
        recurrenceRule = existing.recurrenceRule
        isPinned = existing.isPinned
        isBacklog = existing.isBacklog
        latitude = existing.latitude?.doubleValue
        longitude = existing.longitude?.doubleValue
        items = model.blockItems[existing.id] ?? []
    }

    /// Looks up what is being typed, a beat after typing stops.
    private func searchPlaces(_ query: String) {
        searchTask?.cancel()
        guard query.count >= PlaceSearch.minimumQueryLength else {
            suggestions = []
            searchFailure = nil
            return
        }
        searchTask = Task {
            try? await Task.sleep(nanoseconds: 450_000_000)
            guard !Task.isCancelled else { return }
            let outcome = await PlaceSearch.search(query)
            guard !Task.isCancelled else { return }
            suggestions = outcome.suggestions
            searchFailure = outcome.failure
        }
    }

    /// Takes the picked place's own coordinates.
    ///
    /// Re-geocoding the text afterwards is what once let "Gym" resolve to another continent while
    /// the router faithfully measured 600 miles to it.
    private func choose(_ suggestion: PlaceSuggestion) {
        location = suggestion.fullAddress
        latitude = suggestion.latitude
        longitude = suggestion.longitude
        suggestions = []
        searchFailure = nil
        Task { await measureTravel() }
    }

    private func measureTravel() async {
        guard let latitude, let longitude else { return }
        guard let origin = model.savedPlaces.first(where: {
            $0.label.caseInsensitiveCompare(inferredOrigin) == .orderedSame
        }) else { return }

        let journey = await Routing.journey(
            fromLat: origin.latitude, fromLon: origin.longitude,
            toLat: latitude, toLon: longitude,
            mode: travelMode
        )
        // Flagged rather than applied silently when it looks wrong — the app never quietly asserts
        // a three-hour commute.
        if Routing.looksWrong(journey) {
            model.message = "That journey came back as \(journey.minutes)m — check the addresses."
        }
        travelMinutes = journey.minutes
    }

    private func save() async {
        let trimmed = title.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty else { return }

        let block = TaskBlockEntity(
            id: existing?.id ?? 0,
            title: trimmed,
            description: "",
            category: category,
            dateString: existing?.dateString ?? model.selectedDate,
            startTimeMinutes: startMinutes,
            durationMinutes: durationMinutes,
            hasFixedTime: hasFixedTime,
            isDurationEstimated: false,
            isCompleted: existing?.isCompleted ?? false,
            isPinned: isPinned,
            energyLevel: energyLevel,
            isBacklog: isBacklog,
            actualMinutesSpent: existing?.actualMinutesSpent ?? 0,
            notes: notes,
            location: location.trimmingCharacters(in: .whitespaces),
            // Empty when there is no destination: an origin without one is not a journey.
            originLocation: location.isEmpty ? "" : inferredOrigin,
            travelTimeMinutes: travelMinutes,
            travelMode: travelMode,
            returnsHomeAfter: returnsHomeAfter,
            recurrenceRule: isGeneratedOccurrence ? "" : recurrenceRule,
            recurrenceParentId: existing?.recurrenceParentId ?? 0,
            recurrenceEndDate: existing?.recurrenceEndDate ?? "",
            recurrenceExceptionsCsv: existing?.recurrenceExceptionsCsv ?? "",
            latitude: latitude.map(KotlinDouble.init),
            longitude: longitude.map(KotlinDouble.init)
        )

        await model.save(block, items: items.filter { !$0.title.trimmingCharacters(in: .whitespaces).isEmpty })
        dismiss()
    }
}

/// One task inside a block: a name, a length, optionally its own start time and its own journey.
///
/// The same controls a block has, minus the date, because it is the same kind of thing — just held
/// inside something else. A pinned start time is what makes the dentist-inside-Errands case work;
/// a measured journey is what stops the block quietly overrunning by the length of the trip.
private struct BlockItemEditorRow: View {
    @Binding var item: BlockItemEntity
    let savedPlaces: [SavedPlace]
    let blockStartMinutes: Int32
    let leavingFrom: String
    /// Where the layout engine put it, so the running order is visible while editing.
    let plannedStartMinutes: KotlinInt?
    let onRemove: () -> Void

    @State private var expanded = false
    @State private var suggestions: [PlaceSuggestion] = []
    @State private var searchFailure: PlaceSearch.Failure?
    @State private var searchTask: Task<Void, Never>?
    @State private var travelNote = ""

    private var isPinned: Bool { item.hasFixedTime && item.startTimeMinutes >= 0 }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Button {
                    item = item.doCopy(isDone: !item.isDone)
                } label: {
                    Image(systemName: item.isDone ? "checkmark.square.fill" : "square")
                        .foregroundStyle(item.isDone ? Color.green : Color.secondary)
                }
                .buttonStyle(.plain)

                TextField("Something to do", text: Binding(
                    get: { item.title },
                    set: { item = item.doCopy(title: $0) }
                ))

                Button {
                    expanded.toggle()
                } label: {
                    Image(systemName: expanded ? "chevron.up" : "chevron.down")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)

                Button(action: onRemove) {
                    Image(systemName: "xmark")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
            }

            // Collapsed, the row still says when it happens: a pinned time as a commitment, a
            // flowed one as the consequence of what sits above it.
            if !expanded, !summary.isEmpty {
                Text(summary)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }

            if expanded {
                HStack {
                    Text("Takes").font(.caption).foregroundStyle(.secondary)
                    Stepper(
                        value: Binding(
                            get: { Int(item.durationMinutes) },
                            set: { item = item.doCopy(durationMinutes: Int32(max(0, $0))) }
                        ),
                        in: 0...(24 * 60),
                        step: 5
                    ) {
                        Text(item.durationMinutes == 0 ? "untimed" : "\(item.durationMinutes)m")
                            .font(.caption)
                            .monospacedDigit()
                    }
                }

                // Optional on purpose. Most things inside a block just happen in order; the ones
                // that do not — an appointment, a call someone else booked — are exactly the ones
                // that break a block when they cannot say so.
                Toggle("Starts at a set time", isOn: Binding(
                    get: { isPinned },
                    set: { on in
                        if on {
                            let seed = item.startTimeMinutes >= 0
                                ? item.startTimeMinutes
                                : (plannedStartMinutes?.int32Value ?? blockStartMinutes)
                            item = item.doCopy(startTimeMinutes: seed, hasFixedTime: true)
                        } else {
                            item = item.doCopy(startTimeMinutes: -1, hasFixedTime: false)
                        }
                    }
                ))
                .font(.caption)

                if isPinned {
                    Stepper(
                        "Starts \(CalendarDate.shared.formatClock(minutesOfDay: item.startTimeMinutes))",
                        onIncrement: { item = item.doCopy(startTimeMinutes: min(1439, item.startTimeMinutes + 5)) },
                        onDecrement: { item = item.doCopy(startTimeMinutes: max(0, item.startTimeMinutes - 5)) }
                    )
                    .font(.caption)
                } else if let planned = plannedStartMinutes, item.durationMinutes > 0 {
                    Text("Flows in after whatever is above it — about \(CalendarDate.shared.formatClock(minutesOfDay: planned.int32Value)).")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }

                TextField("Somewhere else? Name it and the trip gets measured", text: Binding(
                    get: { item.location },
                    // The typed text no longer describes the pinned point.
                    set: { typed in
                        item = item.doCopy(location: typed, latitude: nil, longitude: nil, formattedAddress: nil)
                        search(typed)
                    }
                ))
                .font(.caption)
                .autocorrectionDisabled()

                if let searchFailure, !item.location.isEmpty, searchFailure != .tooShort {
                    Text(searchFailure.message).font(.caption2).foregroundStyle(.secondary)
                }

                // Candidates are shown and the user picks. Nothing is resolved from raw text, so
                // an item cannot quietly acquire coordinates on another continent.
                ForEach(suggestions) { suggestion in
                    Button {
                        choose(suggestion)
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(suggestion.label).font(.caption)
                            if !suggestion.detail.isEmpty {
                                Text(suggestion.detail).font(.caption2).foregroundStyle(.secondary)
                            }
                        }
                    }
                }

                if !savedPlaces.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(savedPlaces) { place in
                                Button(place.label) { choose(place) }
                                    .font(.caption2)
                                    .buttonStyle(.bordered)
                            }
                        }
                    }
                }

                if !item.location.isEmpty {
                    Picker("Travelling by", selection: Binding(
                        get: { item.travelMode },
                        set: { mode in
                            item = item.doCopy(travelMode: mode)
                            Task { await measureTravel() }
                        }
                    )) {
                        Text("Driving").tag("DRIVING")
                        Text("Transit").tag("TRANSIT")
                        Text("Walking").tag("WALKING")
                        Text("Cycling").tag("CYCLING")
                    }
                    .font(.caption)

                    HStack {
                        Text("Travel there").font(.caption).foregroundStyle(.secondary)
                        Stepper(
                            value: Binding(
                                get: { Int(item.travelTimeMinutes) },
                                set: { item = item.doCopy(travelTimeMinutes: Int32(max(0, $0))) }
                            ),
                            in: 0...240,
                            step: 5
                        ) {
                            Text("\(item.travelTimeMinutes)m").font(.caption).monospacedDigit()
                        }
                    }

                    // What the router actually said, and where it measured from. A number with no
                    // stated basis is a number nobody can check.
                    Text(travelNote.isEmpty
                        ? "Counted inside this block, so it can't quietly overrun."
                        : travelNote)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }
        }
    }

    private var summary: String {
        var parts: [String] = []
        if isPinned {
            parts.append(CalendarDate.shared.formatClock(minutesOfDay: item.startTimeMinutes))
        } else if let planned = plannedStartMinutes, item.durationMinutes > 0 {
            parts.append("~" + CalendarDate.shared.formatClock(minutesOfDay: planned.int32Value))
        }
        if item.durationMinutes > 0 { parts.append("\(item.durationMinutes)m") }
        if !item.location.isEmpty { parts.append(item.location) }
        if item.travelTimeMinutes > 0 { parts.append("\(item.travelTimeMinutes)m travel") }
        return parts.joined(separator: " · ")
    }

    private func search(_ query: String) {
        searchTask?.cancel()
        guard query.count >= PlaceSearch.minimumQueryLength,
              !savedPlaces.contains(where: { $0.label.caseInsensitiveCompare(query) == .orderedSame })
        else {
            suggestions = []
            searchFailure = nil
            return
        }
        searchTask = Task {
            try? await Task.sleep(nanoseconds: 450_000_000)
            guard !Task.isCancelled else { return }
            let outcome = await PlaceSearch.search(query)
            guard !Task.isCancelled else { return }
            suggestions = outcome.suggestions
            searchFailure = outcome.failure
        }
    }

    private func choose(_ suggestion: PlaceSuggestion) {
        item = item.doCopy(
            location: suggestion.fullAddress,
            latitude: KotlinDouble(double: suggestion.latitude),
            longitude: KotlinDouble(double: suggestion.longitude),
            formattedAddress: suggestion.fullAddress
        )
        suggestions = []
        searchFailure = nil
        Task { await measureTravel() }
    }

    private func choose(_ place: SavedPlace) {
        item = item.doCopy(
            location: place.label,
            latitude: KotlinDouble(double: place.latitude),
            longitude: KotlinDouble(double: place.longitude),
            formattedAddress: place.address
        )
        suggestions = []
        searchFailure = nil
        Task { await measureTravel() }
    }

    /// Measures the journey from wherever the previous task left the user.
    ///
    /// Only ever from two real points. Re-geocoding the typed text is how "Gym" once resolved to
    /// another continent and the router faithfully measured 600 miles to it.
    private func measureTravel() async {
        let origin = savedPlaces.first { $0.label.caseInsensitiveCompare(leavingFrom) == .orderedSame }
        guard let origin,
              let lat = item.latitude?.doubleValue,
              let lon = item.longitude?.doubleValue
        else {
            travelNote = "Couldn't measure it from \(leavingFrom.isEmpty ? "the block's start" : leavingFrom) — set the minutes yourself and they'll still be counted."
            return
        }

        let journey = await Routing.journey(
            fromLat: origin.latitude, fromLon: origin.longitude,
            toLat: lat, toLon: lon,
            mode: item.travelMode
        )
        // Flagged rather than applied silently when it looks wrong — the app never quietly asserts
        // a three-hour hop between two tasks in one block.
        if Routing.looksWrong(journey) {
            travelNote = "That route came back as \(journey.minutes)m — check the place, or set the minutes yourself."
            return
        }
        item = item.doCopy(travelTimeMinutes: journey.minutes)
        travelNote = journey.isMeasured
            ? "\(journey.minutes)m from \(leavingFrom) · counted inside this block"
            : "About \(journey.minutes)m from \(leavingFrom), straight-line — the router couldn't be reached."
    }
}
