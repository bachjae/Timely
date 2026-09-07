import SwiftUI
import TimelyShared

/// Today: the day, how much of it is done, and what is next.
///
/// Deliberately the same information architecture as the Android screen — the ring holds a count
/// rather than a score, the checklist inside a block collapses to "3/5", and quick add sits behind
/// the bolt in the toolbar. Two apps that arrange the same day differently are two products.
struct TodayView: View {
    @EnvironmentObject private var model: PlannerModel
    @State private var quickAddText = ""
    @State private var showQuickAdd = false
    @State private var showRunningLate = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    DayProgressHero(
                        greeting: greeting,
                        line: model.mood.dialogueFor(
                            context: GamificationEngine.shared.buildMoodContext(
                                todayTasks: model.tasksOnSelectedDate,
                                nowMinutesOfDay: model.nowMinutes
                            ),
                            companionName: model.companionName
                        ),
                        mood: model.mood,
                        progress: model.dayProgress,
                        streakDays: model.profile?.currentStreakDays ?? 0,
                        streakFreezes: model.profile?.streakFreezes ?? 0
                    )
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                }

                if showQuickAdd {
                    Section {
                        QuickAddRow(
                            text: $quickAddText,
                            preview: quickAddText.isEmpty ? nil : model.previewQuickAdd(quickAddText),
                            today: model.today
                        ) {
                            Task {
                                await model.submitQuickAdd(quickAddText)
                                quickAddText = ""
                                showQuickAdd = false
                            }
                        }
                    }
                }

                Section {
                    WeekStrip(selected: $model.selectedDate, today: model.today)
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                }

                if model.tasksOnSelectedDate.isEmpty {
                    Section {
                        ContentUnavailableView(
                            "Nothing here yet",
                            systemImage: "calendar.badge.plus",
                            description: Text("Tap the bolt to add something in one line.")
                        )
                    }
                } else {
                    Section("Your day") {
                        ForEach(model.tasksOnSelectedDate, id: \.id) { task in
                            BlockCard(
                                task: task,
                                items: model.blockItems[task.id] ?? [],
                                expanded: model.expandedBlockIds.contains(task.id),
                                onToggleExpanded: { model.toggleExpanded(task.id) },
                                onToggleCompletion: { Task { await model.toggleCompletion(task) } },
                                onToggleItem: { item, done in Task { await model.toggleItem(item, done: done) } }
                            )
                            .contentShape(Rectangle())
                            .onTapGesture { model.openEditor(task) }
                            .swipeActions(edge: .leading) {
                                Button("Focus", systemImage: "timer") { model.focusing = task }
                                    .tint(.indigo)
                            }
                            .swipeActions(edge: .trailing) {
                                Button("Delete", role: .destructive) {
                                    Task { await model.delete(task) }
                                }
                                Button("Tomorrow", systemImage: "arrow.right") {
                                    Task { await model.deferToTomorrow(task) }
                                }
                                .tint(.orange)
                            }
                        }
                    }
                }
            }
            .navigationTitle(model.companionName)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button {
                        model.openEditor()
                    } label: {
                        Image(systemName: "plus")
                    }
                    .accessibilityLabel("New block")
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        showQuickAdd.toggle()
                    } label: {
                        Image(systemName: showQuickAdd ? "xmark" : "bolt")
                    }
                    .accessibilityLabel(showQuickAdd ? "Close quick add" : "Quick add")
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        Button("I'm running late", systemImage: "clock.badge.exclamationmark") {
                            showRunningLate = true
                        }
                        .disabled(model.selectedDate != model.today)

                        Button("Fill my gaps", systemImage: "arrow.down.to.line") {
                            Task { await model.fillGaps() }
                        }
                        .disabled(model.backlog.isEmpty)

                        Button("Auto-schedule the day", systemImage: "wand.and.stars") {
                            Task { await model.autoSchedule() }
                        }

                        Divider()

                        Button("Morning kick-off", systemImage: "sun.max") {
                            model.isMorningKickoffOpen = true
                        }
                        Button("Evening wrap-up", systemImage: "moon.stars") {
                            model.isEveningWrapupOpen = true
                        }

                        Divider()

                        Button("Saved days", systemImage: "bookmark") { model.isTemplatesOpen = true }
                        Button("Connected calendars", systemImage: "calendar.badge.plus") {
                            model.isSyncHubOpen = true
                        }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
                }
            }
            .confirmationDialog("How far behind?", isPresented: $showRunningLate, titleVisibility: .visible) {
                // The presets come from the shared module so both apps offer the same choices.
                ForEach(RunningLate.shared.PRESET_MINUTES, id: \.self) { minutes in
                    Button("\(minutes) minutes") {
                        Task { await model.pushDayBack(minutes: minutes.int32Value) }
                    }
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("Everything still ahead moves back. Anything that no longer fits the day goes to your unscheduled list — I'll say which.")
            }
        }
    }

    private var greeting: String {
        let hour = model.nowMinutes / 60
        switch hour {
        case ..<12: return "Good morning"
        case ..<17: return "Good afternoon"
        default: return "Good evening"
        }
    }
}
