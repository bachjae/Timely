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
        BlockItinerary.shared.requiredMinutes(items: items, startingAt: location.isEmpty ? inferredOrigin : location)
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
        Section {
            ForEach($items, id: \.id) { $item in
                BlockItemEditorRow(item: $item) {
                    items.removeAll { $0.id == item.id }
                }
            }

            Button {
                // Negative ids for rows never saved, so they are distinct as list identities. The
                // store maps anything at or below zero to a real id on write — writing a
                // placeholder as a key would let two blocks both claim -1.
                let nextId = (items.map(\.id).min() ?? 0) - 1
                items.append(BlockItemEntity(id: nextId, parentTaskId: existing?.id ?? 0, title: ""))
            } label: {
                Label("Add something inside", systemImage: "plus")
            }
        } header: {
            Text("Inside this block")
        } footer: {
            if items.isEmpty {
                Text("Things to do during it — they don't get their own slot, and they don't earn anything on their own. The block is the unit of work.")
            } else if itemsMinutes > durationMinutes {
                Text("\(itemsMinutes)m of items — \(itemsMinutes - durationMinutes)m more than this block holds.")
                    .foregroundStyle(.orange)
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

/// One item inside a block: a name, optionally a length and a place.
private struct BlockItemEditorRow: View {
    @Binding var item: BlockItemEntity
    let onRemove: () -> Void

    @State private var expanded = false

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

                TextField("Somewhere else? Auto-schedule groups the trips", text: Binding(
                    get: { item.location },
                    set: { item = item.doCopy(location: $0) }
                ))
                .font(.caption)

                if !item.location.isEmpty {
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
                }
            }
        }
    }
}
